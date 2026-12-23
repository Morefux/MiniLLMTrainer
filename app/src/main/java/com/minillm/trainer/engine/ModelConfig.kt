package com.minillm.trainer.engine

import java.io.DataInputStream
import java.io.DataOutputStream

data class ModelConfig(
    val vocabSize: Int,
    val blockSize: Int,   // 上下文长度 T
    val nLayer: Int,      // Transformer 层数 L
    val nEmbd: Int,       // 隐藏维度 C
    val nHead: Int,       // 注意力头数 H
    // 思维发散强度 0-100：随模型文件保存，默认 50 保持旧版的采样风格
    var divergence: Int = DEFAULT_DIVERGENCE
) {
    init {
        require(nEmbd % nHead == 0) { "nEmbd 必须能被 nHead 整除" }
        require(divergence in 0..100) { "思维发散必须在 0-100 之间" }
    }

    val headSize: Int get() = nEmbd / nHead

    /**
     * 把各生成场景原来的基础温度按发散强度缩放。
     * 0 = 贪心续写；50 = 与旧版完全一致；100 = 基础温度的 1.8 倍。
     */
    fun samplingTemperature(base: Float): Float {
        val d = divergence.coerceIn(0, 100)
        return when (d) {
            0 -> 0f
            50 -> base
            else -> base * (0.2f + 1.6f * d / 100f)
        }
    }

    fun save(out: DataOutputStream) {
        out.writeInt(vocabSize)
        out.writeInt(blockSize)
        out.writeInt(nLayer)
        out.writeInt(nEmbd)
        out.writeInt(nHead)
    }

    companion object {
        const val DEFAULT_DIVERGENCE = 50

        fun load(input: DataInputStream) = ModelConfig(
            input.readInt(), input.readInt(), input.readInt(), input.readInt(), input.readInt()
        )
    }
}
