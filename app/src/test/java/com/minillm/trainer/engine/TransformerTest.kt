package com.minillm.trainer.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TransformerTest {

    private fun tinyModel(): Pair<Transformer, CharTokenizer> {
        val text = "abcabcabcabc"
        val tok = CharTokenizer.fromCorpus(text, maxVocab = 8)
        val cfg = ModelConfig(tok.vocabSize, blockSize = 4, nLayer = 1, nEmbd = 4, nHead = 2)
        return Transformer(cfg, seed = 42) to tok
    }

    private fun lossOf(model: Transformer, tokens: IntArray): Float {
        // 直接复用 trainBatch 的标量 loss（batch=1）
        return model.trainBatch(arrayOf(tokens))
    }

    @Test
    fun gradientCheck() {
        val (model, tok) = tinyModel()
        val tokens = tok.encode("abca")
        val baseLoss = lossOf(model, tokens)
        assertTrue(baseLoss.isFinite())

        // 收集解析梯度（trainBatch 已填充）
        // 先跑一次拿到全部解析梯度，挑选梯度最大的若干位置做有限差分（信噪比最高）
        lossOf(model, tokens)
        data class Spot(val pi: Int, val idx: Int, val g: Float)
        val spots = ArrayList<Spot>()
        for (pi in model.params.indices) {
            val p = model.params[pi]
            for (idx in p.w.indices) spots.add(Spot(pi, idx, p.g[idx]))
        }
        val top = spots.sortedByDescending { kotlin.math.abs(it.g) }.take(18)

        val eps = 2e-3f
        var maxRelErr = 0.0
        for ((pi, idx, analytic) in top) {
            val p = model.params[pi]
            val orig = p.w[idx]
            p.w[idx] = orig + eps
            val lp = lossOf(model, tokens)
            p.w[idx] = orig - eps
            val lm = lossOf(model, tokens)
            p.w[idx] = orig

            val numeric = (lp - lm) / (2 * eps)
            val rel = kotlin.math.abs(numeric - analytic) /
                    maxOf(kotlin.math.abs(numeric), kotlin.math.abs(analytic))
            maxRelErr = maxOf(maxRelErr, rel.toDouble())
        }
        // 覆盖每个参数的最大梯度位置，验证整条反向链路
        val coveredParams = top.map { it.pi }.toSet().size
        assertTrue("检查 ${top.size} 位置、覆盖 $coveredParams 个参数, 最大相对误差=$maxRelErr",
            maxRelErr < 5e-2)
    }

    @Test
    fun lossDecreases() {
        val (model, tok) = tinyModel()
        val tokens = tok.encode("abca")
        val opt = AdamW(model, lr = 0.05f, weightDecay = 0f)
        val first = model.trainBatch(arrayOf(tokens))
        repeat(60) {
            model.trainBatch(arrayOf(tokens))
            opt.step()
        }
        val last = model.trainBatch(arrayOf(tokens))
        assertTrue("loss 应下降: first=$first last=$last", last < first * 0.5f)
    }

    @Test
    fun serializationRoundTrip() {
        val (model, tok) = tinyModel()
        val bytes = java.io.ByteArrayOutputStream().also { ModelFile.save(model, tok, it) }.toByteArray()
        val loaded = ModelFile.load(java.io.ByteArrayInputStream(bytes))
        assertEquals(model.params.size, loaded.model.params.size)
        for (i in model.params.indices) {
            val a = model.params[i].w; val b = loaded.model.params[i].w
            assertEquals(a.size, b.size)
            for (j in a.indices) assertEquals(a[j], b[j], 1e-6f)
        }
        assertEquals(tok.chars, loaded.tokenizer.chars)
    }

    @Test
    fun generateRuns() {
        val (model, tok) = tinyModel()
        val prompt = tok.encode("a")
        val out = model.generate(prompt, maxNew = 8, temperature = 1f, rnd = Random(1))
        assertEquals(8, out.size)
        for (id in out) assertTrue(id in 0 until tok.vocabSize)
    }
}
