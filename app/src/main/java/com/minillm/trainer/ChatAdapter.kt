package com.minillm.trainer

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.minillm.trainer.databinding.ItemChatBinding
import com.minillm.trainer.engine.ChatMessage
import com.minillm.trainer.engine.Markdown

/**
 * 对话消息列表。
 *
 * 删除交互：
 *  1. 长按某条消息，该条上方出现一个很小的「删除」按钮；
 *  2. 点它进入多选模式，每条消息左侧出现勾选圆点；
 *  3. 底部出现删除栏，点「删除」把选中的消息一起删掉（只隐藏显示，记录保留）。
 *
 * 索引说明：界面显示的是过滤掉软删除后的列表，而流式输出用的是 meta.messages 的原始下标，
 * 因此插入/刷新都通过 notifyMetaXxx 把原始下标换算成显示下标。
 */
class ChatAdapter(
    private val all: List<ChatMessage>,
    private val onLatex: (String) -> Unit = {},
    private val onSelectionChanged: (Int) -> Unit = {}
) : RecyclerView.Adapter<ChatAdapter.VH>() {

    companion object {
        val PAYLOAD_TEXT = "payload_text"
    }

    /** 当前显示的消息（跳过软删除）。 */
    private val visible = ArrayList<ChatMessage>().apply {
        all.forEach { if (!it.deleted) add(it) }
    }

    /** 是否处于多选模式。 */
    var selectionMode = false
        private set

    /** 长按后要显示小删除按钮的那一条（显示下标），-1 表示没有。 */
    private var quickDeletePos = -1

    /** 多选模式下已选中的显示下标。 */
    private val selected = LinkedHashSet<Int>()

    private val dotAnimations = HashMap<RecyclerView.ViewHolder, android.animation.ObjectAnimator>()

    inner class VH(val v: ItemChatBinding) : RecyclerView.ViewHolder(v.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemChatBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val m = visible[position]
        when {
            m.isFoldable -> bindFold(holder, m)
            m.isMath -> bindMath(holder, m)
            else -> bindBubble(holder, m)
        }
        bindQuickDelete(holder, position, m)
        bindSelection(holder, position)
        holder.v.root.setOnClickListener {
            if (selectionMode) toggle(position)
        }
        holder.v.root.setOnLongClickListener {
            if (selectionMode) {
                false
            } else {
                quickDeletePos = position
                notifyItemChanged(position)
                true
            }
        }
    }

    override fun onBindViewHolder(holder: VH, position: Int, payloads: MutableList<Any>) {
        if (payloads.contains(PAYLOAD_TEXT)) {
            val m = visible[position]
            holder.v.tvBubble.text = Markdown.render(m.content)
            bindDot(holder, m)
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    // ---------- 小删除按钮与多选 ----------

    /** 长按后的小删除按钮：贴在该条消息上方，用户消息靠右、助手消息靠左。 */
    private fun bindQuickDelete(holder: VH, position: Int, m: ChatMessage) {
        val chip = holder.v.btnQuickDelete
        val show = !selectionMode && quickDeletePos == position
        chip.visibility = if (show) View.VISIBLE else View.GONE
        if (!show) return
        val ctx = holder.v.root.context
        val density = ctx.resources.displayMetrics.density
        // 深色主题（灵动光效）下用深底红字，浅色主题用浅底红字，别让一个小粉块太跳
        val neon = ThemeManager.isNeon(ctx)
        chip.background = GradientDrawable().apply {
            cornerRadius = 11 * density
            setColor(if (neon) 0xFF2A1A20.toInt() else 0xFFFFF3F3.toInt())
            setStroke((1 * density).toInt(),
                if (neon) 0x66FF6B6B.toInt() else 0xFFFFD3D6.toInt())
        }
        chip.setTextColor(if (neon) 0xFFFF8A8F.toInt() else 0xFFE5484D.toInt())
        val lp = chip.layoutParams as LinearLayout.LayoutParams
        lp.gravity = if (m.isUser) Gravity.END else Gravity.START
        lp.bottomMargin = (2 * density).toInt()
        chip.layoutParams = lp
        chip.setOnClickListener { enterSelection(position) }
    }

    private fun bindSelection(holder: VH, position: Int) {
        val ctx = holder.v.root.context
        val mark = holder.v.selectMark
        val density = ctx.resources.displayMetrics.density
        if (!selectionMode) {
            mark.visibility = View.GONE
            holder.v.root.background = null
            return
        }
        mark.visibility = View.VISIBLE
        val on = selected.contains(position)
        mark.text = if (on) "✓" else ""
        val d = GradientDrawable()
        d.shape = GradientDrawable.OVAL
        if (on) {
            d.setColor(ThemeManager.primaryColor(ctx))
        } else {
            d.setColor(0x00000000)
            d.setStroke((1.5f * density).toInt(), ThemeSkin.strokeColor(ctx))
        }
        mark.background = d
        // 选中行给一层淡淡的主题色，方便看清选了哪几条
        holder.v.root.background = if (on) {
            GradientDrawable().apply {
                cornerRadius = 12 * density
                setColor((ThemeManager.primaryColor(ctx) and 0x00FFFFFF) or (0x1F shl 24))
            }
        } else null
    }

    /** 进入多选模式，并把这第一条选中。 */
    fun enterSelection(position: Int) {
        selectionMode = true
        quickDeletePos = -1
        selected.clear()
        if (position in visible.indices) selected.add(position)
        notifyDataSetChanged()
        onSelectionChanged(selected.size)
    }

    fun exitSelection() {
        if (!selectionMode && selected.isEmpty()) return
        selectionMode = false
        quickDeletePos = -1
        selected.clear()
        notifyDataSetChanged()
        onSelectionChanged(0)
    }

    private fun toggle(position: Int) {
        if (!selected.add(position)) selected.remove(position)
        notifyItemChanged(position)
        onSelectionChanged(selected.size)
    }

    /** 全选 / 取消全选，返回是否已全选。 */
    fun toggleSelectAll(): Boolean {        if (selected.size == visible.size) {
            selected.clear()
            notifyDataSetChanged()
            onSelectionChanged(0)
            return false
        }
        selected.clear()
        for (i in visible.indices) selected.add(i)
        notifyDataSetChanged()
        onSelectionChanged(selected.size)
        return true
    }

    fun selectedCount(): Int = selected.size

    fun allSelected(): Boolean = visible.isNotEmpty() && selected.size == visible.size

    /** 选中项各自在列表里的显示下标，删除时用来算每一条所在的屏幕区域。 */
    fun selectedPositions(): List<Int> = selected.sorted()

    /**
     * 删除选中的消息：标记为软删除（记录保留），带移除动画。
     * 返回被删除的消息，用于保存 .meta。
     */
    fun deleteSelected(): List<ChatMessage> {
        if (selected.isEmpty()) return emptyList()
        val removed = ArrayList<ChatMessage>()
        // 从后往前删，避免下标错位
        for (p in selected.sortedDescending()) {
            val m = visible.getOrNull(p) ?: continue
            m.deleted = true
            removed.add(m)
            visible.removeAt(p)
            notifyItemRemoved(p)
        }
        selectionMode = false
        quickDeletePos = -1
        selected.clear()
        if (visible.isNotEmpty()) notifyItemRangeChanged(0, visible.size)
        onSelectionChanged(0)
        return removed
    }

    // ---------- 与 meta.messages 原始下标同步 ----------

    /** meta.messages[index] 新增后调用：换算成显示下标再插入。 */
    fun notifyMetaInserted(metaIndex: Int) {
        val msg = all.getOrNull(metaIndex) ?: return
        if (visible.any { it === msg }) return
        var pos = 0
        for (i in 0 until metaIndex) if (!all[i].deleted) pos++
        visible.add(pos, msg)
        notifyItemInserted(pos)
    }

    /** meta.messages[index] 内容变化后调用。 */
    fun notifyMetaChanged(metaIndex: Int, payload: Any? = null) {
        val msg = all.getOrNull(metaIndex) ?: return
        val pos = visible.indexOfFirst { it === msg }
        if (pos < 0) return
        if (payload != null) notifyItemChanged(pos, payload) else notifyItemChanged(pos)
    }

    // ---------- 普通气泡 ----------

    private fun bindBubble(holder: VH, m: ChatMessage) {
        holder.v.foldBox.visibility = View.GONE
        holder.v.mathBox.visibility = View.GONE
        holder.v.bubbleBox.visibility = View.VISIBLE
        holder.v.tvBubble.text = Markdown.render(m.content)
        styleBubble(holder, m)
        bindDot(holder, m)
    }

    private fun styleBubble(holder: VH, m: ChatMessage) {
        val ctx = holder.v.root.context
        val lp = holder.v.bubbleBox.layoutParams as LinearLayout.LayoutParams
        when {
            m.isSystem -> {
                holder.v.bubbleBox.background = null
                holder.v.tvBubble.setTextColor(ThemeManager.textSecondaryColor(ctx))
                holder.v.tvBubble.textSize = 12f
                lp.gravity = Gravity.CENTER
                lp.marginStart = 24
                lp.marginEnd = 24
            }
            m.isUser -> {
                holder.v.bubbleBox.background = ThemeSkin.userBubbleBackground(ctx)
                holder.v.tvBubble.setTextColor(0xFFFFFFFF.toInt())
                holder.v.tvBubble.textSize = 15f
                lp.gravity = Gravity.END
                lp.marginStart = 64
                lp.marginEnd = 0
            }
            else -> {
                holder.v.bubbleBox.background = ThemeSkin.assistantBubbleBackground(ctx)
                holder.v.tvBubble.setTextColor(ThemeManager.textPrimaryColor(ctx))
                holder.v.tvBubble.textSize = 15f
                lp.gravity = Gravity.START
                lp.marginStart = 0
                lp.marginEnd = 64
            }
        }
        holder.v.bubbleBox.layoutParams = lp
    }

    // ---------- 可折叠卡片 ----------

    private fun bindFold(holder: VH, m: ChatMessage) {
        holder.v.bubbleBox.visibility = View.GONE
        holder.v.mathBox.visibility = View.GONE
        holder.v.foldBox.visibility = View.VISIBLE
        cancelDot(holder)
        // 卡片底与文字按主题着色
        holder.v.foldBox.background = ThemeSkin.cardBackground(holder.v.root.context)
        holder.v.tvFoldTitle.setTextColor(ThemeManager.textPrimaryColor(holder.v.root.context))
        holder.v.tvFoldText.setTextColor(ThemeManager.textSecondaryColor(holder.v.root.context))

        holder.v.tvFoldTitle.text = m.foldTitle
        holder.v.ivFoldIcon.setImageResource(
            if (m.role == "web") R.drawable.ic_web else R.drawable.ic_think)
        holder.v.foldHeader.setOnClickListener {
            m.expanded = !m.expanded
            applyFoldState(holder, m, animate = true)
        }

        if (m.role == "web" && m.sources.isNotEmpty()) {
            // 联网卡片：来源渲染为可点击链接栏
            holder.v.tvFoldText.visibility = View.GONE
            holder.v.linkBox.removeAllViews()
            m.sources.forEachIndexed { i, (title, url) ->
                val tv = TextView(holder.v.root.context).apply {
                    text = "${i + 1}. $title"
                    setBackgroundResource(R.drawable.bg_link_item)
                    setTextColor(ThemeManager.primaryColor(context))
                    textSize = 13f
                    maxLines = 2
                    val d = resources.displayMetrics.density
                    val pad = (10 * d).toInt()
                    setPadding(pad, pad, pad, pad)
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT)
                    lp.topMargin = if (i == 0) (6 * d).toInt() else (8 * d).toInt()
                    layoutParams = lp
                    setOnClickListener {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                        }
                    }
                }
                holder.v.linkBox.addView(tv)
            }
        } else {
            holder.v.linkBox.visibility = View.GONE
            holder.v.tvFoldText.text = m.content
        }
        applyFoldState(holder, m, animate = false)
    }

    private fun applyFoldState(holder: VH, m: ChatMessage, animate: Boolean) {
        val bodyVisible = if (m.expanded) View.VISIBLE else View.GONE
        holder.v.tvFoldText.visibility =
            if (m.role == "web" && m.sources.isNotEmpty()) View.GONE else bodyVisible
        holder.v.linkBox.visibility =
            if (m.role == "web" && m.sources.isNotEmpty()) bodyVisible else View.GONE
        val target = if (m.expanded) 0f else 180f
        if (animate) {
            holder.v.ivArrow.animate().rotation(target).setDuration(200).start()
            holder.v.tvFoldText.alpha = 0f
            holder.v.tvFoldText.animate().alpha(1f).setDuration(250).start()
            holder.v.linkBox.alpha = 0f
            holder.v.linkBox.animate().alpha(1f).setDuration(250).start()
        } else {
            holder.v.ivArrow.rotation = target
        }
    }

    // ---------- 数学结果 ----------

    private fun bindMath(holder: VH, m: ChatMessage) {
        holder.v.bubbleBox.visibility = View.GONE
        holder.v.foldBox.visibility = View.GONE
        holder.v.mathBox.visibility = View.VISIBLE
        cancelDot(holder)
        holder.v.mathBox.background = ThemeSkin.cardBackground(holder.v.root.context)
        holder.v.tvMath.setTextColor(ThemeManager.textPrimaryColor(holder.v.root.context))
        holder.v.btnLatex.setTextColor(ThemeManager.primaryColor(holder.v.root.context))
        holder.v.tvMath.text = m.content
        holder.v.btnLatex.setOnClickListener { onLatex(m.latex) }
    }

    // ---------- 打字机圆点 ----------

    private fun bindDot(holder: VH, m: ChatMessage) {
        cancelDot(holder)
        // 圆点跟着主题强调色，深色气泡上也看得清
        holder.v.typingDot.backgroundTintList = android.content.res.ColorStateList.valueOf(
            ThemeManager.accentColor(holder.v.root.context))
        if (m.typing) {
            holder.v.typingDot.visibility = View.VISIBLE
            val anim = android.animation.ObjectAnimator.ofFloat(
                holder.v.typingDot, "alpha", 0.15f, 1f).apply {
                duration = 450
                repeatMode = android.animation.ValueAnimator.REVERSE
                repeatCount = android.animation.ValueAnimator.INFINITE
                start()
            }
            dotAnimations[holder] = anim
        } else {
            holder.v.typingDot.visibility = View.GONE
            holder.v.typingDot.alpha = 1f
        }
    }

    private fun cancelDot(holder: VH) {
        dotAnimations.remove(holder)?.cancel()
        holder.v.typingDot.alpha = 1f
    }

    override fun onViewRecycled(holder: VH) {
        super.onViewRecycled(holder)
        cancelDot(holder)
    }

    override fun getItemCount() = visible.size
}
