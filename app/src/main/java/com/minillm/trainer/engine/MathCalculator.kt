package com.minillm.trainer.engine

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * 确定性数学表达式求值器：不依赖神经网络，未训练的空白模型也能直接计算。
 * 支持四则（含中文 ×÷、全角符号）、括号嵌套、小数、一元正负号、幂 ^、取模 %。
 */
object MathCalculator {

    /** 若输入是纯算术计算，返回答案文本；不是则返回 null（交给正常对话流程）。 */
    fun tryCalculate(raw: String): String? {
        val s = normalize(raw)
        if (!looksArithmetic(s)) return null
        return try {
            val p = Parser(s)
            val value = p.parseExpression()
            p.requireEnd()
            formatNumber(value)
        } catch (e: ArithmeticException) {
            "计算错误：${e.message}"
        } catch (e: Exception) {
            null
        }
    }

    private fun normalize(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val c = when (ch) {
                in '０'..'９' -> '0' + (ch - '０')
                '．' -> '.'
                '＋' -> '+'
                '－' -> '-'
                '×', 'x', 'X' -> '*'
                '÷' -> '/'
                '（' -> '('
                '）' -> ')'
                '　' -> ' '
                else -> ch
            }
            sb.append(c)
        }
        var s = sb.toString().replace(" ", "")
        for (pre in listOf("计算：", "计算:", "计算", "算一下", "算")) s = s.removePrefix(pre)
        for (suf in listOf("等于多少", "等于几", "=多少", "=？", "=?", "＝？", "＝?")) s = s.removeSuffix(suf)
        return s.trim('=', '＝', '?', '？')
    }

    private fun looksArithmetic(s: String): Boolean {
        if (s.isEmpty()) return false
        var hasDigit = false
        var hasOp = false
        for (c in s) when {
            c in '0'..'9' -> hasDigit = true
            c in "+-*/%^." -> hasOp = true
            c == '(' || c == ')' -> { }
            else -> return false
        }
        return hasDigit && hasOp
    }

    private fun formatNumber(v: Double): String {
        if (v.isNaN()) return "计算错误"
        if (v.isInfinite()) return "计算错误：除数不能为 0"
        if (abs(v) < 1e15 && abs(v - v.toLong()) < 1e-9) return v.toLong().toString()
        // 四舍五入到 10 位小数，消除浮点尾差（如 0.1+0.2），再去掉末尾多余的 0
        val rounded = (v * 1e10).roundToLong() / 1e10
        return rounded.toString().trimEnd('0').trimEnd('.')
    }

    // 递归下降解析器，优先级从低到高：加减、乘除取模、一元正负、幂、原子（数字或括号）
    private class Parser(private val s: String) {
        private var pos = 0
        private val ch: Char get() = if (pos < s.length) s[pos] else END

        fun requireEnd() {
            if (pos != s.length) throw IllegalArgumentException("未解析完")
        }

        fun parseExpression(): Double {
            var x = parseTerm()
            while (ch == '+' || ch == '-') {
                val op = ch; pos++
                val y = parseTerm()
                x = if (op == '+') x + y else x - y
            }
            return x
        }

        private fun parseTerm(): Double {
            var x = parseUnary()
            while (ch == '*' || ch == '/' || ch == '%') {
                val op = ch; pos++
                val y = parseUnary()
                x = when (op) {
                    '*' -> x * y
                    '/' -> {
                        if (y == 0.0) throw ArithmeticException("除数不能为 0")
                        x / y
                    }
                    else -> {
                        if (y == 0.0) throw ArithmeticException("模数不能为 0")
                        x % y
                    }
                }
            }
            return x
        }

        private fun parseUnary(): Double {
            if (ch == '-') { pos++; return -parseUnary() }
            if (ch == '+') { pos++; return parseUnary() }
            return parsePower()
        }

        private fun parsePower(): Double {
            val base = parseAtom()
            if (ch == '^') { pos++; val exp = parseUnary(); return base.pow(exp) }
            return base
        }

        private fun parseAtom(): Double {
            if (ch == '(') {
                pos++
                val x = parseExpression()
                if (ch != ')') throw IllegalArgumentException("缺少右括号")
                pos++
                return x
            }
            if (ch in '0'..'9' || ch == '.') {
                val start = pos
                var dot = false
                while (ch in '0'..'9' || ch == '.') {
                    if (ch == '.') {
                        if (dot) throw IllegalArgumentException("数字格式错误")
                        dot = true
                    }
                    pos++
                }
                return s.substring(start, pos).toDouble()
            }
            throw IllegalArgumentException("应为数字或括号")
        }

        companion object { private const val END = '￿' }
    }
}
