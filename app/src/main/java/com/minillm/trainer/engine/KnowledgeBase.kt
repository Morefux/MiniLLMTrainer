package com.minillm.trainer.engine

import java.io.File

/**
 * 确定性本地知识库：把语料切成句子，按字符与相邻字（bigram）重叠度检索，
 * 直接返回通顺原文，不依赖模型概率，空白/未训练模型也能用。
 * 句子持久化在模型旁的 .kb sidecar 文件。
 */
object KnowledgeBase {

    private const val MIN_LEN = 6

    fun kbFile(modelFile: File): File =
        File(modelFile.parentFile, modelFile.nameWithoutExtension + ".kb")

    /** 从原始语料切句并保存到 .kb。 */
    fun saveFromText(modelFile: File, rawText: String) {
        val sents = splitSentences(rawText)
        kbFile(modelFile).writeText(sents.joinToString("\n"))
    }

    fun loadSentences(modelFile: File): List<String> {
        val f = kbFile(modelFile)
        if (!f.exists()) return emptyList()
        return f.readText().split("\n").map { it.trim() }.filter { it.isNotEmpty() }
    }

    /** 把语料切分成去重后的句子列表。 */
    fun splitSentences(text: String): List<String> {
        val out = LinkedHashSet<String>()
        val parts = text.replace("\r", "\n").split(Regex("(?<=[。！？])|\n"))
        for (p in parts) {
            val s = Regex("【[^】]*】").replace(p, "")
                .replace("— · —", "").trim()
            if (s.length >= MIN_LEN) out.add(s)
        }
        return out.toList()
    }

    private fun contentChars(s: String): String {
        val sb = StringBuilder()
        for (ch in s) if (Character.isLetterOrDigit(ch)) sb.append(ch)
        return sb.toString()
    }

    private fun bigrams(s: String): Set<String> {
        val set = HashSet<String>()
        for (i in 0 until s.length - 1) set.add(s.substring(i, i + 2))
        return set
    }

    /** 0~1，越高越相关。 */
    fun score(question: String, sentence: String): Double {
        val q = contentChars(Keywords.extract(question))
        if (q.isEmpty()) return 0.0
        val sChars = contentChars(sentence).toHashSet()
        var uni = 0
        for (ch in q.toHashSet()) if (ch in sChars) uni++
        val uniScore = uni.toDouble() / q.toHashSet().size

        val qb = bigrams(q)
        val sb = bigrams(contentChars(sentence))
        var bi = 0
        for (b in qb) if (b in sb) bi++
        val biScore = if (qb.isEmpty()) 0.0 else bi.toDouble() / qb.size

        return 0.45 * uniScore + 0.55 * biScore
    }

    /** 返回最相关的若干句；低于阈值视为无相关内容（返回空列表，交由模型处理）。 */
    fun search(
        sentences: List<String>, question: String,
        topK: Int = 3, minScore: Double = 0.2
    ): List<String> {
        return sentences.map { it to score(question, it) }
            .filter { it.second >= minScore }
            .sortedByDescending { it.second }
            .take(topK)
            .map { it.first }
    }
}
