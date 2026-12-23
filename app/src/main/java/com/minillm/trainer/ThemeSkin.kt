package com.minillm.trainer

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.OvalShape
import android.view.View
import android.widget.TextView

/**
 * 运行时主题着色：按当前 ThemeManager 主题给界面控件统一上色。
 * 各界面在创建 / onResume 调用对应方法，主题切换后重建界面即可生效。
 *
 * 说明：XML 里的颜色是固定的，主题变化靠这里在运行时生成新的背景与文字色。
 * 液态玻璃主题下生成半透明磨砂卡片底；灵动光效主题下用深色面板 + 紫青强调色。
 */
object ThemeSkin {

    // ---------- 通用控件底色 ----------

    /** 卡片底（设置/主题页的行、训练页等半透明磨砂卡）。 */
    fun cardBackground(context: Context): GradientDrawable {
        val gd = GradientDrawable()
        gd.shape = GradientDrawable.RECTANGLE
        gd.cornerRadius = dp(context, if (ThemeManager.isGlass(context)) 18f else 14f)
        if (ThemeManager.isGlass(context)) {
            // 液态玻璃：上亮下淡的白色渐变，让文字像浮在玻璃上，而不是贴在一块纯白板上
            gd.orientation = GradientDrawable.Orientation.TL_BR
            gd.colors = intArrayOf(0xCCFFFFFF.toInt(), 0x8FFFFFFF.toInt())
        } else {
            gd.setColor(ThemeManager.cardColor(context))
        }
        gd.setStroke(dp(context, 1f).toInt(), strokeColor(context))
        return gd
    }

    /** 用户气泡（渐变主题色）。 */
    fun userBubbleBackground(context: Context): GradientDrawable {
        val gd = GradientDrawable()
        gd.shape = GradientDrawable.RECTANGLE
        val top = ThemeManager.primaryColor(context)
        gd.colors = intArrayOf(lighten(top, 0.08f), darken(top, 0.1f))
        gd.orientation = GradientDrawable.Orientation.BL_TR
        val r = dp(context, 14f)
        gd.cornerRadii = floatArrayOf(r, r, r, r, r, r, dp(context, 4f), dp(context, 4f))
        return gd
    }

    /** 助手气泡（浅色面板 + 描边）。 */
    fun assistantBubbleBackground(context: Context): GradientDrawable {
        val gd = GradientDrawable()
        gd.shape = GradientDrawable.RECTANGLE
        if (ThemeManager.isGlass(context)) {
            gd.orientation = GradientDrawable.Orientation.TL_BR
            gd.colors = intArrayOf(0xD9FFFFFF.toInt(), 0x99FFFFFF.toInt())
        } else {
            gd.setColor(ThemeManager.cardColor(context))
        }
        val r = dp(context, 14f)
        gd.cornerRadii = floatArrayOf(dp(context, 4f), dp(context, 4f), r, r, r, r, r, r)
        gd.setStroke(dp(context, 1f).toInt(), strokeColor(context))
        return gd
    }

    /** 液态玻璃的小标题胶囊底；其它主题返回 null（不加底）。 */
    fun sectionPill(context: Context): GradientDrawable? {
        if (!ThemeManager.isGlass(context)) return null
        val gd = GradientDrawable()
        gd.shape = GradientDrawable.RECTANGLE
        gd.cornerRadius = dp(context, 12f)
        gd.orientation = GradientDrawable.Orientation.TL_BR
        gd.colors = intArrayOf(0xB3FFFFFF.toInt(), 0x66FFFFFF.toInt())
        gd.setStroke(dp(context, 1f).toInt(), 0x99FFFFFF.toInt())
        return gd
    }

    /** 输入框底。 */
    fun inputBackground(context: Context): GradientDrawable {
        val gd = GradientDrawable()
        gd.shape = GradientDrawable.RECTANGLE
        gd.cornerRadius = dp(context, 20f)
        gd.setColor(inputBgColor(context))
        gd.setStroke(dp(context, 1f).toInt(), strokeColor(context))
        return gd
    }

    /** 发送按钮底（主题色圆）。 */
    fun sendBackground(context: Context): RippleDrawable {
        val shape = ShapeDrawable(OvalShape())
        shape.paint.color = ThemeManager.primaryColor(context)
        return RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), shape, null)
    }

    /** 日志面板底（深色）。 */
    fun logBackground(context: Context): GradientDrawable {
        val gd = GradientDrawable()
        gd.shape = GradientDrawable.RECTANGLE
        gd.cornerRadius = dp(context, 10f)
        gd.setColor(logBgColor(context))
        return gd
    }

    // ---------- 颜色派生 ----------

    fun strokeColor(context: Context): Int {
        val id = ThemeManager.themeId(context)
        return when {
            ThemeManager.isNeon(context) -> 0xFF2A3354.toInt()
            ThemeManager.darkMode(context) -> 0xFF2A2E3A.toInt()
            ThemeManager.isGlass(context) -> 0x99C9D8EC.toInt()
            else -> 0xFFE6E9F2.toInt()
        }
    }

    fun inputBgColor(context: Context): Int {
        return when {
            ThemeManager.isNeon(context) -> 0xFF1B2136.toInt()
            ThemeManager.darkMode(context) -> 0xFF20242E.toInt()
            ThemeManager.isGlass(context) -> 0xE6FFFFFF.toInt()
            else -> 0xFFF0F2F8.toInt()
        }
    }

    fun logBgColor(context: Context): Int {
        return when {
            ThemeManager.isNeon(context) -> 0xFF0A0E1C.toInt()
            else -> 0xFF1C2030.toInt()
        }
    }

    // ---------- 文字 ----------

    /** 给 TextView 上色：primary 或 secondary。 */
    fun tintPrimary(tv: TextView) {
        tv.setTextColor(ThemeManager.textPrimaryColor(tv.context))
    }

    fun tintSecondary(tv: TextView) {
        tv.setTextColor(ThemeManager.textSecondaryColor(tv.context))
    }

    // ---------- 工具 ----------

    fun dp(context: Context, value: Float): Float =
        value * context.resources.displayMetrics.density

    private fun lighten(color: Int, f: Float): Int {
        val r = ((color shr 16) and 0xFF); val g = ((color shr 8) and 0xFF); val b = (color and 0xFF)
        val nr = (r + (255 - r) * f).toInt().coerceIn(0, 255)
        val ng = (g + (255 - g) * f).toInt().coerceIn(0, 255)
        val nb = (b + (255 - b) * f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
    }

    private fun darken(color: Int, f: Float): Int {
        val r = ((color shr 16) and 0xFF); val g = ((color shr 8) and 0xFF); val b = (color and 0xFF)
        val nr = (r * (1 - f)).toInt().coerceIn(0, 255)
        val ng = (g * (1 - f)).toInt().coerceIn(0, 255)
        val nb = (b * (1 - f)).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
    }

    /** 把卡片底应用到一组 View。 */
    fun applyCard(vararg views: View) {
        for (v in views) v.background = cardBackground(v.context)
    }
}
