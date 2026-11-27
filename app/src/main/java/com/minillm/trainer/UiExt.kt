package com.minillm.trainer

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText

/** 收起软键盘。 */
fun View.hideKeyboard() {
    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    imm?.hideSoftInputFromWindow(windowToken, 0)
}

private fun findEditTextAt(group: ViewGroup, rawX: Float, rawY: Float): EditText? {
    for (i in 0 until group.childCount) {
        val child = group.getChildAt(i)
        if (child.visibility != View.VISIBLE) continue
        val loc = IntArray(2)
        child.getLocationOnScreen(loc)
        val inside = rawX >= loc[0] && rawX <= loc[0] + child.width &&
            rawY >= loc[1] && rawY <= loc[1] + child.height
        if (!inside) continue
        if (child is EditText) return child
        if (child is ViewGroup) {
            findEditTextAt(child, rawX, rawY)?.let { return it }
        }
    }
    return null
}

private fun findClickableAt(group: ViewGroup, rawX: Float, rawY: Float): View? {
    for (i in 0 until group.childCount) {
        val child = group.getChildAt(i)
        if (child.visibility != View.VISIBLE) continue
        val loc = IntArray(2)
        child.getLocationOnScreen(loc)
        val inside = rawX >= loc[0] && rawX <= loc[0] + child.width &&
            rawY >= loc[1] && rawY <= loc[1] + child.height
        if (!inside) continue
        if (child.isClickable) return child
        if (child is ViewGroup) findClickableAt(child, rawX, rawY)?.let { return it }
    }
    return null
}

/**
 * 给根布局设置：点击输入框以外的空白处时，清除输入框焦点并收起键盘。
 * 触摸到按钮/折叠卡片等可点击控件时不收键盘，避免布局重排吃掉第一次点击。
 * 返回 false 不拦截事件，保证按钮、列表等正常点击。
 */
fun View.setupTapToClearFocus() {
    setOnTouchListener { v, event ->
        if (event.action == MotionEvent.ACTION_DOWN && v is ViewGroup) {
            val onEditable = findEditTextAt(v, event.rawX, event.rawY) != null
            val onClickable = findClickableAt(v, event.rawX, event.rawY) != null
            if (!onEditable && !onClickable) {
                v.findFocus()?.clearFocus()
                v.hideKeyboard()
            }
        }
        false
    }
}
