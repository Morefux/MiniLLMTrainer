package com.minillm.trainer

import android.app.Activity
import android.app.Dialog
import android.view.View
import android.view.ViewGroup

/**
 * 灵动光效：给任意弹窗挂按压光斑。
 *
 * AlertDialog 画在独立窗口里，挂在 Activity 上的覆盖层会被完全遮住，
 * 因此必须把覆盖层加到弹窗自己的 decorView 上，并绑定弹窗内容面板。
 */
object NeonGlow {

    /** 弹窗显示并挂光斑（非灵动光效主题时什么都不做）。 */
    fun show(activity: Activity, builder: androidx.appcompat.app.AlertDialog.Builder): androidx.appcompat.app.AlertDialog {
        val dialog = builder.show()
        attachToDialog(activity, dialog)
        return dialog
    }

    fun attachToDialog(activity: Activity, dialog: Dialog) {
        if (!ThemeManager.isNeon(activity)) return
        val decor = dialog.window?.decorView as? ViewGroup ?: return
        // 避免重复挂载
        if (decor.getTag(R.id.glow_overlay_tag) != null) return

        val overlay = GlowOverlayView(decor.context)
        overlay.elevation = 12f
        overlay.setAccent(ThemeManager.accentColor(activity))
        decor.addView(overlay, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        decor.setTag(R.id.glow_overlay_tag, overlay)

        // 绑定弹窗内容面板（没有内容时退回整个 decor）
        val content = decor.findViewById<ViewGroup>(android.R.id.content)
        val panel: View = content?.getChildAt(0) ?: decor
        GlowOverlayView.bindPanel(overlay, panel)
    }
}
