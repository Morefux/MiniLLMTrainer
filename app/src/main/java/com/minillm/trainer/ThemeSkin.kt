package com.minillm.trainer

import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.view.View

object ThemeSkin {
    private fun lighten(color: Int, factor: Float = 0.12f): Int {
        val r = (Color.red(color) + (255 - Color.red(color)) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) + (255 - Color.green(color)) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) + (255 - Color.blue(color)) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun darken(color: Int, factor: Float = 0.12f): Int {
        val r = (Color.red(color) * (1 - factor)).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * (1 - factor)).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * (1 - factor)).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    /** 卡片底色（圆角 12dp） */
    fun cardBackground(context: android.content.Context): Drawable {
        val card = ThemeManager.cardColor(context)
        val stroke = if (ThemeManager.isNeon(context)) darken(ThemeManager.accentColor(context), 0.2f) else darken(card, 0.06f)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, 12f)
            setColor(card)
            setStroke(dp(context, 1f).toInt(), stroke)
        }
    }

    /** 用户气泡：渐变 */
    fun userBubbleBackground(context: android.content.Context): Drawable {
        val primary = ThemeManager.primaryColor(context)
        val dark = ThemeManager.primaryDarkColor(context)
        return GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(lighten(primary, 0.06f), dark)
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, 16f)
        }
    }

    /** 助手气泡 */
    fun assistantBubbleBackground(context: android.content.Context): Drawable {
        val card = ThemeManager.cardColor(context)
        val stroke = if (ThemeManager.isNeon(context)) darken(ThemeManager.accentColor(context), 0.2f) else darken(card, 0.06f)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, 16f)
            setColor(card)
            setStroke(dp(context, 1f).toInt(), stroke)
        }
    }

    /** 输入框 */
    fun inputBackground(context: android.content.Context): Drawable {
        val card = ThemeManager.cardColor(context)
        val inputBg = if (ThemeManager.isGlass(context)) lighten(card, 0.35f) else card
        val stroke = if (ThemeManager.isNeon(context)) darken(ThemeManager.accentColor(context), 0.2f) else darken(card, 0.1f)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, 20f)
            setColor(inputBg)
            setStroke(dp(context, 1f).toInt(), stroke)
        }
    }

    /** 发送按钮 */
    fun sendBackground(context: android.content.Context): Drawable {
        val primary = ThemeManager.primaryColor(context)
        return RippleDrawable(
            ColorStateList.valueOf(darken(primary, 0.2f)),
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(context, 20f)
                setColor(primary)
            },
            null
        )
    }

    /** 日志面板底色 */
    fun logBackground(context: android.content.Context): Drawable {
        val logBg = if (ThemeManager.isDarkMode(context)) 0xFF0A0A14.toInt() else 0xFF1A1A28.toInt()
        val stroke = if (ThemeManager.isNeon(context)) darken(ThemeManager.accentColor(context), 0.3f) else 0xFF333355.toInt()
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, 10f)
            setColor(logBg)
            setStroke(dp(context, 1f).toInt(), stroke)
        }
    }

    fun tintPrimary(context: android.content.Context): Int = ThemeManager.primaryColor(context)
    fun tintSecondary(context: android.content.Context): Int = ThemeManager.textSecondaryColor(context)

    /** 对多个 View 应用卡片底色 */
    fun applyCard(context: android.content.Context, vararg views: View) {
        val d = cardBackground(context)
        views.forEach { it.background = d.constantState?.newDrawable() ?: d }
    }

    private fun dp(context: android.content.Context, value: Float): Float =
        value * context.resources.displayMetrics.density
}
