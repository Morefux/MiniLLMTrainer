package com.minillm.trainer.engine

import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * 方程求解器：一元一次、二元一次（精确分数解），以及分式方程（数值求根 + 增根检查）。
 * 输入可以是普通表达式或 LaTeX（先经 Latex.toPlain 转换）。
 */
object EquationSolver {

    data class Result(val plain: String, val latex: String, val isError: Boolean = false) {
        companion object { fun error(msg: String) = Result(msg, msg, true) }
    }

    private class NotLinearException : Exception()
    private class FractionalException : Exception()

    /** 若输入是方程，返回求解结果；不是方程返回 null。 */
    fun solve(raw: String): Result? {
        if (!raw.contains('=') && !raw.contains('＝')) return null
        val plain = Latex.toPlain(raw.replace('＝', '='))
        val parts = splitEquations(plain)
        return try {
            when {
                parts.size >= 2 -> solveSystem(parts)
                else -> solveSingle(parts[0])
            }
        } catch (f: FractionalException) {
            solveFractional(plain)
        } catch (n: NotLinearException) {
            Result.error("目前只支持一次方程，以及可化为一次的分式方程")
        } catch (e: Exception) {
            null
        }
    }

    // ---------- 线性表达式（精确） ----------

    /** a*x + b 形式的线性表达式，terms 为各变量系数，c 为常数项。 */
    private class Lin(val terms: Map<String, Frac>, val c: Frac) {
        fun add(o: Lin) = Lin(merge(terms, o.terms) { a, b -> a + b }, c + o.c)
        fun sub(o: Lin) = Lin(merge(terms, o.terms) { a, b -> a - b }, c - o.c)

        fun mul(o: Lin): Lin {
            if (terms.isEmpty()) return Lin(o.terms.mapValues { c * it.value }, c * o.c)
            if (o.terms.isEmpty()) return Lin(terms.mapValues { it.value * o.c }, c * o.c)
            throw NotLinearException() // 变量相乘产生高次项
        }

        fun div(o: Lin): Lin {
            if (o.terms.isNotEmpty()) throw FractionalException() // 除以含变量的表达式 → 分式方程
            return Lin(terms.mapValues { it.value / o.c }, c / o.c)
        }
    }

    private fun merge(a: Map<String, Frac>, b: Map<String, Frac>, op: (Frac, Frac) -> Frac): Map<String, Frac> {
        val keys = a.keys + b.keys
        val out = LinkedHashMap<String, Frac>()
        for (k in keys) out[k] = op(a[k] ?: Frac.ZERO, b[k] ?: Frac.ZERO)
        return out
    }

    // ---------- 一元一次 ----------

    private fun solveSingle(eq: String): Result {
        val i = eq.indexOf('=')
        val left = parseLinear(eq.substring(0, i))
        val right = parseLinear(eq.substring(i + 1))
        val moved = left.sub(right) // 移项后 = 0

        if (moved.terms.size > 1) {
            return Result.error("这是多元方程，请给出两个方程联立（用分号或换行分隔）")
        }
        val v = moved.terms.keys.firstOrNull()
        val a = moved.terms[v] ?: Frac.ZERO
        if (a.isZero) {
            return if (moved.c.isZero) Result("方程恒成立，有无穷多解", "方程恒成立，有无穷多解")
            else Result("方程无解", "方程无解")
        }
        val sol = (moved.c / a).neg() // a·v + c = 0 → v = -c/a
        val name = v ?: "x"
        return Result(
            "$name = ${sol.toPlain()}",
            "$name = ${sol.toLatex()}"
        )
    }

    // ---------- 二元一次（克莱姆法则） ----------

    private fun solveSystem(parts: List<String>): Result {
        val rows = parts.take(2).map { eq ->
            val i = eq.indexOf('=')
            parseLinear(eq.substring(0, i)).sub(parseLinear(eq.substring(i + 1)))
        }
        val names = (rows[0].terms.keys + rows[1].terms.keys).toList()
        if (names.size != 2) {
            return Result.error("二元一次方程组需要恰好两个未知数")
        }
        val (x, y) = names.sorted().let { Pair(it[0], it[1]) }
        val a1 = rows[0].terms[x] ?: Frac.ZERO
        val b1 = rows[0].terms[y] ?: Frac.ZERO
        val c1 = rows[0].c
        val a2 = rows[1].terms[x] ?: Frac.ZERO
        val b2 = rows[1].terms[y] ?: Frac.ZERO
        val c2 = rows[1].c

        // a x + b y = -c
        val d = a1 * b2 - a2 * b1
        if (d.isZero) {
            return Result("方程组无解或有无穷多解", "方程组无解或有无穷多解")
        }
        val rhs1 = c1.neg()
        val rhs2 = c2.neg()
        val dx = rhs1 * b2 - rhs2 * b1
        val dy = a1 * rhs2 - a2 * rhs1
        val sx = dx / d
        val sy = dy / d
        return Result(
            "x = ${sx.toPlain()}，y = ${sy.toPlain()}",
            "\\begin{cases} x = ${sx.toLatex()} \\\\ y = ${sy.toLatex()} \\end{cases}"
        )
    }

    // ---------- 分式方程（数值） ----------

    private fun solveFractional(plain: String): Result {
        val equations = splitEquations(plain)
        val eq = equations[0]
        val i = eq.indexOf('=')
        val left = eq.substring(0, i)
        val right = eq.substring(i + 1)

        fun f(x: Double): Double = NumericEval.eval(left, x) - NumericEval.eval(right, x)

        val roots = ArrayList<Double>()
        var prevX = -100.0
        var prev = f(prevX)
        var x = -99.5
        while (x <= 100.0) {
            val cur = f(x)
            // 根正好落在扫描点上：函数值接近 0 直接记录
            if (valid(cur) && abs(cur) < 1e-9) {
                if (roots.none { abs(it - x) < 1e-6 }) roots.add(x)
            } else if (valid(prev) && valid(cur) && prev * cur < 0.0) {
                var lo = prevX; var hi = x
                var flo = prev; var fhi = cur
                repeat(60) {
                    val mid = (lo + hi) / 2
                    val fm = f(mid)
                    if (!valid(fm)) return@repeat
                    if (flo * fm <= 0) { hi = mid; fhi = fm } else { lo = mid; flo = fm }
                }
                val root = (lo + hi) / 2
                if (valid(f(root)) && roots.none { abs(it - root) < 1e-6 }) roots.add(root)
            }
            prevX = x; prev = cur; x += 0.5
        }
        if (roots.isEmpty()) return Result("没有找到实数解（或解使分母为 0）", "没有找到实数解")
        val r = roots[0]
        val nice = niceFraction(r)
        return Result("x ≈ ${nice.first}（数值解，已排除使分母为 0 的增根）", "x \\approx ${nice.second}")
    }

    private fun valid(v: Double) = !v.isNaN() && !v.isInfinite()

    /** 用分母 ≤ 30 的最近分数近似数值解，找不到就返回小数。 */
    private fun niceFraction(x: Double): Pair<String, String> {
        var bestD = 1L
        var bestErr = Double.MAX_VALUE
        for (d in 1..30L) {
            val n = (x * d).roundToLong()
            val err = abs(n / d - x)
            if (err < bestErr) { bestErr = err; bestD = d }
        }
        val n = (x * bestD).roundToLong()
        val f = Frac(n, bestD).reduce()
        return if (abs(f.toDouble() - x) < 1e-6) f.toPlain() to f.toLatex()
        else {
            val dec = (x * 1e8).roundToLong() / 1e8
            dec.toString() to dec.toString()
        }
    }

    // ---------- 解析入口 ----------

    private fun parseLinear(s: String): Lin = LinearParser(s).parse()

    private fun splitEquations(s: String): List<String> =
        s.split(';', '；', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    /** 递归下降解析为线性表达式（Frac 精确运算）。 */
    private class LinearParser(private val s: String) {
        private var pos = 0
        private val ch: Char get() = if (pos < s.length) s[pos] else END

        fun parse(): Lin {
            val x = expression()
            if (pos != s.length) throw IllegalArgumentException("未解析完")
            return x
        }

        private fun expression(): Lin {
            var x = term()
            while (ch == '+' || ch == '-') {
                val op = ch; pos++
                val y = term()
                x = if (op == '+') x.add(y) else x.sub(y)
            }
            return x
        }

        private fun term(): Lin {
            var x = unary()
            while (true) {
                x = when {
                    ch == '*' -> { pos++; x.mul(unary()) }
                    ch == '/' -> { pos++; x.div(unary()) }
                    ch == '%' -> throw NotLinearException()
                    // 隐式乘法：2x、3(x-1)、(x+1)x 等，系数或括号紧贴即相乘
                    ch == '(' || ch in 'a'..'z' || ch in 'A'..'Z' -> x.mul(unary())
                    else -> break
                }
            }
            return x
        }

        private fun unary(): Lin {
            if (ch == '-') { pos++; return unary().let { Lin(it.terms.mapValues { e -> e.value.neg() }, it.c.neg()) } }
            if (ch == '+') { pos++; return unary() }
            return power()
        }

        private fun power(): Lin {
            val base = atom()
            if (ch == '^') {
                pos++
                val exp = unary()
                if (base.terms.isNotEmpty() || exp.terms.isNotEmpty()) throw NotLinearException()
                require(exp.c.d == 1L && exp.c.n >= 0) { "指数需为非负整数" }
                var r = Frac.ONE
                repeat(exp.c.n.toInt()) { r = r * base.c }
                return Lin(emptyMap(), r)
            }
            return base
        }

        private fun atom(): Lin {
            if (ch == '(') {
                pos++
                val x = expression()
                if (ch != ')') throw IllegalArgumentException("缺少右括号")
                pos++
                return x
            }
            if (ch in '0'..'9' || ch == '.') {
                val start = pos
                while (ch in '0'..'9' || ch == '.') pos++
                return Lin(emptyMap(), parseNumber(s.substring(start, pos)))
            }
            if (ch in 'a'..'z' || ch in 'A'..'Z') {
                val v = ch.toString(); pos++
                return Lin(mapOf(v to Frac.ONE), Frac.ZERO)
            }
            throw IllegalArgumentException("应为数字、变量或括号")
        }
    }

    /** 整数或小数字符串转 Frac。 */
    private fun parseNumber(token: String): Frac {
        if (!token.contains('.')) return Frac.of(token.toLong())
        val dot = token.indexOf('.')
        val intPart = token.substring(0, dot).ifEmpty { "0" }
        val fracPart = token.substring(dot + 1)
        var den = 1L
        repeat(fracPart.length) { den *= 10 }
        val num = (intPart + fracPart).toLong()
        return Frac(num, den).reduce()
    }

    private const val END = '￿'
}
