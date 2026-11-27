package com.minillm.trainer.engine

import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

/** 一个可训练参数：权重数据与梯度共用形状。 */
class Param(val size: Int) {
    val w = FloatArray(size)
    val g = FloatArray(size)
    /** 在 params 列表中的下标，用于多线程时定位线程局部梯度槽位。 */
    var index = -1
    fun zeroGrad() = g.fill(0f)
}

/**
 * nanoGPT 风格的轻量 GPT（纯 Kotlin / FloatArray 实现，无任何外部原生依赖）。
 * 结构：token+position embedding -> N x [LayerNorm -> 因果多头注意力 -> 残差
 *       -> LayerNorm -> GELU MLP(4x) -> 残差] -> 最终 LayerNorm -> 与 embedding 权重共享的输出头。
 */
class Transformer(var cfg: ModelConfig, seed: Long = 1337) {
    private val seed: Long = seed

    private val C = cfg.nEmbd
    private val T = cfg.blockSize
    private val V get() = cfg.vocabSize
    private val L = cfg.nLayer
    private val H = cfg.nHead
    private val HS = cfg.headSize
    private val C4 = C * 4

    // 所有参数按固定顺序存放，便于序列化
    val params = ArrayList<Param>()

    private fun newParam(size: Int, scale: Float = 0.02f): Param {
        val p = Param(size)
        p.index = params.size
        val rnd = Random(seed + params.size * 101L)
        for (i in 0 until size) p.w[i] = (rnd.nextFloat().toDouble() * 2 - 1).toFloat() * scale
        params.add(p)
        return p
    }

    private var wte = newParam(V * C)
    private val wpe = newParam(T * C)

    /**
     * 扩充词表：保留旧 token 的 embedding，新增行随机初始化。
     * wte 固定是 params[0]，替换该位置以保持序列化顺序不变。
     */
    fun resizeVocab(newV: Int, rnd: Random) {
        val oldV = V
        if (newV == oldV) return
        require(newV > oldV) { "只支持扩充词表" }
        val np = Param(newV * C)
        System.arraycopy(wte.w, 0, np.w, 0, min(oldV, newV) * C)
        for (r in oldV until newV) {
            for (d in 0 until C) {
                np.w[r * C + d] = (rnd.nextFloat().toDouble() * 2 - 1).toFloat() * 0.02f
            }
        }
        wte = np
        np.index = 0
        params[0] = np
        cfg = cfg.copy(vocabSize = newV)
    }

    class Block {
        lateinit var ln1w: Param; lateinit var ln1b: Param
        lateinit var qkvW: Param; lateinit var qkvB: Param
        lateinit var projW: Param; lateinit var projB: Param
        lateinit var ln2w: Param; lateinit var ln2b: Param
        lateinit var fcW: Param; lateinit var fcB: Param
        lateinit var fcProjW: Param; lateinit var fcProjB: Param
    }

    private val blocks = Array(L) { Block() }

    init {
        val residualScale = 0.02f / sqrt(2f * L)
        for (l in 0 until L) {
            val b = blocks[l]
            b.ln1w = newParam(C).apply { for (i in w.indices) w[i] = 1f }
            b.ln1b = newParam(C)
            b.qkvW = newParam(3 * C * C)
            b.qkvB = newParam(3 * C)
            b.projW = newParam(C * C, residualScale)
            b.projB = newParam(C)
            b.ln2w = newParam(C).apply { for (i in w.indices) w[i] = 1f }
            b.ln2b = newParam(C)
            b.fcW = newParam(C4 * C)
            b.fcB = newParam(C4)
            b.fcProjW = newParam(C * C4, residualScale)
            b.fcProjB = newParam(C)
        }
    }

    private val lnfW = newParam(C).apply { for (i in w.indices) w[i] = 1f }
    private val lnfB = newParam(C)

    fun zeroGrad() = params.forEach { it.zeroGrad() }

    /**
     * 清洗权重中的 NaN/Inf（异常中断可能把坏值写进文件），
     * 坏值统一替换为 0，返回修复的元素个数，让损坏模型可以恢复训练。
     */
    fun sanitizeWeights(): Int {
        var bad = 0
        for (p in params) {
            for (i in p.w.indices) {
                val v = p.w[i]
                if (v.isNaN() || v.isInfinite()) {
                    p.w[i] = 0f
                    bad++
                }
            }
        }
        return bad
    }

    // ---------- 基础算子 ----------

    /** y = W(行主序 [out,in]) x + b */
    private fun linear(x: FloatArray, W: FloatArray, b: FloatArray, out: Int, inn: Int, y: FloatArray) {
        for (o in 0 until out) {
            var s = b[o]
            val base = o * inn
            for (i in 0 until inn) s += W[base + i] * x[i]
            y[o] = s
        }
    }

    // 线程局部梯度：多线程训练时，每个线程的梯度写入自己的槽位，互不干扰
    private val threadLocalGrads = ThreadLocal<Array<FloatArray>?>()

    /** 取参数当前梯度目标数组（多线程时为本线程局部槽位，单线程为参数自带 g）。 */
    private fun gradOf(p: Param): FloatArray {
        val local = threadLocalGrads.get()
        return if (local != null && p.index >= 0) local[p.index] else p.g
    }

    /** 线性层反向：累加 dx、dW、db */
    private fun linearBack(x: FloatArray, dy: FloatArray, W: FloatArray, dW: FloatArray,
                           b: FloatArray, db: FloatArray, dx: FloatArray, out: Int, inn: Int) {
        for (o in 0 until out) {
            val go = dy[o]
            db[o] += go
            val base = o * inn
            for (i in 0 until inn) {
                dW[base + i] += go * x[i]
                dx[i] += W[base + i] * go
            }
        }
    }

    private fun layernorm(x: FloatArray, w: FloatArray, b: FloatArray, y: FloatArray,
                          n: Int = C): Pair<Float, Float> {
        var m = 0f
        for (i in 0 until n) m += x[i]
        m /= n
        var v = 0f
        for (i in 0 until n) { val d = x[i] - m; v += d * d }
        val istd = 1f / sqrt(v / n + 1e-5f)
        for (i in 0 until n) y[i] = (x[i] - m) * istd * w[i] + b[i]
        return m to istd
    }

    private fun layernormBack(x: FloatArray, dy: FloatArray, w: FloatArray, dw: FloatArray,
                              db: FloatArray, dxOut: FloatArray, m: Float, istd: Float, n: Int = C) {
        val xhat = FloatArray(n)
        for (i in 0 until n) xhat[i] = (x[i] - m) * istd
        var sumDy = 0f
        var sumDyXhat = 0f
        for (i in 0 until n) {
            dw[i] += dy[i] * xhat[i]
            db[i] += dy[i]
            sumDy += dy[i] * w[i]
            sumDyXhat += dy[i] * w[i] * xhat[i]
        }
        val factor = istd / n
        for (i in 0 until n) {
            dxOut[i] += factor * (n * dy[i] * w[i] - sumDy - xhat[i] * sumDyXhat)
        }
    }

    private fun gelu(x: Float, d: FloatArray? = null): Float {
        val k = 0.7978845608f // sqrt(2/pi)
        val u = k * (x + 0.044715f * x * x * x)
        val t = tanh(u)
        if (d != null) d[0] = 0.5f * (1f + t) + 0.5f * x * (1f - t * t) * k * (1f + 3f * 0.044715f * x * x)
        return 0.5f * x * (1f + t)
    }

    // ---------- 单样本前向缓存 ----------

    private class Cache(val t: Int, val C: Int, val H: Int, val HS: Int, val L: Int, val C4: Int, val V: Int) {
        val tok: IntArray = IntArray(t)
        val emb = FloatArray(t * C)
        val x = Array(t) { FloatArray(C) }
        val logits = Array(t) { FloatArray(V) }

        class BlockCache(t: Int, val C: Int, val H: Int, val HS: Int, val C4: Int) {
            val input = Array(t) { FloatArray(C) } // 进入该层 LN1 之前的 x
            val ln1 = Array(t) { FloatArray(C) }
            val ln1Mean = FloatArray(t); val ln1Istd = FloatArray(t)
            val qkv = Array(t) { FloatArray(3 * C) }
            val q = Array(t * H) { FloatArray(HS) }
            val k = Array(t * H) { FloatArray(HS) }
            val v = Array(t * H) { FloatArray(HS) }
            // 注意力概率，idx=i*H+h，长度 i+1，下三角；前向直接在其上计算，反向复用
            val p = Array(t * H) { idx -> FloatArray(idx / H + 1) }
            val att = Array(t) { FloatArray(C) }
            val ln2 = Array(t) { FloatArray(C) }
            val ln2Mean = FloatArray(t); val ln2Istd = FloatArray(t)
            val fc = Array(t) { FloatArray(C4) }
            val geluD = Array(t) { FloatArray(C4) }
            val mlp = Array(t) { FloatArray(C) }
            val res = Array(t) { FloatArray(C) }

            // —— 反向传播复用 scratch（每次 backward 前清零）——
            val dAtt = Array(t) { FloatArray(C) }
            val dQ = Array(t * H) { FloatArray(HS) }
            val dK = Array(t * H) { FloatArray(HS) }
            val dV = Array(t * H) { FloatArray(HS) }
            val dQkv = Array(t) { FloatArray(3 * C) }
            val dpp = FloatArray(t)         // 单个位置最长 t
            val proj = FloatArray(C)        // forward 投影临时
            val dMlp = FloatArray(C)
            val dFc = FloatArray(C4)
            val dLn2 = FloatArray(C)
            val dProj = FloatArray(C)
            val dLn1 = FloatArray(C)
        }

        val blocks = Array(L) { BlockCache(t, C, H, HS, C4) }
        val finalNorm = Array(t) { FloatArray(C) }
        val fnMean = FloatArray(t); val fnIstd = FloatArray(t)
        // backward 主干梯度 scratch
        val dFinal = Array(t) { FloatArray(C) }
        val dx = Array(t) { FloatArray(C) }
    }

    // 训练工作线程池：固定 4 线程复用，配合线程上限 4
    private val trainPool = java.util.concurrent.Executors.newFixedThreadPool(4)

    // 缓存池：按形状复用，消除每个 step 反复分配与 GC；多线程并行时各取各的
    private val cachePool = HashMap<String, ArrayDeque<Cache>>()
    @Synchronized
    private fun obtainCache(t: Int): Cache {
        val key = "$t,$C,$H,$HS,$L,$C4,$V"
        val dq = cachePool.getOrPut(key) { ArrayDeque() }
        return if (dq.isEmpty()) Cache(t, C, H, HS, L, C4, V) else dq.removeFirst()
    }
    @Synchronized
    private fun releaseCache(c: Cache) {
        val key = "${c.t},$C,$H,$HS,$L,$C4,$V"
        cachePool.getOrPut(key) { ArrayDeque() }.addLast(c)
    }

    // 线程局部梯度池：每步借还复用，避免每个 step 都重新分配整套梯度（手机端曾因此内存打爆触发 ANR）
    private val gradPool = ArrayDeque<Array<FloatArray>>()
    @Synchronized
    private fun borrowGrad(): Array<FloatArray> {
        val existing = gradPool.removeFirstOrNull()
        if (existing != null
            && existing.size == params.size
            && existing.indices.all { existing[it].size == params[it].size }) {
            return existing
        }
        return Array(params.size) { i -> FloatArray(params[i].size) }
    }
    @Synchronized
    private fun returnGrad(local: Array<FloatArray>) {
        gradPool.addLast(local)
    }

    /** 前向：输入 token 序列，返回 logits [t, V] 与缓存（训练用）。 */
    private fun forward(tokens: IntArray): Pair<Array<FloatArray>, Cache> {
        val t = tokens.size
        val c = obtainCache(t)
        for (i in 0 until t) c.tok[i] = tokens[i]

        // embedding
        for (i in 0 until t) {
            val id = tokens[i]
            for (d in 0 until C) {
                val v = wte.w[id * C + d] + wpe.w[i * C + d]
                c.emb[i * C + d] = v
                c.x[i][d] = v
            }
        }

        for (l in 0 until L) {
            val b = blocks[l]
            val bc = c.blocks[l]

            for (i in 0 until t) {
                // 保存该层输入（残差主干进入 LN1 前的值）
                System.arraycopy(c.x[i], 0, bc.input[i], 0, C)
                // LN1
                val (m1, s1) = layernorm(c.x[i], b.ln1w.w, b.ln1b.w, bc.ln1[i])
                bc.ln1Mean[i] = m1; bc.ln1Istd[i] = s1
                // QKV
                linear(bc.ln1[i], b.qkvW.w, b.qkvB.w, 3 * C, C, bc.qkv[i])
                for (h in 0 until H) for (d in 0 until HS) {
                    bc.q[i * H + h][d] = bc.qkv[i][h * HS + d]
                    bc.k[i * H + h][d] = bc.qkv[i][C + h * HS + d]
                    bc.v[i * H + h][d] = bc.qkv[i][2 * C + h * HS + d]
                }
            }

            // 因果多头注意力：直接在预分配的 p 上算分数→softmax，无新分配
            val scale = 1f / sqrt(HS.toFloat())
            for (h in 0 until H) {
                for (i in 0 until t) {
                    val pp = bc.p[i * H + h]
                    var mx = Float.NEGATIVE_INFINITY
                    for (j in 0..i) {
                        var s = 0f
                        for (d in 0 until HS) s += bc.q[i * H + h][d] * bc.k[j * H + h][d]
                        s *= scale
                        pp[j] = s
                        if (s > mx) mx = s
                    }
                    var sum = 0f
                    for (j in 0..i) { pp[j] = kotlin.math.exp(pp[j] - mx); sum += pp[j] }
                    for (j in 0..i) pp[j] /= sum
                    for (d in 0 until HS) {
                        var o = 0f
                        for (j in 0..i) o += pp[j] * bc.v[j * H + h][d]
                        bc.att[i][h * HS + d] = o
                    }
                }
            }

            for (i in 0 until t) {
                // 注意力输出投影 + 残差（proj 用 scratch 复用）
                val proj = bc.proj
                linear(bc.att[i], b.projW.w, b.projB.w, C, C, proj)
                for (d in 0 until C) c.x[i][d] += proj[d]

                // LN2
                val (m2, s2) = layernorm(c.x[i], b.ln2w.w, b.ln2b.w, bc.ln2[i])
                bc.ln2Mean[i] = m2; bc.ln2Istd[i] = s2
                // MLP
                linear(bc.ln2[i], b.fcW.w, b.fcB.w, C4, C, bc.fc[i])
                for (j in 0 until C4) bc.fc[i][j] = gelu(bc.fc[i][j], bc.geluD[i])
                linear(bc.fc[i], b.fcProjW.w, b.fcProjB.w, C, C4, bc.mlp[i])
                for (d in 0 until C) {
                    bc.res[i][d] = c.x[i][d]
                    c.x[i][d] += bc.mlp[i][d]
                }
            }
        }

        // 最终 LN
        for (i in 0 until t) {
            val (mf, sf) = layernorm(c.x[i], lnfW.w, lnfB.w, c.finalNorm[i])
            c.fnMean[i] = mf; c.fnIstd[i] = sf
        }

        // 输出头（与 wte 共享权重），logits 在 Cache 内复用
        val logits = c.logits
        for (i in 0 until t) {
            val li = logits[i]
            val fn = c.finalNorm[i]
            for (v in 0 until V) {
                var s = 0f
                val base = v * C
                for (d in 0 until C) s += fn[d] * wte.w[base + d]
                li[v] = s
            }
        }
        return logits to c
    }

    // ---------- 反向 ----------

    /**
     * 给定 softmax-交叉熵对 logits 的梯度 dlogits [t,V]，累加到各参数梯度。
     */
    private fun backward(dlogits: Array<FloatArray>, c: Cache) {
        val t = c.t
        // 主干梯度 scratch 清零（跨 step 复用，必须清）
        for (i in 0 until t) c.dFinal[i].fill(0f)
        for (i in 0 until t) c.dx[i].fill(0f)
        val dFinal = c.dFinal
        val dx = c.dx

        val wteG = gradOf(wte)
        for (i in 0 until t) {
            for (v in 0 until V) {
                val g = dlogits[i][v]
                for (d in 0 until C) {
                    wteG[v * C + d] += g * c.finalNorm[i][d]
                    dFinal[i][d] += g * wte.w[v * C + d]
                }
            }
        }

        // 最终 LN 反向
        for (i in 0 until t) {
            layernormBack(c.x[i], dFinal[i], lnfW.w, gradOf(lnfW), gradOf(lnfB), dx[i],
                c.fnMean[i], c.fnIstd[i])
        }

        for (l in L - 1 downTo 0) {
            val b = blocks[l]
            val bc = c.blocks[l]

            // 清零本层 scratch
            for (i in 0 until t) bc.dAtt[i].fill(0f)
            for (i in 0 until t * H) { bc.dQ[i].fill(0f); bc.dK[i].fill(0f); bc.dV[i].fill(0f) }
            for (i in 0 until t) bc.dQkv[i].fill(0f)
            val dAtt = bc.dAtt; val dQ = bc.dQ; val dK = bc.dK; val dV = bc.dV
            val dQkv = bc.dQkv

            // 残差：MLP 路径（scratch 复用）
            val dMlp = bc.dMlp; val dFc = bc.dFc; val dLn2 = bc.dLn2
            for (i in 0 until t) {
                System.arraycopy(dx[i], 0, dMlp, 0, C)
                dFc.fill(0f)
                linearBack(bc.fc[i], dMlp, b.fcProjW.w, gradOf(b.fcProjW), b.fcProjB.w, gradOf(b.fcProjB),
                    dFc, C, C4)
                for (j in 0 until C4) dFc[j] *= bc.geluD[i][j]
                dLn2.fill(0f)
                linearBack(bc.ln2[i], dFc, b.fcW.w, gradOf(b.fcW), b.fcB.w, gradOf(b.fcB), dLn2, C4, C)
                layernormBack(bc.res[i], dLn2, b.ln2w.w, gradOf(b.ln2w), gradOf(b.ln2b), dx[i],
                    bc.ln2Mean[i], bc.ln2Istd[i])
            }

            // 注意力路径
            val dProj = bc.dProj
            for (i in 0 until t) {
                System.arraycopy(dx[i], 0, dProj, 0, C)
                linearBack(bc.att[i], dProj, b.projW.w, gradOf(b.projW), b.projB.w, gradOf(b.projB),
                    dAtt[i], C, C)
            }

            // 注意力内部反向
            val scale = 1f / sqrt(HS.toFloat())
            val dpp = bc.dpp
            for (h in 0 until H) {
                for (i in 0 until t) {
                    val pp = bc.p[i * H + h]
                    var dpSum = 0f
                    for (j in 0..i) {
                        var s = 0f
                        for (d in 0 until HS) s += dAtt[i][h * HS + d] * bc.v[j * H + h][d]
                        dpp[j] = s
                        dpSum += pp[j] * s
                    }
                    for (j in 0..i) {
                        val ds = pp[j] * (dpp[j] - dpSum)
                        for (dd in 0 until HS) {
                            dV[j * H + h][dd] += pp[j] * dAtt[i][h * HS + dd]
                            dQ[i * H + h][dd] += ds * bc.k[j * H + h][dd] * scale
                            dK[j * H + h][dd] += ds * bc.q[i * H + h][dd] * scale
                        }
                    }
                }
            }

            val dLn1 = bc.dLn1
            for (i in 0 until t) {
                for (h in 0 until H) for (d in 0 until HS) {
                    dQkv[i][h * HS + d] = dQ[i * H + h][d]
                    dQkv[i][C + h * HS + d] = dK[i * H + h][d]
                    dQkv[i][2 * C + h * HS + d] = dV[i * H + h][d]
                }
                dLn1.fill(0f)
                linearBack(bc.ln1[i], dQkv[i], b.qkvW.w, gradOf(b.qkvW), b.qkvB.w, gradOf(b.qkvB),
                    dLn1, 3 * C, C)
                layernormBack(bc.input[i], dLn1, b.ln1w.w, gradOf(b.ln1w), gradOf(b.ln1b), dx[i],
                    bc.ln1Mean[i], bc.ln1Istd[i])
            }
        }

        // embedding 梯度（残差主干传到第一层的梯度）
        val wteG2 = gradOf(wte)
        val wpeG = gradOf(wpe)
        for (i in 0 until t) {
            val id = c.tok[i]
            for (d in 0 until C) {
                wteG2[id * C + d] += dx[i][d]
                wpeG[i * C + d] += dx[i][d]
            }
        }
    }

    // ---------- 训练一步：前向 + 交叉熵 + 反向，返回平均 loss ----------

    /**
     * 训练一个 batch。isCancelled 非空时，在每条序列开始前检查，
     * 返回 true 则立即中止并返回 NaN，让停止操作的延迟降到单条序列以内。
     */
    /**
     * labelSmooth > 0 时启用标签平滑（通顺度奖惩的"惩罚"侧）：不再把目标字符
     * 当成 100% 确定，抑制模型过度自信与退化复读；默认 0 时与旧行为完全一致。
     */
    fun trainBatch(
        batch: Array<IntArray>,
        isCancelled: (() -> Boolean)? = null,
        labelSmooth: Float = 0f
    ): Float {
        zeroGrad()
        val smoothV = if (V > 0) labelSmooth / V else 0f
        val nSamples = batch.size
        // 手机端内存有限：线程上限 4，避免多份完整梯度与缓存同时分配把内存打爆
        val nThreads = minOf(nSamples, Runtime.getRuntime().availableProcessors().coerceAtLeast(1), 4)
        val losses = FloatArray(nSamples) { Float.NaN }

        val worker: (List<Int>) -> Unit = w@{ idxs ->
            // 本线程局部梯度缓冲，从池中借取并清零，用完归还
            val local = borrowGrad()
            for (arr in local) arr.fill(0f)
            threadLocalGrads.set(local)
            try {
                for (bi in idxs) {
                    if (isCancelled?.invoke() == true) return@w
                    losses[bi] = trainOne(batch[bi], labelSmooth, smoothV)
                }
            } finally {
                threadLocalGrads.remove()
                // 合并到全局梯度
                synchronized(params) {
                    for (i in params.indices) {
                        val pg = params[i].g; val lg = local[i]
                        for (j in pg.indices) pg[j] += lg[j]
                    }
                }
                returnGrad(local)
            }
        }

        if (nThreads <= 1) {
            worker((0 until nSamples).toList())
        } else {
            val chunks = (0 until nSamples).toList().chunked((nSamples + nThreads - 1) / nThreads)
            // 复用固定线程池，避免每个 step 反复创建/销毁线程的开销
            val latch = java.util.concurrent.CountDownLatch(chunks.size)
            for (idxs in chunks) {
                trainPool.execute {
                    try {
                        worker(idxs)
                    } catch (_: Throwable) {
                        // 异常不允许打断 latch，避免整步永久等待
                    } finally {
                        latch.countDown()
                    }
                }
            }
            latch.await()
        }

        if (isCancelled?.invoke() == true) return Float.NaN
        var totalLoss = 0f
        var validSamples = 0
        var nTokens = 0
        for (l in losses) if (!l.isNaN()) { totalLoss += l; validSamples++ }
        for (tokens in batch) nTokens += tokens.size - 1
        // 全部样本都失败：必须返回 NaN 让上层中止，不能伪装成 loss=0
        if (validSamples == 0) return Float.NaN
        if (nTokens > 0) {
            // 与旧版一致：梯度按 (token 数 × 样本数) 缩放
            val inv = 1f / (nTokens * nSamples)
            for (p in params) for (i in p.g.indices) p.g[i] *= inv
        }

        // 全局梯度范数裁剪（maxNorm=1.0，nanoGPT 标配）：防止深层网络梯度爆炸产生 NaN
        var normSq = 0.0
        for (p in params) {
            for (i in p.g.indices) {
                val g = p.g[i]
                normSq += g.toDouble() * g
            }
        }
        val norm = sqrt(normSq)
        if (norm > 1.0) {
            val clip = (1.0 / norm).toFloat()
            for (p in params) for (i in p.g.indices) p.g[i] *= clip
        }
        return totalLoss / validSamples
    }

    /** 单样本前向+交叉熵+反向，返回该样本平均 loss（梯度写入当前线程的 gOverride）。 */
    private fun trainOne(tokens: IntArray, labelSmooth: Float, smoothV: Float): Float {
        val t = tokens.size
        val (logits, cache) = forward(tokens)
        val dLogits = logits
        var loss = 0f
        for (i in 0 until t - 1) {
            val target = tokens[i + 1]
            val lg = dLogits[i]
            var mx = Float.NEGATIVE_INFINITY
            for (v in 0 until V) if (lg[v] > mx) mx = lg[v]
            var sum = 0f
            for (v in 0 until V) { lg[v] = kotlin.math.exp(lg[v] - mx); sum += lg[v] }
            loss += (-kotlin.math.ln(lg[target] / sum))
            for (v in 0 until V) {
                val p = lg[v] / sum
                val targetProb = if (v == target) 1f - labelSmooth + smoothV else smoothV
                lg[v] = p - targetProb
            }
        }
        dLogits[t - 1].fill(0f)
        backward(dLogits, cache)
        releaseCache(cache)
        return loss / (t - 1)
    }

    // ---------- 生成 ----------

    /**
     * 根据当前上下文采样下一个 token。
     * repPenalty > 1 时对上下文里已经出现过的 token 降低 logit（重复惩罚），
     * 正 logit 除以系数、负 logit 乘以系数（HuggingFace 风格，避免符号翻转）。
     */
    private fun sampleNext(ctx: List<Int>, temperature: Float, rnd: Random, repPenalty: Float): Int {
        val window = if (ctx.size <= T) ctx.toIntArray()
        else ctx.subList(ctx.size - T, ctx.size).toIntArray()
        val (logits, _) = forward(window)
        val raw = logits.last()
        val lg = if (repPenalty == 1.0f) raw else {
            val adj = raw.copyOf()
            val seen = HashSet<Int>()
            for (id in ctx) if (seen.add(id)) {
                adj[id] = if (adj[id] > 0f) adj[id] / repPenalty else adj[id] * repPenalty
            }
            adj
        }
        if (temperature <= 0f) {
            var best = 0
            for (v in 1 until V) if (lg[v] > lg[best]) best = v
            return best
        }
        var mx = Float.NEGATIVE_INFINITY
        for (v in 0 until V) { val s = lg[v] / temperature; if (s > mx) mx = s }
        var sum = 0f
        val probs = FloatArray(V)
        for (v in 0 until V) { probs[v] = kotlin.math.exp(lg[v] / temperature - mx); sum += probs[v] }
        var r = rnd.nextFloat() * sum
        for (v in 0 until V) { r -= probs[v]; if (r <= 0f) return v }
        return V - 1
    }

    /** 一次性生成（内部复用流式接口）。temperature<=0 时贪心解码。 */
    @Synchronized
    fun generate(
        prompt: IntArray, maxNew: Int, temperature: Float, rnd: Random,
        repPenalty: Float = 1.0f
    ): IntArray {
        val collected = ArrayList<Int>(maxNew)
        generateStream(prompt, maxNew, temperature, rnd, repPenalty) { id, _ -> collected.add(id); true }
        return collected.toIntArray()
    }

    /**
     * 流式生成：每产生一个 token 回调 onToken(id, index)，回调返回 false 可立即中止。
     * repPenalty > 1 启用重复惩罚。
     * @return 实际生成的 token 个数
     */
    @Synchronized
    fun generateStream(
        prompt: IntArray,
        maxNew: Int,
        temperature: Float,
        rnd: Random,
        repPenalty: Float = 1.0f,
        onToken: (id: Int, index: Int) -> Boolean
    ): Int {
        val ctx = ArrayList<Int>()
        for (id in prompt) if (id in 0 until V) ctx.add(id)
        if (ctx.isEmpty()) ctx.add(0)
        var count = 0
        for (step in 0 until maxNew) {
            val next = sampleNext(ctx, temperature, rnd, repPenalty)
            ctx.add(next)
            count++
            if (!onToken(next, step)) break
        }
        return count
    }
}
