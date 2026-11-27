package com.minillm.trainer.engine

/**
 * 从自然语言问题里提取搜索关键词：去掉疑问词、语气词、停用词和标点，
 * 保留实义片段，用空格连接，避免把整句（含“请问/怎么/吗”）逐字丢给搜索引擎。
 */
object Keywords {

    private val stopWords = setOf(
        "请问", "怎么样", "什么样", "怎样", "为什么", "怎么", "如何", "什么", "哪里",
        "哪儿", "哪个", "哪些", "是不是", "能不能", "可不可以", "可以", "告诉", "知道",
        "一下", "时候", "多少", "这个", "那个", "没有", "我们", "你们", "他们",
        "吗", "呢", "啊", "呀", "吧", "的", "了", "是", "在", "和", "与",
        "我", "你", "他", "她", "它", "有", "没", "几", "请", "帮", "想", "要"
    )

    fun extract(question: String): String {
        var s = question.replace(
            Regex("[，。？?！!、,.:：；;\"'“”‘’（）()【】\\[\\]\\\\]"), " "
        )
        // 按长度降序替换，避免短词先匹配把长词截断
        for (w in stopWords.sortedByDescending { it.length }) {
            s = s.replace(w, " ")
        }
        val parts = s.split(Regex("\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
        return parts.joinToString(" ").ifEmpty { question.trim() }
    }
}
