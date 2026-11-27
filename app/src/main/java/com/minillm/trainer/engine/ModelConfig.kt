package com.minillm.trainer.engine

import java.io.DataInputStream
import java.io.DataOutputStream

data class ModelConfig(
    val vocabSize: Int,
    val blockSize: Int,   // 上下文长度 T
    val nLayer: Int,      // Transformer 层数 L
    val nEmbd: Int,       // 隐藏维度 C
    val nHead: Int        // 注意力头数 H
) {
    init {
        require(nEmbd % nHead == 0) { "nEmbd 必须能被 nHead 整除" }
    }

    val headSize: Int get() = nEmbd / nHead

    fun save(out: DataOutputStream) {
        out.writeInt(vocabSize)
        out.writeInt(blockSize)
        out.writeInt(nLayer)
        out.writeInt(nEmbd)
        out.writeInt(nHead)
    }

    companion object {
        fun load(input: DataInputStream) = ModelConfig(
            input.readInt(), input.readInt(), input.readInt(), input.readInt(), input.readInt()
        )
    }
}
