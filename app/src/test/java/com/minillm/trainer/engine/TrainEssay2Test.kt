package com.minillm.trainer.engine

import java.io.File
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * 第二版训练（配方优化）：64 层 / 3200 步保持不变，
 * batch 提到 8、学习率 8e-4 峰值、去掉标签平滑、weightDecay 降到 1e-3，
 * 每 400 步落一个检查点，避免长跑中断丢进度。
 */
class TrainEssay2Test {

    private val corpusPath = "/home/user/Doubao/chats/38456483085548802/作文语料_七年级上册+下册_10万字.txt"
    private val outPath = "/home/user/Doubao/chats/38456483085548802/作文模型_七年级_3200步_64层.mllm"
    private val ckptPath = "/home/user/Doubao/chats/38456483085548802/训练检查点.mllm"
    private val progressPath = "/home/user/Doubao/chats/38456483085548802/corpus_train2_progress.txt"

    private class AdamWSched(model: Transformer, val weightDecay: Float = 0.001f) {
        var lr: Float = 1e-3f
        private val m = Array(model.params.size) { FloatArray(model.params[it].size) }
        private val v = Array(model.params.size) { FloatArray(model.params[it].size) }
        private var t = 0
        private val beta1 = 0.9f
        private val beta2 = 0.999f
        private val eps = 1e-8f

        fun step(model: Transformer) {
            t++
            val bc1 = 1f - beta1
            val bc2 = 1f - beta2
            val bias1 = (1.0 - Math.pow(beta1.toDouble(), t.toDouble())).toFloat()
            val bias2 = (1.0 - Math.pow(beta2.toDouble(), t.toDouble())).toFloat()
            for (pi in model.params.indices) {
                val p = model.params[pi]
                val mp = m[pi]; val vp = v[pi]
                for (i in p.w.indices) {
                    val g = p.g[i]
                    mp[i] = beta1 * mp[i] + bc1 * g
                    vp[i] = beta2 * vp[i] + bc2 * g * g
                    val mHat = mp[i] / bias1
                    val vHat = vp[i] / bias2
                    p.w[i] -= lr * (mHat / (kotlin.math.sqrt(vHat) + eps) + weightDecay * p.w[i])
                }
            }
        }
    }

    @Test
    fun trainEssayModel() {
        val text = File(corpusPath).readText()
        val tok = CharTokenizer.fromCorpus(text, maxVocab = 2400)
        val data = tok.encode(text)

        val T = 64
        val steps = 3200
        val batchSize = 8
        val baseLr = 8e-4f
        val minLr = 1e-4f
        val cfg = ModelConfig(tok.vocabSize, blockSize = T, nLayer = 64, nEmbd = 128, nHead = 4)
        val model = Transformer(cfg, seed = 20261127)

        val opt = AdamWSched(model)
        val rnd = Random(20261127)
        val warmup = 200
        val logInterval = 20
        val prog = File(progressPath)
        prog.writeText("start vocab=${tok.vocabSize} data=${data.size} params=${model.params.sumOf { it.size }}\n")

        val startMs = System.currentTimeMillis()
        var last = Float.NaN
        for (step in 1..steps) {
            val lrNow = if (step <= warmup) {
                baseLr * step / warmup
            } else {
                val p = (step - warmup).toDouble() / (steps - warmup)
                (minLr + (baseLr - minLr) * 0.5 * (1.0 + cos(Math.PI * p))).toFloat()
            }
            val batch = Array(batchSize) {
                val s = rnd.nextInt(data.size - T)
                data.copyOfRange(s, s + T)
            }
            val loss = model.trainBatch(batch, null, labelSmooth = 0f)
            if (loss.isNaN()) {
                prog.appendText("step $step loss NaN, abort\n")
                error("loss 发散")
            }
            opt.lr = lrNow
            opt.step(model)
            last = loss
            if (step % logInterval == 0 || step == 1) {
                val el = (System.currentTimeMillis() - startMs) / 1000.0
                val line = "step $step/$steps loss=%.4f lr=%.2e %.1fs\n".format(loss, lrNow, el)
                println(line.trim())
                prog.appendText(line)
            }
            if (step % 400 == 0) {
                File(ckptPath).outputStream().use { ModelFile.save(model, tok, it) }
            }
        }

        File(outPath).outputStream().use { ModelFile.save(model, tok, it) }
        File(outPath.removeSuffix(".mllm") + ".meta").writeText(
            """{"trained":true,"messages":[],"web":false,"think":false,"fluency":true,"chatVisited":false,"finalLoss":$last}"""
        )
        prog.appendText("done loss=$last\n")
        File(ckptPath).delete()
    }
}
