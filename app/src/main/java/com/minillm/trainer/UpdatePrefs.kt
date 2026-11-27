package com.minillm.trainer

import android.content.Context

/**
 * 记录用户选择“忽略此版本”的 versionCode。
 * 自动检查时命中忽略版本不弹窗；手动从侧边栏检查不受影响。
 */
object UpdatePrefs {

    private const val FILE = "update_prefs"
    private const val KEY_IGNORED = "ignored_code"

    fun ignoredCode(context: Context): Int =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getInt(KEY_IGNORED, -1)

    fun ignore(context: Context, code: Int) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putInt(KEY_IGNORED, code).apply()
    }
}
