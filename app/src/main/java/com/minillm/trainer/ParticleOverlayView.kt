package com.minillm.trainer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * 粒子飘散覆盖层：把一组内容碎成粒子，朝同一方向飘出并淡出。
 * 灵动光效主题下删除消息 / 清除数据 / 删除模型时使用。
 */
class ParticleOverlayView(context: Context) : View(context) {

    private class P(
        var x: Float, var y: Float,
        var vx: Float, var vy: Float,
        var size: Float, var alpha: Int,
        var color: Int
    )

    private val particles = ArrayList<P>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var running = false
    private val rnd = Random(System.currentTimeMillis())

    init {
        isClickable = false
        isFocusable = false
    }

    /**
     * 在指定屏幕坐标处生成一批粒子，朝统一方向飘走。
     * cx/cy 为屏幕坐标，内部换算为覆盖层本地坐标。
     * directionDeg 为飘走方向角（度），speed 为初速度基准。
     */
    fun burst(cx: Float, cy: Float, count: Int, directionDeg: Float, color: Int, speed: Float = 420f) {
        // 屏幕坐标 → 覆盖层本地坐标（修正状态栏/工具栏偏移）
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val ox = cx - loc[0]
        val oy = cy - loc[1]
        val dirRad = Math.toRadians(directionDeg.toDouble())
        val dirX = cos(dirRad).toFloat()
        val dirY = sin(dirRad).toFloat()
        for (i in 0 until count) {
            val angle = rnd.nextFloat() * 2f * Math.PI.toFloat()
            val r = rnd.nextFloat() * 20f
            val px = ox + cos(angle) * r
            val py = oy + sin(angle) * r
            // 统一方向 + 轻微散布
            val sp = speed * (0.6f + rnd.nextFloat() * 0.6f)
            val jitter = 80f
            val vx = dirX * sp + (rnd.nextFloat() - 0.5f) * jitter
            val vy = dirY * sp + (rnd.nextFloat() - 0.5f) * jitter
            particles.add(P(px, py, vx, vy,
                size = 3f + rnd.nextFloat() * 6f,
                alpha = 255, color = color))
        }
        start()
    }

    private fun start() {
        if (running) return
        running = true
        // 限速到约 60fps，避免按消息队列速度空转导致粒子瞬间消失
        postDelayed({ step() }, 16)
    }

    private fun step() {
        if (particles.isEmpty()) {
            running = false
            invalidate()
            return
        }
        val dt = 1f / 60f
        val it = particles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.x += p.vx * dt
            p.y += p.vy * dt
            // 轻微减速
            p.vx *= 0.98f; p.vy *= 0.98f
            p.alpha -= 6
            if (p.alpha <= 0) it.remove()
        }
        invalidate()
        postDelayed({ step() }, 16)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (p in particles) {
            paint.color = p.color
            paint.alpha = p.alpha.coerceIn(0, 255)
            canvas.drawCircle(p.x, p.y, p.size, paint)
        }
    }

    companion object {
        /**
         * 挂一个全屏粒子覆盖层。
         *
         * 关键：不能直接 add 到垂直线性根布局——MATCH_PARENT 高度会把原有内容挤出屏幕。
         * 这里挂到内容区的 FrameLayout 上，与根布局并列、叠在其上。
         */
        fun attach(root: android.view.ViewGroup): ParticleOverlayView {
            val v = ParticleOverlayView(root.context)
            v.elevation = 11f
            val host = GlowOverlayView.pickOverlayHost(root)
            host.addView(v, android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT))
            return v
        }
    }
}
