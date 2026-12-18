package com.minillm.trainer.engine

import java.io.File
import org.junit.Test
import kotlin.random.Random

class SampleEssay3Test {
    @Test
    fun samplePractical() {
        val f = File("/home/user/Doubao/chats/38456483085548802/作文模型_七年级_实用版_4000步_8层.mllm")
        val (m, tok) = f.inputStream().use { ModelFile.load(it) }
        println("cfg=${m.cfg} params=${m.params.sumOf { it.size }}")
        val prompts = listOf("标题：我的奶奶\n", "标题：春\n", "标题：那一次，我长大了\n")
        for (p in prompts) {
            for ((temp, rep) in listOf(0.7f to 1.3f, 0.85f to 1.5f)) {
                val g = m.generate(tok.encode(p), maxNew = 200, temperature = temp, rnd = Random(7), repPenalty = rep)
                println("=== temp=$temp rep=$rep ($p) ===")
                println(tok.decode(g))
            }
        }
        // 贪心看最稳的样子
        val g = m.generate(tok.encode("标题：我的奶奶\n"), maxNew = 200, temperature = 0f, rnd = Random(1), repPenalty = 1.2f)
        println("=== 贪心 rep=1.2 ===")
        println(tok.decode(g))
    }
}
