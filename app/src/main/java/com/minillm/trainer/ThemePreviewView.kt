package com.minillm.trainer

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

/**
 * 主题卡片顶部的迷你预览图：用极简的“小界面”把一套主题的底色、顶栏渐变、
 * 两个对话气泡和强调色一次画出来，选主题前先看效果，不用挨个应用试。
 *
 * 纯 Canvas 绘制，不依赖图片资源，三套主题共用同一份骨架，只是换调色板。
 */
class ThemePreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private var themeId: String = ThemeManager.DEFAULT
    private var dark: Boolean = false

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val clip = Path()
    private val bubblePath = Path()

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    /** 指定这张预览画哪套主题（与当前正在用的主题无关）。 */
    fun setTheme(id: String, darkMode: Boolean = ThemeManager.darkMode(context)) {
        if (themeId == id && dark == darkMode) return
        themeId = id
        dark = darkMode
        invalidate()
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density

    private data class Palette(
        val bgStart: Int, val bgEnd: Int,
        val barStart: Int, val barEnd: Int,
        val card: Int, val cardStroke: Int,
        val primary: Int,
        val accent: Int,
        val lightText: Boolean
    )

    private fun palette(): Palette = when (themeId) {
        ThemeManager.NEON_GLOW -> Palette(
            bgStart = 0xFF121B36.toInt(), bgEnd = 0xFF070A14.toInt(),
            barStart = 0xFF8E5CFF.toInt(), barEnd = 0xFF3A1B7A.toInt(),
            card = 0xFF181F38.toInt(), cardStroke = 0xFF2A3354.toInt(),
            primary = 0xFF7C4DFF.toInt(), accent = 0xFF00E5FF.toInt(),
            lightText = true
        )
        ThemeManager.LIQUID_GLASS -> if (dark) Palette(
            bgStart = 0xFF1A2233.toInt(), bgEnd = 0xFF101624.toInt(),
            barStart = 0xFF33456B.toInt(), barEnd = 0xFF1C2842.toInt(),
            card = 0x99FFFFFF.toInt(), cardStroke = 0xFF3A4763.toInt(),
            primary = 0xFF5E97F6.toInt(), accent = 0xFF8FD3FF.toInt(),
            lightText = true
        ) else Palette(
            bgStart = 0xFFEAF3FF.toInt(), bgEnd = 0xFFF1E9FF.toInt(),
            barStart = 0xFF7FAEFF.toInt(), barEnd = 0xFF5E97F6.toInt(),
            card = 0xCCFFFFFF.toInt(), cardStroke = 0x99C9D8EC.toInt(),
            primary = 0xFF5E97F6.toInt(), accent = 0xFF5E97F6.toInt(),
            lightText = false
        )
        else -> if (dark) Palette(
            bgStart = 0xFF181C2A.toInt(), bgEnd = 0xFF0E1119.toInt(),
            barStart = 0xFF4A63FF.toInt(), barEnd = 0xFF22307A.toInt(),
            card = 0xFF20242E.toInt(), cardStroke = 0xFF2A2E3A.toInt(),
            primary = 0xFF3D5AFE.toInt(), accent = 0xFF7C8CFF.toInt(),
            lightText = true
        ) else Palette(
            bgStart = 0xFFFFFFFF.toInt(), bgEnd = 0xFFF3F5FC.toInt(),
            barStart = 0xFF6B84FF.toInt(), barEnd = 0xFF3D5AFE.toInt(),
            card = 0xFFFFFFFF.toInt(), cardStroke = 0xFFE6E9F2.toInt(),
            primary = 0xFF3D5AFE.toInt(), accent = 0xFF3D5AFE.toInt(),
            lightText = false
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val p = palette()
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = dp(14f)

        // 整体圆角裁剪，像个缩小版的手机屏
        clip.reset()
        rect.set(0f, 0f, w, h)
        clip.addRoundRect(rect, r, r, Path.Direction.CW)
        val save = canvas.save()
        canvas.clipPath(clip)

        // 1. 页面底色
        paint.shader = LinearGradient(0f, 0f, w, h, p.bgStart, p.bgEnd, Shader.TileMode.CLAMP)
        paint.style = Paint.Style.FILL
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null

        // 2. 主题专属氛围：灵动光效撒星点，液态玻璃打一道斜向高光
        when (themeId) {
            ThemeManager.NEON_GLOW -> {
                val stars = arrayOf(
                    floatArrayOf(0.12f, 0.46f, 1.1f), floatArrayOf(0.30f, 0.74f, 0.8f),
                    floatArrayOf(0.58f, 0.30f, 1.4f), floatArrayOf(0.82f, 0.62f, 0.9f),
                    floatArrayOf(0.68f, 0.86f, 1.2f), floatArrayOf(0.44f, 0.52f, 0.7f)
                )
                paint.color = 0xCCFFFFFF.toInt()
                for (s in stars) {
                    canvas.drawCircle(w * s[0], h * s[1], dp(s[2]), paint)
                }
                // 强调色光晕，暗示“灵动光效”的光斑
                paint.shader = RadialGradient(
                    w - dp(18f), dp(30f), dp(26f),
                    intArrayOf((p.accent and 0x00FFFFFF) or 0x55000000, 0x00000000),
                    floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawCircle(w - dp(18f), dp(30f), dp(26f), paint)
                paint.shader = null
            }
            ThemeManager.LIQUID_GLASS -> {
                val sheen = Path()
                sheen.moveTo(-w * 0.1f, h * 0.62f)
                sheen.lineTo(w * 0.55f, -h * 0.2f)
                sheen.lineTo(w * 0.82f, -h * 0.2f)
                sheen.lineTo(w * 0.2f, h * 0.9f)
                sheen.close()
                paint.color = if (dark) 0x14FFFFFF else 0x66FFFFFF
                canvas.drawPath(sheen, paint)
            }
        }

        // 3. 顶栏渐变 + 假标题
        val barH = dp(26f)
        paint.shader = LinearGradient(0f, 0f, w, barH, p.barStart, p.barEnd, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, barH, paint)
        paint.shader = null
        paint.color = 0xF2FFFFFF.toInt()
        canvas.drawCircle(dp(13f), barH / 2f, dp(2.6f), paint)
        rect.set(dp(22f), barH / 2f - dp(1.6f), dp(22f) + w * 0.22f, barH / 2f + dp(1.6f))
        canvas.drawRoundRect(rect, dp(1.6f), dp(1.6f), paint)

        // 4. 助手气泡（左，浅面板 + 描边 + 两行假文字）
        val aLeft = dp(12f)
        val aTop = barH + dp(12f)
        val aW = w * 0.50f
        val aH = dp(20f)
        rect.set(aLeft, aTop, aLeft + aW, aTop + aH)
        val aRadii = floatArrayOf(dp(3f), dp(3f), dp(8f), dp(8f), dp(8f), dp(8f), dp(8f), dp(8f))
        paint.style = Paint.Style.FILL
        paint.color = p.card
        bubblePath.reset()
        bubblePath.addRoundRect(rect, aRadii, Path.Direction.CW)
        canvas.drawPath(bubblePath, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1f)
        paint.color = p.cardStroke
        canvas.drawPath(bubblePath, paint)
        paint.style = Paint.Style.FILL
        paint.color = if (p.lightText) 0x8CFFFFFF.toInt() else 0x8C5A6480.toInt()
        rect.set(aLeft + dp(7f), aTop + dp(7f), aLeft + aW * 0.78f, aTop + dp(9.2f))
        canvas.drawRoundRect(rect, dp(1.1f), dp(1.1f), paint)
        rect.set(aLeft + dp(7f), aTop + dp(12f), aLeft + aW * 0.55f, aTop + dp(14.2f))
        canvas.drawRoundRect(rect, dp(1.1f), dp(1.1f), paint)

        // 5. 用户气泡（右，主题色渐变，右下角收一点，跟真界面的气泡同一个节奏）
        val uW = w * 0.42f
        val uH = dp(18f)
        val uLeft = w - dp(12f) - uW
        val uTop = aTop + aH + dp(9f)
        paint.shader = LinearGradient(uLeft, uTop, uLeft + uW, uTop + uH,
            ThemeSkin.lighten(p.primary, 0.10f), p.primary, Shader.TileMode.CLAMP)
        rect.set(uLeft, uTop, uLeft + uW, uTop + uH)
        val uRadii = floatArrayOf(dp(8f), dp(8f), dp(8f), dp(8f), dp(3f), dp(3f), dp(8f), dp(8f))
        bubblePath.reset()
        bubblePath.addRoundRect(rect, uRadii, Path.Direction.CW)
        canvas.drawPath(bubblePath, paint)
        paint.shader = null
        paint.color = 0xD9FFFFFF.toInt()
        rect.set(uLeft + dp(7f), uTop + dp(7.4f), uLeft + uW * 0.62f, uTop + dp(9.6f))
        canvas.drawRoundRect(rect, dp(1.1f), dp(1.1f), paint)

        canvas.restoreToCount(save)

        // 6. 外框：细描边把预览从卡片底上轻轻托起来
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1f)
        paint.color = if (dark) 0x33FFFFFF else 0x1A0B1B3A
        rect.set(dp(0.5f), dp(0.5f), w - dp(0.5f), h - dp(0.5f))
        canvas.drawRoundRect(rect, r, r, paint)
        paint.style = Paint.Style.FILL
    }
}
