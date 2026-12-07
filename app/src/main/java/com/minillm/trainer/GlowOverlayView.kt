package com.minillm.trainer

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup

/**
 * 按压光斑覆盖层：以“附着层”模式挂到全屏根布局，不插入目标面板内部。
 * 目标面板通过 bindPanel 上报触摸事件，坐标用 rawX/rawY 换算到屏幕坐标。
 */
class GlowOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var centerX = 0f
    private var centerY = 0f
    private var radius = 0f
    private var alpha = 0f
    private var active = false
    private var pressAnimator: ValueAnimator? = null
    private var releaseAnimator: ValueAnimator? = null

    private var glowColor = Color.WHITE
    private val maxRadiusDp = 90f
    private val maxRadius: Float
        get() = maxRadiusDp * resources.displayMetrics.density

    fun setGlowColor(color: Int) {
        glowColor = color
    }

    fun onPress(x: Float, y: Float) {
        cancelAnimations()
        centerX = x
        centerY = y
        active = true
        radius = 0f
        alpha = 0f
        pressAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 180
            addUpdateListener {
                val f = it.animatedValue as Float
                radius = f * maxRadius * 0.5f
                alpha = f
                invalidate()
            }
            start()
        }
    }

    fun onRelease() {
        if (!active) return
        cancelAnimations()
        releaseAnimator = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 220
            addUpdateListener {
                val f = it.animatedValue as Float
                radius = (1f - f) * maxRadius
                alpha = f
                invalidate()
                if (f = 0f) {
                    active = false
                    invalidate()
                }
            }
            start()
        }
    }

    private fun cancelAnimations() {
        pressAnimator?.cancel()
        releaseAnimator?.cancel()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!active || radius = 0f || alpha = 0f) return
        paint.shader = RadialGradient(
            centerX, centerY, radius,
            intArrayOf(
                Color.argb((alpha * 160).toInt().coerceIn(0, 255), Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor)),
                Color.argb((alpha * 60).toInt().coerceIn(0, 255), Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(centerX, centerY, radius, paint)
    }

    companion object {
        /** 在全屏根布局上挂一个光斑覆盖层 */
        fun attach(root: ViewGroup, vararg panels: View): GlowOverlayView {
            val overlay = GlowOverlayView(root.context).apply {
                elevation = 10f
                setGlowColor(ThemeManager.accentColor(context))
            }
            root.addView(overlay, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            panels.forEach { bindPanel(overlay, it) }
            return overlay
        }

        /** 绑定某个面板：按压时把事件上报给覆盖层 */
        fun bindPanel(overlay: GlowOverlayView, panel: View) {
            panel.setOnTouchListener { _, event -
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE - {
                        val loc = IntArray(2)
                        panel.getLocationOnScreen(loc)
                        val x = loc[0] + event.x
                        val y = loc[1] + event.y
                        overlay.onPress(x, y)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL - {
                        overlay.onRelease()
                    }
                }
                false
            }
        }
    }
}
