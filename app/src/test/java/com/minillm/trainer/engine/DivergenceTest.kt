package com.minillm.trainer.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class DivergenceTest {

    private fun tinyModel(divergence: Int): Pair<Transformer, CharTokenizer> {
        val tok = CharTokenizer.fromCorpus("abcabcabcabc", maxVocab = 8)
        val cfg = ModelConfig(
            tok.vocabSize, blockSize = 4, nLayer = 1, nEmbd = 4, nHead = 2,
            divergence = divergence
        )
        return Transformer(cfg, seed = 42) to tok
    }

    @Test
    fun temperatureFollowsDivergence() {
        val cfg = ModelConfig(4, 4, 1, 4, 2)
        assertEquals(0.3f, cfg.samplingTemperature(0.3f), 0f)
        cfg.divergence = 0
        assertEquals(0f, cfg.samplingTemperature(0.85f), 0f)
        cfg.divergence = 25
        val low = cfg.samplingTemperature(0.3f)
        cfg.divergence = 75
        val high = cfg.samplingTemperature(0.3f)
        cfg.divergence = 100
        val highest = cfg.samplingTemperature(0.3f)
        assertTrue(low < 0.3f)
        assertTrue(high > 0.3f)
        assertTrue(highest > high)
        assertEquals(0.54f, highest, 1e-6f)
    }

    @Test
    fun divergenceSurvivesModelRoundTrip() {
        val (model, tok) = tinyModel(87)
        val bytes = ByteArrayOutputStream().also { ModelFile.save(model, tok, it) }.toByteArray()
        assertEquals("MINILLM1", String(bytes.copyOfRange(0, 8), Charsets.US_ASCII))
        assertEquals("MDIV", String(bytes.copyOfRange(bytes.size - 8, bytes.size - 4), Charsets.US_ASCII))
        val loaded = ModelFile.load(ByteArrayInputStream(bytes))
        assertEquals(87, loaded.model.cfg.divergence)
        assertEquals(tok.chars, loaded.tokenizer.chars)
        for (i in model.params.indices) {
            assertTrue(model.params[i].w.contentEquals(loaded.model.params[i].w))
        }
    }

    @Test
    fun legacyModelUsesDefaultDivergence() {
        val (model, tok) = tinyModel(92)
        val bytes = ByteArrayOutputStream().also { ModelFile.save(model, tok, it) }.toByteArray()
        // 去掉新版 8 字节尾部，即得到与旧版完全相同的 .mllm 文件
        val legacy = bytes.copyOf(bytes.size - 8)
        val loaded = ModelFile.load(ByteArrayInputStream(legacy))
        assertEquals(ModelConfig.DEFAULT_DIVERGENCE, loaded.model.cfg.divergence)
        for (i in model.params.indices) {
            assertTrue(model.params[i].w.contentEquals(loaded.model.params[i].w))
        }
    }
}
