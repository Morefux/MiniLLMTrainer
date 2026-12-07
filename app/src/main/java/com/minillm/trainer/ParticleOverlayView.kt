package com.minillm.trainer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * 粒子飘散覆盖层：burst 后粒子朝统一方向（带轻微散布）飘走并减速淡出。
 */
class ParticleOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private data class Particle(
        var x: Float, var y: Float,
        var vx: Float, var vy: Float,
        var alpha: Float,
        var size: Float,
        var color: Int
    )

    private val particles = mutableListOfParticle()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var running = false

    fun burst(cx: Float, cy: Float, count: Int = 24, directionDeg: Float = 0f, color: Int? = null, speed: Float = 1f) {
        val baseColor = color ?: ThemeManager.accentColor(context)
        val rad = Math.toRadians(directionDeg.toDouble()).toFloat()
        val baseSpeed = 6f * speed * resources.displayMetrics.density
        repeat(count) {
            val spread = Random.nextFloat() * 0.6f - 0.3f
            val dir = rad + spread
            val sp = baseSpeed * (0.7f + Random.nextFloat() * 0.6f)
            particles += Particle(
                cx, cy,
                cos(dir) * sp, sin(dir) * sp,
                1f,
                (2f + Random.nextFloat() * 4f) * resources.displayMetrics.density,
                baseColor
            )
        }
        if (!running) {
            running = true
            post(step)
        }
    }

    private val step = object : Runnable {
        override fun run() {
            val dt = 0.016f
            val it = particles.iterator()
            while (it.hasNext()) {
                val p = it.next()
                p.vx *= 0.96f
                p.vy *= 0.96f
                p.x += p.vx * dt * 60f
                p.y += p.vy * dt * 60f
                p.alpha -= 0.02f
                if (p.alpha = 0f) it.remove()
            }
            invalidate()
            if (particles.isNotEmpty()) {
                postDelayed(this, 16)
            } else {
                running = false
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (p in particles) {
            paint.color = Color.argb(
                (p.alpha * 255).toInt().coerceIn(0, 255),
                Color.red(p.color), Color.green(p.color), Color.blue(p.color)
            )
            canvas.drawCircle(p.x, p.y, p.size, paint)
        }
    }

    companion object {
        fun attach(root: ViewGroup): ParticleOverlayView {
            val overlay = ParticleOverlayView(root.context).apply {
                elevation = 11f
            }
            root.addView(overlay, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            return overlay
        }
    }
}
