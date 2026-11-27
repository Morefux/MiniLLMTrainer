package com.minillm.trainer.engine

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * 模型文件格式（.mllm，小端二进制）：
 *   magic "MINILLM1" | ModelConfig | CharTokenizer | 按 params 顺序的 float32 权重
 * 训练状态（Adam 动量）不包含在内，导出的是可直接推理/继续训练的权重。
 */
object ModelFile {

    private const val MAGIC = "MINILLM1"

    fun save(model: Transformer, tokenizer: CharTokenizer, stream: OutputStream) {
        DataOutputStream(BufferedOutputStream(stream)).use { out ->
            out.write(MAGIC.toByteArray(Charsets.US_ASCII))
            model.cfg.save(out)
            tokenizer.save(out)
            for (p in model.params) {
                // 批量写入，避免逐元素调用开销
                val buf = ByteArray(p.w.size * 4)
                for (i in p.w.indices) {
                    val bits = java.lang.Float.floatToRawIntBits(p.w[i])
                    buf[i * 4] = (bits and 0xFF).toByte()
                    buf[i * 4 + 1] = ((bits shr 8) and 0xFF).toByte()
                    buf[i * 4 + 2] = ((bits shr 16) and 0xFF).toByte()
                    buf[i * 4 + 3] = ((bits shr 24) and 0xFF).toByte()
                }
                out.write(buf)
            }
            out.flush()
        }
    }

    data class Loaded(val model: Transformer, val tokenizer: CharTokenizer)

    /** 只读取文件头里的模型配置，不加载权重，用于列表快速展示。 */
    fun peekConfig(stream: InputStream): ModelConfig {
        val input = DataInputStream(BufferedInputStream(stream))
        val magicBytes = ByteArray(MAGIC.length)
        input.readFully(magicBytes)
        check(String(magicBytes, Charsets.US_ASCII) == MAGIC) { "不是有效的 MiniLLM 模型文件" }
        return ModelConfig.load(input)
    }

    fun load(stream: InputStream): Loaded {
        val input = DataInputStream(BufferedInputStream(stream))
        val magicBytes = ByteArray(MAGIC.length)
        input.readFully(magicBytes)
        check(String(magicBytes, Charsets.US_ASCII) == MAGIC) { "不是有效的 MiniLLM 模型文件" }
        val cfg = ModelConfig.load(input)
        val tokenizer = CharTokenizer.load(input)
        check(tokenizer.vocabSize == cfg.vocabSize) { "词表大小与模型配置不匹配" }
        val model = Transformer(cfg, seed = 0)
        for (p in model.params) {
            val buf = ByteArray(p.size * 4)
            input.readFully(buf)
            for (i in 0 until p.size) {
                val bits = (buf[i * 4].toInt() and 0xFF) or
                        ((buf[i * 4 + 1].toInt() and 0xFF) shl 8) or
                        ((buf[i * 4 + 2].toInt() and 0xFF) shl 16) or
                        ((buf[i * 4 + 3].toInt() and 0xFF) shl 24)
                p.w[i] = java.lang.Float.intBitsToFloat(bits)
            }
        }
        // 自动修复文件里可能存在的 NaN/Inf，避免坏模型一训练就中止
        model.sanitizeWeights()
        return Loaded(model, tokenizer)
    }
}
