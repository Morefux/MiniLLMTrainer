package com.minillm.trainer

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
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

class ChatAdapter(
    allMessages: List<ChatMessage>,
    private val onLatex: (String) -> Unit = {},
    private val onLongClick: (ChatMessage) -> Unit = {}
) : RecyclerView.Adapter<ChatAdapter.VH>() {

    companion object {
        val PAYLOAD_TEXT = "payload_text"
    }

    /** 展示列表：跳过被“显示删除”的消息，原列表引用保留，删除时只改标记。 */
    private val items: List<ChatMessage> = allMessages.filter { !it.deleted }

    private val dotAnimations = HashMap<RecyclerView.ViewHolder, ObjectAnimator>()

    inner class VH(val v: ItemChatBinding) : RecyclerView.ViewHolder(v.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemChatBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val m = items[position]
        when {
            m.isFoldable -> bindFold(holder, m)
            m.isMath -> bindMath(holder, m)
            else -> bindBubble(holder, m)
        }
        // 长按删除（仅隐藏显示，记录保留）
        holder.v.root.setOnLongClickListener { onLongClick(m); true }
    }

    override fun onBindViewHolder(holder: VH, position: Int, payloads: MutableList<Any>) {
        if (payloads.contains(PAYLOAD_TEXT)) {
            val m = items[position]
            holder.v.tvBubble.text = Markdown.render(m.content)
            bindDot(holder, m)
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    // ---------- 普通气泡 ----------

    private fun bindBubble(holder: VH, m: ChatMessage) {
        holder.v.foldBox.visibility = View.GONE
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
                                Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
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
        if (m.typing) {
            holder.v.typingDot.visibility = View.VISIBLE
            val anim = ObjectAnimator.ofFloat(holder.v.typingDot, "alpha", 0.15f, 1f).apply {
                duration = 450
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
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

    override fun getItemCount() = items.size
}
