package com.minillm.trainer

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.random.Random

/**
 * 灵动光效进度条装饰层：丝滑渐变色 + 汇聚粒子沿进度条方向流动，
 * 叠在系统 ProgressBar 之上使用。随 setProgress 更新流动位置。
 */
class NeonProgressView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private var progress = 0
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rnd = Random(System.currentTimeMillis())

    private class Spark(var x: Float, var life: Float, var vy: Float, var r: Float)

    private val sparks = ArrayList<Spark>()
    private var running = false

    fun setProgress(p: Int) {
        progress = p.coerceIn(0, 100)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f) return
        // 进度颜色带（紫 → 青 渐变，丝滑相间）
        val grad = LinearGradient(0f, 0f, w, 0f,
            intArrayOf(0xFF7C4DFF.toInt(), 0xFF00E5FF.toInt(), 0xFF7C4DFF.toInt()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        paint.shader = grad
        val fillW = w * progress / 100f
        val path = Path()
        path.addRoundRect(0f, 0f, fillW, h, h / 2f, h / 2f, Path.Direction.CW)
        canvas.drawPath(path, paint)
        // 汇聚粒子沿进度右端流动
        drawSparks(canvas, fillW, h)
    }

    private fun drawSparks(canvas: Canvas, headX: Float, h: Float) {
        if (progress <= 0 || progress >= 100) {
            sparks.clear(); running = false; return
        }
        // 维持一批小粒子朝进度头汇聚
        if (!running) { running = true; spawnSparks() }
        val it = sparks.iterator()
        while (it.hasNext()) {
            val s = it.next()
            s.x += 90f / 60f
            s.life -= 1f
            if (s.life <= 0f || s.x > headX) it.remove() else {
                particlePaint.color = 0xFF00E5FF.toInt()
                particlePaint.alpha = (s.life * 8f).coerceAtMost(200f).toInt()
                canvas.drawCircle(s.x, h / 2f + s.vy, s.r, particlePaint)
            }
        }
        // 保持粒子数量
        if (sparks.size < 14) spawnSparks()
        // 自驱动动画：进度中途持续刷新，否则粒子只在 setProgress 时冻结一帧
        if (running) postDelayed({ invalidate() }, 40)
    }

    private fun spawnSparks() {
        val headX = width * progress / 100f
        for (i in 0 until 4) {
            sparks.add(Spark(
                x = (rnd.nextFloat() * headX).coerceAtLeast(0f),
                life = 40f + rnd.nextFloat() * 40f,
                vy = (rnd.nextFloat() - 0.5f) * height * 0.8f,
                r = 1.5f + rnd.nextFloat() * 2.5f))
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        sparks.clear()
    }
}
