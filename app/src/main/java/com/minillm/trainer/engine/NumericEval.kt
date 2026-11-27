package com.minillm.trainer.engine

import kotlin.math.pow

/**
 * 数值表达式求值（Double），支持单个变量代入，用于分式方程数值求根。
 * 支持四则、括号、小数、一元正负、幂、取模。
 */
object NumericEval {

    fun eval(expr: String, variableValue: Double): Double =
        Parser(expr, variableValue).parse()

    private class Parser(private val s: String, private val x: Double) {
        private var pos = 0
        private val ch: Char get() = if (pos < s.length) s[pos] else END

        fun parse(): Double {
            val v = expression()
            if (pos != s.length) throw IllegalArgumentException("未解析完")
            return v
        }

        private fun expression(): Double {
            var v = term()
            while (ch == '+' || ch == '-') {
                val op = ch; pos++
                val y = term()
                v = if (op == '+') v + y else v - y
            }
            return v
        }

        private fun term(): Double {
            var v = unary()
            while (true) {
                v = when {
                    ch == '*' -> { pos++; v * unary() }
                    ch == '/' -> { pos++; v / unary() }
                    ch == '%' -> { pos++; v % unary() }
                    // 隐式乘法：2x、3(x-1) 等
                    ch == '(' || ch in 'a'..'z' || ch in 'A'..'Z' -> v * unary()
                    else -> break
                }
            }
            return v
        }

        private fun unary(): Double {
            if (ch == '-') { pos++; return -unary() }
            if (ch == '+') { pos++; return unary() }
            return power()
        }

        private fun power(): Double {
            val base = atom()
            if (ch == '^') { pos++; val e = unary(); return base.pow(e) }
            return base
        }

        private fun atom(): Double {
            if (ch == '(') {
                pos++
                val v = expression()
                if (ch != ')') throw IllegalArgumentException("缺少右括号")
                pos++
                return v
            }
            if (ch in '0'..'9' || ch == '.') {
                val start = pos
                while (ch in '0'..'9' || ch == '.') pos++
                return s.substring(start, pos).toDouble()
            }
            if (ch in 'a'..'z' || ch in 'A'..'Z') {
                pos++
                return x
            }
            throw IllegalArgumentException("应为数字、变量或括号")
        }
    }

    private const val END = '￿'
}
