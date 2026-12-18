package com.minillm.trainer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup

/**
 * 按压光斑覆盖层：灵动光效主题下，在指定面板区域内按压时出现柔光斑。
 *
 * 覆盖层挂在全屏根布局上（MATCH_PARENT），不插入到面板内部，避免破坏
 * LinearLayout/CardView 的原有排版；按压事件通过目标面板的触摸监听上报，
 * 坐标已换算到覆盖层（屏幕）坐标系。
 */
class GlowOverlayView(context: Context) : View(context) {

    private var cx = -1f
    private var cy = -1f
    private var radius = 0f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    // 光斑颜色：默认灵动光效的紫，可被 setAccent 覆盖为当前主题强调色
    private var accentColor = 0xFF7C4DFF.toInt()
    private var coreColor = 0xFFFFFFFF.toInt()

    init {
        isClickable = false
        isFocusable = false
    }

    fun setAccent(color: Int, core: Int = 0xFFFFFFFF.toInt()) {
        accentColor = color
        coreColor = core
    }

    fun onDown(x: Float, y: Float) {
        if (!isGlowTheme()) return
        alpha = 1f
        cx = x; cy = y
        radius = 0f
        animateRadiusTo(maxRadius())
        invalidate()
    }

    fun onMove(x: Float, y: Float) {
        if (!isGlowTheme()) return
        cx = x; cy = y
        invalidate()
    }

    fun onUp() {
        if (!isGlowTheme() || cx < 0f) return
        // 松手：先轻轻扩散一下，再整体淡出，不再突然消失
        animateRadiusTo(radius * 1.18f)
        animate().alpha(0f).setDuration(170).withEndAction {
            cx = -1f; cy = -1f; radius = 0f
            alpha = 1f
            invalidate()
        }.start()
    }

    /** 真正的小光斑：半径约 36dp，只罩住指尖周围一小圈。 */
    private fun maxRadius(): Float = 36f * resources.displayMetrics.density

    private fun isGlowTheme(): Boolean = ThemeManager.isNeon(context)

    private var radiusAnimator: android.animation.ValueAnimator? = null
    private fun animateRadiusTo(target: Float, end: (() -> Unit)? = null) {
        radiusAnimator?.cancel()
        val start = radius
        radiusAnimator = android.animation.ValueAnimator.ofFloat(start, target).apply {
            duration = if (target > start) 220 else 260
            addUpdateListener {
                radius = it.animatedValue as Float
                invalidate()
            }
            if (end != null) addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) { end() }
            })
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // 只有灵动光效主题才画光斑；切到别的主题后自动静默
        if (!isGlowTheme()) return
        if (radius <= 0f || cx < 0f) return

        // 外层柔光：中心稍亮、往外快速衰减，边缘不要拖出一圈灰
        val halo = RadialGradient(cx, cy, radius,
            intArrayOf(withAlpha(accentColor, 96), withAlpha(accentColor, 38), withAlpha(accentColor, 0)),
            floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP)
        paint.shader = halo
        canvas.drawCircle(cx, cy, radius, paint)

        // 内芯：一小点白光，像光从玻璃底面透出来
        val innerR = radius * 0.30f
        val inner = RadialGradient(cx, cy, innerR,
            intArrayOf(withAlpha(coreColor, 150), withAlpha(coreColor, 46), withAlpha(coreColor, 0)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        corePaint.shader = inner
        canvas.drawCircle(cx, cy, innerR, corePaint)

        // 一圈极细的光环，给光斑一点“灵动”的边界感
        corePaint.shader = null
        corePaint.style = Paint.Style.STROKE
        corePaint.strokeWidth = 1.2f * resources.displayMetrics.density
        corePaint.color = withAlpha(accentColor, 60)
        canvas.drawCircle(cx, cy, radius * 0.66f, corePaint)
        corePaint.style = Paint.Style.FILL
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return (color and 0x00FFFFFF) or (alpha shl 24)
    }

    companion object {
        /**
         * 在根布局上创建全屏覆盖层，并给一组面板绑定按压光斑。
         *
         * 关键：覆盖层不能直接 add 到垂直线性根布局里——MATCH_PARENT 高度的子 View 会
         * 占满整个高度，把原有内容（例如对话页的输入栏）挤出屏幕。这里改挂到内容区的
         * FrameLayout（setContentView 的 content 父容器）上，与根布局并列、叠在其上。
         */
        fun attach(root: ViewGroup, vararg panels: View): GlowOverlayView {
            val overlay = GlowOverlayView(root.context)
            overlay.elevation = 10f
            overlay.setAccent(ThemeManager.accentColor(root.context))
            val host = pickOverlayHost(root)
            host.addView(overlay, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            for (panel in panels) bindPanel(overlay, panel)
            return overlay
        }

        /** 找可安全叠加全屏子 View 的宿主：优先 content 的 FrameLayout。 */
        fun pickOverlayHost(root: ViewGroup): ViewGroup {
            val p = root.parent
            return when {
                p is android.widget.FrameLayout -> p
                root is android.widget.FrameLayout -> root
                // 兜底：用根布局的 overlay 层，不参与布局测量
                else -> root
            }
        }

        /** 给单个面板绑定按压光斑（坐标换算到屏幕坐标）。 */
        fun bindPanel(overlay: GlowOverlayView, panel: View) {
            // 只有灵动光效主题才需要这套触摸监听；其它主题完全不干预原有交互
            if (!ThemeManager.isNeon(panel.context)) return
            // CardView 等默认不可点击的容器收不到触摸事件，光斑就不会出现，
            // 必须确保面板 clickable 才能收到 ACTION_DOWN/MOVE/UP。
            panel.isClickable = true
            panel.setOnTouchListener { _, ev ->
                if (!ThemeManager.isNeon(panel.context)) return@setOnTouchListener false
                val loc = IntArray(2)
                overlay.getLocationOnScreen(loc)
                val x = ev.rawX - loc[0]
                val y = ev.rawY - loc[1]
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> overlay.onDown(x, y)
                    MotionEvent.ACTION_MOVE -> overlay.onMove(x, y)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> overlay.onUp()
                }
                // 返回 false：不抢占点击/长按/滚动等原有交互
                false
            }
        }
    }
}
