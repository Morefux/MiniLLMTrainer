package com.minillm.trainer.engine

import java.io.File
import org.junit.Test
import kotlin.math.cos
import kotlin.random.Random

/**
 * 第三轮训练：大语料 + 长上下文 + 更多步数。
 * 8 层 / 224 维 / 4 头 / 上下文 512 / 12000 步 / batch 4，
 * 语料 30 万字级（950 篇，2790 字符）。
 *
 * 支持断点续训：每 50 步写一次检查点（临时文件原子改名）；检查点自带步数标记，
 * 从权重所在步数继续（Adam 动量不持久化，续训时动量清零冷启动，权重保留）。
 */
class TrainEssay4Test {

    private val corpusPath = "/home/user/Doubao/chats/38456483085548802/作文语料_七年级_30万字.txt"
    private val outPath = "/home/user/Doubao/chats/38456483085548802/作文模型_七年级_30万字_12000步_T512.mllm"
    private val ckptPath = "/home/user/Doubao/chats/38456483085548802/训练检查点_30万字.mllm"
    private val ckptTmpPath = "/home/user/Doubao/chats/38456483085548802/训练检查点_30万字.tmp.mllm"
    private val ckptStepPath = "/home/user/Doubao/chats/38456483085548802/训练检查点_30万字_step.txt"
    private val progressPath = "/home/user/Doubao/chats/38456483085548802/corpus_train4_progress.txt"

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
    fun train300kT512() {
        val text = File(corpusPath).readText()
        val ckpt = File(ckptPath)
        val ckptStepFile = File(ckptStepPath)
        val prog = File(progressPath)

        val T = 512
        val steps = 12000
        val batchSize = 4
        val baseLr = 1e-3f
        val minLr = 1e-4f

        val model: Transformer
        val tok: CharTokenizer
        var startStep = 0

        if (ckpt.exists()) {
            val loaded = ModelFile.load(ckpt.inputStream())
            model = loaded.model
            tok = loaded.tokenizer
            // 检查点自带步数标记优先；没有标记时再回退到进度文件最后一步。
            startStep = ckptStepFile.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull()
                ?: prog.readLines()
                    .lastOrNull { it.startsWith("step ") }
                    ?.let { Regex("step (\\d+)").find(it) }
                    ?.groupValues?.get(1)?.toIntOrNull() ?: 0
            prog.appendText("resume from step $startStep ckpt=${ckpt.length()} bytes\n")
        } else {
            tok = CharTokenizer.fromCorpus(text, maxVocab = 3200)
            val cfg = ModelConfig(tok.vocabSize, blockSize = T, nLayer = 8, nEmbd = 224, nHead = 4)
            model = Transformer(cfg, seed = 20261127)
            ckptStepFile.delete()
            File(ckptTmpPath).delete()
            prog.writeText("start vocab=${tok.vocabSize} data=${text.length} params=${model.params.sumOf { it.size }} T=$T L=8 C=224 batch=$batchSize steps=$steps\n")
        }

        val data = tok.encode(text)
        val opt = AdamWSched(model)
        val rnd = Random(20261128)
        val warmup = 250
        val logInterval = 20
        val ckptInterval = 50

        val startMs = System.currentTimeMillis()
        var last = Float.NaN
        for (step in (startStep + 1)..steps) {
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
            if (step % ckptInterval == 0) {
                // 先写临时文件再原子改名，避免重启打断导致检查点写坏。
                File(ckptTmpPath).outputStream().use { ModelFile.save(model, tok, it) }
                File(ckptTmpPath).renameTo(File(ckptPath))
                ckptStepFile.writeText(step.toString())
            }
        }

        File(outPath).outputStream().use { ModelFile.save(model, tok, it) }
        File(outPath.removeSuffix(".mllm") + ".meta").writeText(
            """{"trained":true,"messages":[],"web":false,"think":false,"fluency":true,"chatVisited":false,"finalLoss":$last}"""
        )
        prog.appendText("done loss=$last\n")
        File(ckptPath).delete()
        ckptStepFile.delete()
        File(ckptTmpPath).delete()
    }
}
