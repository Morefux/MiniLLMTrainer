package com.minillm.trainer

import android.animation.AnimatorSet
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.LinearInterpolator

/**
 * 汉堡按钮。
 * 打开（约 1 秒）：三条横线整体旋转 90° 变竖线 → 三条竖线从最右那条开始压合成一条并变色
 * → 再向下复制展开成三条竖线、过渡到结束色。关闭时整套动画倒放。
 *
 * 关键点：线在未旋转坐标系里画成“水平长条”，初始即三条横线；
 * 线的位置偏移作用在未旋转坐标系的 y 方向，旋转后自然变成视觉上的左右移动。
 */
class HamburgerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val lineThick = 3.2f * density
    private val lineLen = 22f * density
    private val gap = 7f * density

    // 三条线展开的总跨度（中心到最外侧线的距离相关）
    private val span = lineLen / 2 + gap

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    // 动画状态
    private var rotation = 0f
    private var offsets = floatArrayOf(0f, 0f, 0f)
    private var colorMix = 0f

    private val startColor = Color.WHITE
    private val midColor = Color.parseColor("#9DB0FF")
    private val endColor = Color.parseColor("#C9D4FF")

    var isOpen = false
        private set
    private var animator: AnimatorSet? = null

    var onStateChanged: ((Boolean) -> Unit)? = null

    // 未旋转坐标系里三条横线的 y 基准：0 上、1 中、2 下
    private val base = floatArrayOf(-span, 0f, span)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val side = (2 * span + lineThick + 8 * density).toInt()
        setMeasuredDimension(side, side)
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    private fun blendColor(c1: Int, c2: Int, t: Float): Int {
        val r = lerp(Color.red(c1).toFloat(), Color.red(c2).toFloat(), t)
        val g = lerp(Color.green(c1).toFloat(), Color.green(c2).toFloat(), t)
        val b = lerp(Color.blue(c1).toFloat(), Color.blue(c2).toFloat(), t)
        return Color.rgb(r.toInt(), g.toInt(), b.toInt())
    }

    private fun currentColor(): Int =
        if (colorMix <= 0.5f) blendColor(startColor, midColor, colorMix * 2)
        else blendColor(midColor, endColor, (colorMix - 0.5f) * 2)

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f

        canvas.save()
        canvas.rotate(rotation, cx, cy)

        for (i in 0..2) {
            // 水平长条：中心 y 随基准和偏移变化
            val y = cy + base[i] + offsets[i]
            val rect = RectF(
                cx - lineLen / 2,
                y - lineThick / 2,
                cx + lineLen / 2,
                y + lineThick / 2
            )
            paint.color = currentColor()
            canvas.drawRoundRect(rect, lineThick / 2, lineThick / 2, paint)
        }
        canvas.restore()
    }

    /** 各条线错峰进度：order 0 最先动、2 最后。 */
    private fun localProgress(global: Float, order: Int): Float {
        val start = order * 0.22f
        val end = start + 0.55f
        return ((global - start) / (end - start)).coerceIn(0f, 1f)
    }

    fun toggle() {
        if (isOpen) close() else open()
    }

    fun open() {
        if (isOpen) return
        isOpen = true
        buildForward().start()
        onStateChanged?.invoke(true)
    }

    fun close() {
        if (!isOpen) return
        isOpen = false
        buildReverse().start()
        onStateChanged?.invoke(false)
    }

    // ---------- 正向：旋转 → 压合 → 复制 ----------

    private fun buildForward(): AnimatorSet {
        animator?.cancel()

        // 阶段 1：三条横线旋转 0 → 90，变竖线
        val rot = ValueAnimator.ofFloat(0f, 90f).apply {
            duration = 250
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { rotation = it.animatedValue as Float; invalidate() }
        }

        // 阶段 2：压合。旋转 90° 后视觉最右是 i=0，让它先动，三条收向中心
        val squeeze = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 300
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { t ->
                val p = t.animatedValue as Float
                offsets[0] = lerp(0f, span, localProgress(p, 0))
                offsets[1] = 0f
                offsets[2] = lerp(0f, -span, localProgress(p, 2))
                colorMix = p * 0.5f
                invalidate()
            }
        }

        // 阶段 3：复制展开，从中心重新分成三条
        val expand = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 450
            interpolator = LinearInterpolator()
            addUpdateListener { t ->
                val p = t.animatedValue as Float
                offsets[0] = lerp(span, 0f, localProgress(p, 0))
                offsets[1] = 0f
                offsets[2] = lerp(-span, 0f, localProgress(p, 2))
                colorMix = 0.5f + p * 0.5f
                invalidate()
            }
        }

        return AnimatorSet().apply {
            playSequentially(rot, squeeze, expand)
            animator = this
        }
    }

    // ---------- 反向倒放：复制收回 → 压合倒放 → 旋转回横线 ----------

    private fun buildReverse(): AnimatorSet {
        animator?.cancel()

        val expandBack = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 450
            interpolator = LinearInterpolator()
            addUpdateListener { t ->
                val p = t.animatedValue as Float
                offsets[0] = lerp(span, 0f, localProgress(p, 0))
                offsets[1] = 0f
                offsets[2] = lerp(-span, 0f, localProgress(p, 2))
                colorMix = 0.5f + p * 0.5f
                invalidate()
            }
        }

        val squeezeBack = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 300
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { t ->
                val p = t.animatedValue as Float
                offsets[0] = lerp(0f, span, localProgress(p, 0))
                offsets[1] = 0f
                offsets[2] = lerp(0f, -span, localProgress(p, 2))
                colorMix = p * 0.5f
                invalidate()
            }
        }

        val rotBack = ValueAnimator.ofFloat(90f, 0f).apply {
            duration = 250
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { rotation = it.animatedValue as Float; invalidate() }
        }

        return AnimatorSet().apply {
            playSequentially(expandBack, squeezeBack, rotBack)
            animator = this
        }
    }
}
