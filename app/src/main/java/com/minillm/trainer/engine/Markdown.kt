package com.minillm.trainer.engine

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan

/**
 * 极简 Markdown 渲染：目前支持 **加粗**。
 * 流式输出时未闭合的 ** 原样保留，闭合后星号消失、文字变粗。
 */
object Markdown {

    private val BOLD_REGEX = Regex("\\*\\*([^*\\n]+)\\*\\*")

    fun render(text: String): CharSequence {
        if (!text.contains("**")) return text
        val sb = SpannableStringBuilder()
        var last = 0
        for (m in BOLD_REGEX.findAll(text)) {
            sb.append(text, last, m.range.first)
            val start = sb.length
            sb.append(m.groupValues[1])
            sb.setSpan(
                StyleSpan(Typeface.BOLD),
                start, sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            last = m.range.last + 1
        }
        sb.append(text, last, text.length)
        return sb
    }
}
