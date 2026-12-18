package com.minillm.trainer.engine

import java.io.File
import org.junit.Test
import kotlin.random.Random

class Bench512Test {
    @Test
    fun bench() {
        val text = File("/home/user/Doubao/chats/38456483085548802/作文语料_七年级上册+下册_10万字.txt").readText()
        val tok = CharTokenizer.fromCorpus(text, maxVocab = 2400)
        val data = tok.encode(text)
        val rnd = Random(1)
        for ((T, batch) in listOf(512 to 4, 512 to 8, 256 to 8)) {
            val cfg = ModelConfig(tok.vocabSize, blockSize = T, nLayer = 8, nEmbd = 224, nHead = 4)
            val m = Transformer(cfg, seed = 1)
            // 预热 2 步
            repeat(2) {
                val b = Array(batch) { val s = rnd.nextInt(data.size - T); data.copyOfRange(s, s + T) }
                m.trainBatch(b, null, 0f)
            }
            val rt = Runtime.getRuntime()
            val t0 = System.currentTimeMillis()
            val N = 5
            repeat(N) {
                val b = Array(batch) { val s = rnd.nextInt(data.size - T); data.copyOfRange(s, s + T) }
                m.trainBatch(b, null, 0f)
            }
            val dt = (System.currentTimeMillis() - t0) / N / 1000.0
            val heap = (rt.totalMemory() - rt.freeMemory()) / 1024 / 1024
            println("BENCH T=$T batch=$batch params=${m.params.sumOf { it.size }} step=${"%.2f".format(dt)}s heap=${heap.toInt()}MB")
        }
    }
}
