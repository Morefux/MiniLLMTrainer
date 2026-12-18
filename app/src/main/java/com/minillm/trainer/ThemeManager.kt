package com.minillm.trainer

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences

/**
 * 主题管理器：三套内置主题 + 深色模式开关，全局持久化。
 *
 * 说明：Android 的界面是编译期 XML + Kotlin 写死的，无法在运行期注入整套 UI 样式，
 * 因此采用“内置主题 + 全局运行时着色”的方式：各界面在创建/重绘时读取当前主题
 * 的配色并应用到现有控件上。液态玻璃用半透明磨砂近似实现。
 */
object ThemeManager {

    private const val PREFS = "theme_prefs"
    private const val KEY_THEME = "theme_id"
    private const val KEY_DARK = "dark_mode"

    const val DEFAULT = "default"
    const val LIQUID_GLASS = "liquid_glass"
    const val NEON_GLOW = "neon_glow"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 当前主题 id（DEFAULT / LIQUID_GLASS / NEON_GLOW）。 */
    fun themeId(context: Context): String = prefs(context).getString(KEY_THEME, DEFAULT) ?: DEFAULT

    fun setTheme(context: Context, id: String) {
        prefs(context).edit().putString(KEY_THEME, id).apply()
    }

    /** 深色模式开关（独立于主题，叠加生效）。 */
    fun darkMode(context: Context): Boolean = prefs(context).getBoolean(KEY_DARK, false)

    fun setDarkMode(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_DARK, on).apply()
    }

    /** 主题显示名称。 */
    fun displayName(id: String): String = when (id) {
        LIQUID_GLASS -> "液态玻璃"
        NEON_GLOW -> "灵动光效"
        else -> "默认"
    }

    /** 主题简介。 */
    fun description(id: String): String = when (id) {
        LIQUID_GLASS -> "半透明磨砂玻璃质感，柔和光影与圆角，轻盈通透。"
        NEON_GLOW -> "华为风格的灵动光效：粒子飘散、光斑按压、丝滑进度条。"
        else -> "当前界面样式，简洁明快。"
    }

    // ---------- 配色 ----------

    private fun isDark(context: Context) = darkMode(context)

    fun bgColor(context: Context): Int {
        val id = themeId(context)
        return when {
            isDark(context) && id == NEON_GLOW -> 0xFF070B14.toInt()
            isDark(context) -> 0xFF0E0F14.toInt()
            id == NEON_GLOW -> 0xFF0B1020.toInt()
            id == LIQUID_GLASS -> 0xFFEFF4F8.toInt()
            else -> 0xFFF4F5FB.toInt()
        }
    }

    fun cardColor(context: Context): Int {
        val id = themeId(context)
        return when {
            isDark(context) -> 0xFF1B1F29.toInt()
            id == NEON_GLOW -> 0xFF141A2E.toInt()
            id == LIQUID_GLASS -> 0x80FFFFFF.toInt()
            else -> 0xFFFFFFFF.toInt()
        }
    }

    fun primaryColor(context: Context): Int {
        return when (themeId(context)) {
            NEON_GLOW -> 0xFF7C4DFF.toInt()
            LIQUID_GLASS -> 0xFF5E97F6.toInt()
            else -> 0xFF3D5AFE.toInt()
        }
    }

    fun primaryDarkColor(context: Context): Int {
        return when (themeId(context)) {
            NEON_GLOW -> 0xFF351A86.toInt()
            LIQUID_GLASS -> 0xFF2962CC.toInt()
            else -> 0xFF1B3AD8.toInt()
        }
    }

    fun accentColor(context: Context): Int {
        return when (themeId(context)) {
            NEON_GLOW -> 0xFF00E5FF.toInt()
            LIQUID_GLASS -> 0xFF00B8D4.toInt()
            else -> 0xFF00BFA5.toInt()
        }
    }

    fun textPrimaryColor(context: Context): Int {
        val id = themeId(context)
        return when {
            isDark(context) -> 0xFFE6EAF2.toInt()
            id == NEON_GLOW -> 0xFFEAEFFF.toInt()
            else -> 0xFF1E2233.toInt()
        }
    }

    fun textSecondaryColor(context: Context): Int {
        val id = themeId(context)
        return when {
            isDark(context) -> 0xFF9AA4BC.toInt()
            id == NEON_GLOW -> 0xFF93A1C6.toInt()
            id == LIQUID_GLASS -> 0xFF5B6B7C.toInt()
            else -> 0xFF5C6273.toInt()
        }
    }

    /** 是否是灵动光效主题（用于启用粒子特效）。 */
    fun isNeon(context: Context): Boolean = themeId(context) == NEON_GLOW

    /** 是否是液态玻璃主题。 */
    fun isGlass(context: Context): Boolean = themeId(context) == LIQUID_GLASS

    /** 液态玻璃的柔和渐变窗底（斜向蓝白）；其它主题返回 null，用纯色底。 */
    fun glassGradient(context: Context): android.graphics.drawable.GradientDrawable? {
        if (!isGlass(context)) return null
        val colors = if (darkMode(context)) {
            intArrayOf(0xFF0F1520.toInt(), 0xFF121A27.toInt(), 0xFF171320.toInt())
        } else {
            intArrayOf(0xFFF5F9FF.toInt(), 0xFFE9F0FC.toInt(), 0xFFF7F2FD.toInt())
        }
        return android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR, colors)
    }

    /** 给页面根布局上底：液态玻璃用渐变，灵动光效用深蓝夜空渐变，其它主题用纯色。 */
    fun applyRootBackground(view: android.view.View) {
        val ctx = view.context
        val g = glassGradient(ctx)
        if (g != null) {
            view.background = g
            return
        }
        if (isNeon(ctx)) {
            view.background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                if (darkMode(ctx)) intArrayOf(0xFF0A0E1B.toInt(), 0xFF05070D.toInt())
                else intArrayOf(0xFF121B36.toInt(), 0xFF070A14.toInt()))
            return
        }
        view.setBackgroundColor(bgColor(ctx))
    }

    /**
     * 把当前主题应用到整个窗口背景与状态栏/导航栏。
     * 各 Activity 在 onCreate 调用一次即可；onResume 再次调用以便主题切换后返回即时生效。
     */
    fun applyWindow(activity: Activity) {
        val bg = bgColor(activity)
        activity.window.decorView.setBackgroundColor(bg)
        // 状态栏跟工具栏渐变的顶端取同一个色，顶部不再出现一道突兀的深色条
        activity.window.statusBarColor = toolbarTopColor(activity)
        activity.window.navigationBarColor = bg
        val lightBg = themeId(activity) != NEON_GLOW && !darkMode(activity)
        var flags = activity.window.decorView.systemUiVisibility
        // 状态栏图标：顶部是彩色渐变，统一用白色图标
        flags = flags and android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        // 底部导航栏图标：浅色页面用深色图标，深色页面用白色图标
        flags = if (lightBg) {
            flags or android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        } else {
            flags and android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
        }
        activity.window.decorView.systemUiVisibility = flags
    }

    /** 工具栏渐变顶端颜色（同时用作状态栏色）。 */
    fun toolbarTopColor(context: Context): Int {
        val dark = darkMode(context)
        return when (themeId(context)) {
            NEON_GLOW -> 0xFF8E5CFF.toInt()
            LIQUID_GLASS -> if (dark) 0xFF33456B.toInt() else 0xFF7FAEFF.toInt()
            else -> if (dark) 0xFF4A63FF.toInt() else 0xFF6B84FF.toInt()
        }
    }
}
