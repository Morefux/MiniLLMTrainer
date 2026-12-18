package com.minillm.trainer.engine

import java.io.File
import org.junit.Test
import kotlin.random.Random

class SampleEssay2Test {
    @Test
    fun sweep() {
        val f = File("/home/user/Doubao/chats/38456483085548802/作文模型_七年级_3200步_64层.mllm")
        val (m, tok) = f.inputStream().use { ModelFile.load(it) }
        val prompts = listOf("标题：我的奶奶\n", "标题：春\n")
        val cfgs = listOf(
            Triple(0.5f, 1.4f, 1), Triple(0.7f, 1.4f, 2),
            Triple(0.85f, 1.6f, 3), Triple(0.95f, 1.8f, 4)
        )
        for (p in prompts) {
            for ((temp, rep, seed) in cfgs) {
                val g = m.generate(tok.encode(p), maxNew = 120, temperature = temp, rnd = Random(seed + 100), repPenalty = rep)
                println("=== temp=$temp rep=$rep ($p) ===")
                println(tok.decode(g))
            }
        }
    }
}
