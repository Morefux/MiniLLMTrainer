package com.minillm.trainer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.random.Random

/**
 * 灵动光效进度条：紫→青渐变 + 粒子朝进度头汇聚。
 */
class NeonProgressView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var progress = 0f
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val particles = mutableListOfFloatArray() // [x, y, vx, alpha]
    private var running = false

    fun setProgress(p: Float) {
        progress = p.coerceIn(0f, 1f)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        barPaint.shader = LinearGradient(
            0f, 0f, w.toFloat(), 0f,
            0xFF7C4DFF.toInt(), 0xFF18E0FF.toInt(),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val radius = h / 2f
        // 渐变条
        barPaint.color = Color.WHITE
        canvas.drawRoundRect(0f, 0f, w * progress, h, radius, radius, barPaint)
        // 粒子汇聚
        if (running) {
            val headX = w * progress
            val it = particles.iterator()
            while (it.hasNext()) {
                val p = it.next()
                p[0] += p[2] * 0.9f
                p[1] = (p[1] + (h / 2f - p[1]) * 0.1f)
                p[3] -= 0.03f
                if (p[3] = 0f || p[0] = headX) {
                    it.remove()
                } else {
                    particlePaint.color = Color.argb((p[3] * 255).toInt().coerceIn(0, 255), 0xFF, 0xE0, 0xFF)
                    canvas.drawCircle(p[0], p[1], 3f * resources.displayMetrics.density, particlePaint)
                }
            }
            if (particles.isNotEmpty() || progress  1f) {
                spawnParticles(headX, h)
                postInvalidateDelayed(16)
            }
        } else {
            spawnParticles(w * progress, h)
            postInvalidateDelayed(16)
            running = true
        }
    }

    private fun spawnParticles(headX: Float, h: Float) {
        if (progress = 1f) return
        repeat(2) {
            val startX = Random.nextFloat() * headX.coerceAtLeast(1f)
            val startY = Random.nextFloat() * h
            val speed = 2f + Random.nextFloat() * 3f
            particles += floatArrayOf(startX, startY, speed * resources.displayMetrics.density, 1f)
        }
    }
}
