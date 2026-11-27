package com.minillm.trainer.engine

/**
 * LaTeX 数学表达式解析：把 LaTeX 转成普通可计算表达式。
 * 支持 \frac 分数、花括号分组、\times \cdot \div 等命令、上下标、\left \right 等。
 */
object Latex {

    private val FRAC = Regex("\\\\[dt]?frac\\b")

    fun toPlain(raw: String): String {
        var s = raw.trim()

        // 1. 反复处理 \frac \dfrac \tfrac（支持嵌套）
        while (true) {
            val m = FRAC.find(s) ?: break
            val i = skipSpace(m.range.last + 1, s)
            val (a, j1) = readGroup(s, i)
            val (b, j2) = readGroup(s, skipSpace(j1, s))
            s = s.substring(0, m.range.first) +
                "(" + toPlain(a) + ")/(" + toPlain(b) + ")" +
                s.substring(j2)
        }

        // 2. 其余花括号转圆括号
        s = convertBraces(s)

        // 3. 命令与符号替换
        s = s.replace("\\times", "*")
            .replace("\\cdot", "*")
            .replace("\\ast", "*")
            .replace("\\star", "*")
            .replace("\\div", "/")
            .replace("\\displaystyle", "")
            .replace("\\left", "")
            .replace("\\right", "")
            .replace("\\mathrm", "")
            .replace("\\operatorname", "")
            .replace("\\text", "")
            .replace("\\df", "")
            .replace("\\,", "")
            .replace("\\;", "")
            .replace("\\!", "")
            .replace("\\ ", "")
            .replace("_", "")
            .replace("\\", "") // 兜底：去掉未知反斜杠命令
        return s.replace(" ", "")
    }

    private fun convertBraces(s: String): String {
        if (!s.contains('{')) return s
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            if (s[i] == '{') {
                val (inner, end) = matchBrace(s, i)
                sb.append('(').append(convertBraces(inner)).append(')')
                i = end
            } else {
                sb.append(s[i]); i++
            }
        }
        return sb.toString()
    }

    /** 读取 \frac 的一个参数：花括号组或单个 token。 */
    private fun readGroup(s: String, start: Int): Pair<String, Int> {
        if (start >= s.length) throw IllegalArgumentException("缺少参数")
        return if (s[start] == '{') {
            val (inner, end) = matchBrace(s, start)
            inner to end
        } else if (s[start] == '\\') {
            var j = start + 1
            while (j < s.length && s[j].isLetter()) j++
            s.substring(start, j) to j
        } else {
            s.substring(start, start + 1) to start + 1
        }
    }

    /** 从 '{' 位置匹配到对应 '}'，返回内部字符串与结束后的索引（支持嵌套）。 */
    private fun matchBrace(s: String, open: Int): Pair<String, Int> {
        var depth = 0
        var i = open
        while (i < s.length) {
            when (s[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return s.substring(open + 1, i) to i + 1
                }
            }
            i++
        }
        throw IllegalArgumentException("花括号不匹配")
    }

    private fun skipSpace(i: Int, s: String): Int {
        var j = i
        while (j < s.length && s[j] == ' ') j++
        return j
    }
}
