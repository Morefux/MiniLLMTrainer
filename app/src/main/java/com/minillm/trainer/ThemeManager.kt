package com.minillm.trainer

import android.graphics.Color

object ThemeManager {
    const val THEME_DEFAULT = "default"
    const val THEME_LIQUID_GLASS = "liquid_glass"
    const val THEME_NEON_GLOW = "neon_glow"

    private const val PREFS_NAME = "theme_prefs"
    private const val KEY_THEME_ID = "theme_id"
    private const val KEY_DARK_MODE = "dark_mode"

    private fun prefs(context: android.content.Context) =
        context.getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)

    fun getThemeId(context: android.content.Context): String =
        prefs(context).getString(KEY_THEME_ID, THEME_DEFAULT) ?: THEME_DEFAULT

    fun setThemeId(context: android.content.Context, id: String) {
        prefs(context).edit().putString(KEY_THEME_ID, id).apply()
    }

    fun isDarkMode(context: android.content.Context): Boolean =
        prefs(context).getBoolean(KEY_DARK_MODE, false)

    fun setDarkMode(context: android.content.Context, dark: Boolean) {
        prefs(context).edit().putBoolean(KEY_DARK_MODE, dark).apply()
    }

    fun isGlass(context: android.content.Context): Boolean = getThemeId(context) == THEME_LIQUID_GLASS
    fun isNeon(context: android.content.Context): Boolean = getThemeId(context) == THEME_NEON_GLOW

    // 颜色
    fun bgColor(context: android.content.Context): Int {
        val dark = isDarkMode(context)
        return when (getThemeId(context)) {
            THEME_LIQUID_GLASS - if (dark) 0xFF121416.toInt() else 0xFFE8F0F8.toInt()
            THEME_NEON_GLOW - if (dark) 0xFF0A0A14.toInt() else 0xFF101018.toInt()
            else - if (dark) 0xFF1A1A1A.toInt() else 0xFFF2F4F8.toInt()
        }
    }

    fun cardColor(context: android.content.Context): Int {
        val dark = isDarkMode(context)
        return when (getThemeId(context)) {
            THEME_LIQUID_GLASS - if (dark) 0x9922272D.toInt() else 0x99FFFFFF.toInt()
            THEME_NEON_GLOW - if (dark) 0xFF151522.toInt() else 0xFF1A1A28.toInt()
            else - if (dark) 0xFF242424.toInt() else 0xFFFFFFFF.toInt()
        }
    }

    fun primaryColor(context: android.content.Context): Int {
        return when (getThemeId(context)) {
            THEME_LIQUID_GLASS - 0xFF4A6DA7.toInt()
            THEME_NEON_GLOW - 0xFF7C4DFF.toInt()
            else - 0xFF3D5AFE.toInt()
        }
    }

    fun primaryDarkColor(context: android.content.Context): Int {
        return when (getThemeId(context)) {
            THEME_LIQUID_GLASS - 0xFF36548A.toInt()
            THEME_NEON_GLOW - 0xFF5E35D8.toInt()
            else - 0xFF2B3BCE.toInt()
        }
    }

    fun accentColor(context: android.content.Context): Int {
        return when (getThemeId(context)) {
            THEME_LIQUID_GLASS - 0xFF5AC8FA.toInt()
            THEME_NEON_GLOW - 0xFF18E0FF.toInt()
            else - 0xFF3D5AFE.toInt()
        }
    }

    fun textPrimaryColor(context: android.content.Context): Int {
        val dark = isDarkMode(context)
        return when (getThemeId(context)) {
            THEME_LIQUID_GLASS - if (dark) 0xFFE6EAF0.toInt() else 0xFF1A2233.toInt()
            THEME_NEON_GLOW - if (dark) 0xFFE8EAFF.toInt() else 0xFF101020.toInt()
            else - if (dark) 0xFFE0E0E0.toInt() else 0xFF222222.toInt()
        }
    }

    fun textSecondaryColor(context: android.content.Context): Int {
        val dark = isDarkMode(context)
        return when (getThemeId(context)) {
            THEME_LIQUID_GLASS - if (dark) 0xFF9AA5B5.toInt() else 0xFF5A6678.toInt()
            THEME_NEON_GLOW - if (dark) 0xFF9AA0D8.toInt() else 0xFF4A4A68.toInt()
            else - if (dark) 0xFFAAAAAA.toInt() else 0xFF888888.toInt()
        }
    }

    /** 给窗口应用主题背景与状态栏色 */
    fun applyWindow(activity: android.app.Activity) {
        val bg = bgColor(activity)
        activity.window?.decorView?.setBackgroundColor(bg)
        activity.window?.statusBarColor = primaryDarkColor(activity)
        val isLight = !isDarkMode(activity)
        val decor = activity.window?.decorView ?: return
        var flags = decor.systemUiVisibility
        flags = if (isLight) {
            flags or android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        } else {
            flags and android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        }
        decor.systemUiVisibility = flags
    }
}
