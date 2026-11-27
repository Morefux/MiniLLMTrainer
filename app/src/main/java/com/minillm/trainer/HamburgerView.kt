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
 * 汉堡按钮：三条横线。
 * 打开动画（约 1 秒）：整体旋转 90° 变竖线 → 三条竖线从右往左压合成一条并变色
 * → 再复制展开成三条竖线、过渡到最终颜色。关闭时整套动画倒放。
 */
class HamburgerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val lineThick = 3.2f * density
    private val lineLen = 22f * density
    private val gap = 7f * density

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    // 动画状态量
    private var rotation = 0f              // 0 → 90
    private var offsets = floatArrayOf(0f, 0f, 0f)  // 每条线的额外水平偏移
    private var colorMix = 0f              // 0 → 1，颜色与压合进度

    private val startColor = Color.WHITE
    private val midColor = Color.parseColor("#9DB0FF")
    private val endColor = Color.parseColor("#C9D4FF")

    var isOpen = false
        private set
    private var animator: AnimatorSet? = null

    var onStateChanged: ((Boolean) -> Unit)? = null

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = (lineLen + paddingStart + paddingEnd + 16 * density).toInt()
        val h = (lineLen + paddingTop + paddingBottom + 8 * density).toInt()
        setMeasuredDimension(w, h)
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    private fun blendColor(c1: Int, c2: Int, t: Float): Int {
        val r = lerp(Color.red(c1).toFloat(), Color.red(c2).toFloat(), t)
        val g = lerp(Color.green(c1).toFloat(), Color.green(c2).toFloat(), t)
        val b = lerp(Color.blue(c1).toFloat(), Color.blue(c2).toFloat(), t)
        return Color.rgb(r.toInt(), g.toInt(), b.toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val totalSpan = lineLen + 2 * gap
        val base = floatArrayOf(-totalSpan / 2, 0f, totalSpan / 2)

        canvas.save()
        canvas.rotate(rotation, cx, cy)

        for (i in 0..2) {
            // 压合：阶段中段把三条线拉到中心，末段再展开
            val x = cx + base[i] + offsets[i]
            val rect = RectF(
                x - lineThick / 2,
                cy - lineLen / 2,
                x + lineThick / 2,
                cy + lineLen / 2
            )
            paint.color = currentColor()
            canvas.drawRoundRect(rect, lineThick / 2, lineThick / 2, paint)
        }
        canvas.restore()
    }

    private fun currentColor(): Int {
        // 压合阶段（colorMix 0..0.5）向中间色，复制阶段（0.5..1）向结束色
        return if (colorMix <= 0.5f) {
            blendColor(startColor, midColor, colorMix * 2)
        } else {
            blendColor(midColor, endColor, (colorMix - 0.5f) * 2)
        }
    }

    fun toggle() {
        if (isOpen) close() else open()
    }

    fun open() {
        if (isOpen) return
        isOpen = true
        buildAnimator(forward = true).start()
        onStateChanged?.invoke(true)
    }

    fun close() {
        if (!isOpen) return
        isOpen = false
        buildAnimator(forward = false).start()
        onStateChanged?.invoke(false)
    }

    private fun buildAnimator(forward: Boolean): AnimatorSet {
        animator?.cancel()

        // 阶段 1：旋转 0 → 90
        val rotAnim = ValueAnimator.ofFloat(0f, 90f).apply {
            duration = 250
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { rotation = it.animatedValue as Float; invalidate() }
        }

        // 阶段 2：三条竖线从右往左压到中心
        val totalSpan = lineLen + 2 * gap
        val squeeze = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 300
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { t ->
                val p = t.animatedValue as Float
                // 右侧线先动，依次延迟，用各自的局部进度
                offsets[2] = lerp(0f, -totalSpan / 2, localProgress(p, 0))
                offsets[1] = lerp(0f, 0f, localProgress(p, 1))
                offsets[0] = lerp(0f, totalSpan / 2, localProgress(p, 2))
                colorMix = p * 0.5f
                invalidate()
            }
        }

        // 阶段 3：复制展开成三条竖线
        val expand = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 450
            interpolator = LinearInterpolator()
            addUpdateListener { t ->
                val p = t.animatedValue as Float
                offsets[2] = lerp(-totalSpan / 2, 0f, localProgress(p, 0))
                offsets[1] = 0f
                offsets[0] = lerp(totalSpan / 2, 0f, localProgress(p, 2))
                colorMix = 0.5f + p * 0.5f
                invalidate()
            }
        }

        val set = AnimatorSet()
        set.playSequentially(rotAnim, squeeze, expand)
        if (!forward) set.startDelay = 0
        animator = set

        if (!forward) {
            // 倒放：用反向插值重建一套
            return buildReverseAnimator(totalSpan)
        }
        return set
    }

    /** 各条线的错峰进度：order 0 最先、2 最后。 */
    private fun localProgress(global: Float, order: Int): Float {
        val start = order * 0.22f
        val end = start + 0.55f
        return ((global - start) / (end - start)).coerceIn(0f, 1f)
    }

    private fun buildReverseAnimator(totalSpan: Float): AnimatorSet {
        // 展开收回（复制阶段倒放）
        val expandBack = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 450
            interpolator = LinearInterpolator()
            addUpdateListener { t ->
                val p = t.animatedValue as Float
                offsets[2] = lerp(-totalSpan / 2, 0f, localProgress(p, 0))
                offsets[1] = 0f
                offsets[0] = lerp(totalSpan / 2, 0f, localProgress(p, 2))
                colorMix = 0.5f + p * 0.5f
                invalidate()
            }
        }
        // 压合倒放
        val squeezeBack = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 300
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { t ->
                val p = t.animatedValue as Float
                offsets[2] = lerp(0f, -totalSpan / 2, localProgress(p, 0))
                offsets[1] = 0f
                offsets[0] = lerp(0f, totalSpan / 2, localProgress(p, 2))
                colorMix = p * 0.5f
                invalidate()
            }
        }
        // 旋转倒放
        val rotBack = ValueAnimator.ofFloat(90f, 0f).apply {
            duration = 250
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { rotation = it.animatedValue as Float; invalidate() }
        }
        val set = AnimatorSet()
        set.playSequentially(expandBack, squeezeBack, rotBack)
        animator = set
        return set
    }
}
