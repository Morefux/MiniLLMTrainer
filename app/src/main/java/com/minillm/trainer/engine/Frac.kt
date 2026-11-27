package com.minillm.trainer.engine

import kotlin.math.abs

/**
 * 有理数（精确分数），用整数分子/分母做精确运算，自动约分，
 * 让方程解能输出干净的分数（如 1/2）而不是浮点近似。
 */
data class Frac(val n: Long, val d: Long) {

    init { require(d != 0L) { "分母不能为 0" } }

    operator fun plus(o: Frac) = Frac(n * o.d + o.n * d, d * o.d).reduce()
    operator fun minus(o: Frac) = Frac(n * o.d - o.n * d, d * o.d).reduce()
    operator fun times(o: Frac) = Frac(n * o.n, d * o.d).reduce()
    operator fun div(o: Frac): Frac {
        require(o.n != 0L) { "不能除以 0" }
        return Frac(n * o.d, d * o.n).reduce()
    }

    fun neg() = Frac(-n, d)
    fun toDouble() = n.toDouble() / d
    val isZero get() = n == 0L

    /** 普通可读文本：整数直接显示，否则 a/b。 */
    fun toPlain() = if (d == 1L) n.toString() else "$n/$d"

    /** LaTeX：整数直接显示，否则 \frac。 */
    fun toLatex() = if (d == 1L) n.toString() else "\\frac{$n}{$d}"

    fun reduce(): Frac {
        if (n == 0L) return ZERO
        val g = gcd(abs(n), abs(d))
        var nn = n / g
        var dd = d / g
        if (dd < 0) { nn = -nn; dd = -dd }
        return Frac(nn, dd)
    }

    companion object {
        val ZERO = Frac(0, 1)
        val ONE = Frac(1, 1)

        fun of(value: Long) = Frac(value, 1)

        private fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)
    }
}
