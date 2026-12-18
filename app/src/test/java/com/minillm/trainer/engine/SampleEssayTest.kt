package com.minillm.trainer.engine

import java.io.File
import org.junit.Test
import kotlin.random.Random

class SampleEssayTest {
    @Test
    fun sample() {
        val f = File("/home/user/Doubao/chats/38456483085548802/作文模型_七年级_3200步_64层.mllm")
        val (m, tok) = f.inputStream().use { ModelFile.load(it) }
        println("cfg=${m.cfg} params=${m.params.sumOf { it.size }}")
        for (p in listOf("标题：我的奶奶\n", "标题：春\n", "我的同桌", "标题：赛")) {
            val ids = tok.encode(p)
            // greedy
            val g = m.generate(ids, maxNew = 100, temperature = 0f, rnd = Random(1), repPenalty = 1.1f)
            println("=== 贪心 ($p) ===")
            println(tok.decode(g))
            // temperature 0.6
            val s = m.generate(ids, maxNew = 100, temperature = 0.6f, rnd = Random(3), repPenalty = 1.2f)
            println("=== temp0.6 ($p) ===")
            println(tok.decode(s))
        }
    }
}
