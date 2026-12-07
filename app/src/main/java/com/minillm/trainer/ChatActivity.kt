package com.minillm.trainer

import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.minillm.trainer.databinding.ActivityChatBinding
import com.minillm.trainer.databinding.DialogTogglesBinding
import com.minillm.trainer.engine.BrainRouter
import com.minillm.trainer.engine.ChatMessage
import com.minillm.trainer.engine.EquationSolver
import com.minillm.trainer.engine.KnowledgeBase
import com.minillm.trainer.engine.Latex
import com.minillm.trainer.engine.MathCalculator
import com.minillm.trainer.engine.ModelFile
import com.minillm.trainer.engine.ModelMeta
import com.minillm.trainer.engine.Transformer
import com.minillm.trainer.engine.WebSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.random.Random

class ChatActivity : AppCompatActivity() {

    private lateinit var b: ActivityChatBinding
    private lateinit var modelFile: File
    private lateinit var meta: ModelMeta
    private var model: Transformer? = null
    private var tokenizer: com.minillm.trainer.engine.CharTokenizer? = null
    private var adapter: ChatAdapter? = null
    // 本地知识库句子（.kb），为空表示该模型没有知识库
    private var kbSentences: ListString = emptyList()
    // 灵动光效粒子覆盖层（删除消息用）
    private var particleOverlay: ParticleOverlayView? = null

    private var generating = false
    @Volatile private var stopRequested = false
    // 是否自动跟随到底部：用户在底部时为 true，手动上滑查看历史后变 false
    @Volatile private var followBottom = true

    // 两个能力总开关（允许使用），具体本次是否调用由路由器决定
    private var webEnabled = false
    private var thinkEnabled = false

    // 通顺度奖惩的生成侧：开启时用重复惩罚抑制复读，关闭时保持原始采样
    private val repPenalty: Float get() = if (meta.fluencyEnabled) 1.2f else 1.0f

    // 单次回复的最大字数：放宽到 1100，够写一篇完整作文/长回答
    private val replyMaxNew = 1100
    // 长回复时把打字机间隔压短，避免 1000 字要等半分钟
    private val typeDelayMs = 12L

    // 导出对话：系统文件选择器，由用户自选保存位置（无需存储权限）
    private val exportChatLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri -
        if (uri != null) {
            lifecycleScope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        contentResolver.openOutputStream(uri)?.use { os -
                            os.bufferedWriter().use { it.write(buildChatExportText()) }
                        }
                    }.isSuccess
                }
                toast(if (ok) "对话已导出" else "导出失败")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.applyWindow(this)
        b = ActivityChatBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.root.setupTapToClearFocus()
        if (ThemeManager.isNeon(this)) {
            particleOverlay = ParticleOverlayView.attach(b.root as android.view.ViewGroup)
        }
        // 主题着色：工具栏、输入框、发送按钮、底部输入栏
        applyThemeSkin()

        val path = intent.getStringExtra(TrainActivity.EXTRA_PATH)
        if (path == null) { finish(); return }
        modelFile = File(path)
        meta = ModelMeta.load(modelFile)
        webEnabled = meta.webEnabled
        thinkEnabled = meta.thinkEnabled

        b.toolbar.title = modelFile.nameWithoutExtension
        b.toolbar.inflateMenu(R.menu.chat_menu)
        b.toolbar.setNavigationOnClickListener { finish() }
        b.toolbar.setOnMenuItemClickListener { item - onMenuItem(item) }

        b.recycler.layoutManager = LinearLayoutManager(this)
        b.recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                val lm = rv.layoutManager as LinearLayoutManager
                val lastVisible = lm.findLastVisibleItemPosition()
                if (lastVisible != lm.itemCount - 1) {
                    followBottom = false
                    return
                }
                val lastView = lm.findViewByPosition(lm.itemCount - 1)
                val bottomEdge = rv.height - rv.paddingBottom
                followBottom = lastView == null || lastView.bottom = bottomEdge + 12
            }
        })
        // 禁用系统自动恢复草稿，避免 Activity 重建后旧输入拼接到新内容前面
        b.etMessage.isSaveEnabled = false
        b.btnSend.setOnClickListener {
            if (generating) stopRequested = true else onSend()
        }

        ensureAdapter()
        scrollToEnd()
        loadModel()
        lifecycleScope.launch(Dispatchers.IO) {
            kbSentences = KnowledgeBase.loadSentences(modelFile)
        }
    }

    /** 保存当前 meta（含开关与消息）。 */
    private fun saveMeta() = ModelMeta.save(modelFile, meta)

    private fun onMenuItem(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_edit - {
            val intent = Intent(this, TrainActivity::class.java)
                .putExtra(TrainActivity.EXTRA_PATH, modelFile.absolutePath)
            startActivity(intent)
            finish()
            true
        }
        R.id.action_toggles - {
            showTogglesDialog()
            true
        }
        R.id.action_export_chat - {
            exportChatLauncher.launch(modelFile.nameWithoutExtension + "_对话.txt")
            true
        }
        else - false
    }

    /** 能力开关面板：两个开关可连续切换，点外部或“完成”关闭，不再每点一次就收起菜单。 */
    private fun showTogglesDialog() {
        val panel = DialogTogglesBinding.inflate(layoutInflater)
        panel.swWeb.isChecked = webEnabled
        panel.swThink.isChecked = thinkEnabled
        // 灵动光效：弹窗面板按压光斑
        if (ThemeManager.isNeon(this)) {
            val root = b.root as android.view.ViewGroup
            val overlay = GlowOverlayView(root.context)
            overlay.layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT)
            overlay.elevation = 12f
            root.addView(overlay)
            GlowOverlayView.bindPanel(overlay, panel.root)
            // 弹窗关闭后移除覆盖层
            val dialog = AlertDialog.Builder(this)
                .setTitle("能力开关")
                .setView(panel.root)
                .setPositiveButton("完成", null)
                .show()
            dialog.setOnDismissListener { root.removeView(overlay) }
            // 恢复开关监听
            panel.swWeb.setOnCheckedChangeListener { _, checked -
                webEnabled = checked
                meta.webEnabled = checked
                saveMeta()
            }
            panel.swThink.setOnCheckedChangeListener { _, checked -
                thinkEnabled = checked
                meta.thinkEnabled = checked
                saveMeta()
            }
            return
        }
        panel.swWeb.setOnCheckedChangeListener { _, checked -
            webEnabled = checked
            meta.webEnabled = checked
            saveMeta()
        }
        panel.swThink.setOnCheckedChangeListener { _, checked -
            thinkEnabled = checked
            meta.thinkEnabled = checked
            saveMeta()
        }
        AlertDialog.Builder(this)
            .setTitle("能力开关")
            .setView(panel.root)
            .setPositiveButton("完成", null)
            .show()
    }

    private fun buildChatExportText(): String {
        val sb = StringBuilder()
        sb.append("模型：").append(modelFile.nameWithoutExtension).append("\n\n")
        for (m in meta.messages) {
            val label = when (m.role) {
                "user" - "我"
                "assistant" - "模型"
                "math" - "数学"
                "think" - "深度思考"
                "web" - "网络资料"
                "system" - "系统"
                else - m.role
            }
            sb.append(label).append("：").append(m.content)
            if (m.latex.isNotEmpty()) sb.append("\n[LaTeX] ").append(m.latex)
            sb.append("\n\n")
        }
        return sb.toString()
    }

    private fun ensureAdapter() {
        if (adapter == null) {
            adapter = ChatAdapter(meta.messages,
                onLatex = { latex - if (latex.isNotEmpty()) LatexRenderDialog(this, latex).show() },
                onLongClick = { msg - confirmDeleteMessage(msg) })
            b.recycler.adapter = adapter
        }
    }

    /** 把当前主题应用到对话页：工具栏、输入栏、输入框、发送按钮、底部输入栏。 */
    private fun applyThemeSkin() {
        b.toolbar.setBackgroundColor(ThemeManager.primaryColor(this))
        b.etMessage.background = ThemeSkin.inputBackground(this)
        b.etMessage.setTextColor(ThemeManager.textPrimaryColor(this))
        b.etMessage.setHintTextColor(ThemeManager.textSecondaryColor(this))
        b.btnSend.background = ThemeSkin.sendBackground(this)
        // 底部输入栏容器随主题
        val inputBar = b.etMessage.parent as android.view.View
        inputBar.setBackgroundColor(ThemeManager.cardColor(this))
    }

    /** 长按删除：仅隐藏显示，记录保留（deleted 标记持久化到 .meta）。 */
    private fun confirmDeleteMessage(msg: ChatMessage) {
        AlertDialog.Builder(this)
            .setTitle("删除这条消息")
            .setMessage("只从显示中删除，记录仍保留，用于导出和模型历史。确定删除吗？")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ - deleteMessage(msg) }
            .show()
    }

    private fun deleteMessage(msg: ChatMessage) {
        msg.deleted = true
        // 灵动光效：在消息位置附近做粒子飘散
        if (ThemeManager.isNeon(this)) {
            val color = if (msg.isUser) 0xFF7C4DFF.toInt() else 0xFF00E5FF.toInt()
            particleOverlay?.burst(b.recycler.width / 2f, b.recycler.height / 2f,
                count = 60, directionDeg = -20f, color = color)
        }
        // 重建列表，跳过被删除项
        adapter = null
        ensureAdapter()
        scrollToEnd()
        lifecycleScope.launch(Dispatchers.IO) { ModelMeta.save(modelFile, meta) }
    }

    private fun scrollToEnd() {
        if (meta.messages.isEmpty()) return
        b.recycler.scrollToPosition(meta.messages.size - 1)
        // scrollToPosition 只保证 item 可见，post 后再把最后一条底部对齐到屏幕底部
        b.recycler.post {
            val lm = b.recycler.layoutManager as? LinearLayoutManager ?: return@post
            val v = lm.findViewByPosition(meta.messages.size - 1) ?: return@post
            val gap = v.bottom - (b.recycler.height - b.recycler.paddingBottom)
            if (gap  0) b.recycler.scrollBy(0, gap)
        }
    }

    /** 流式输出时调用：用户在底部才跟随，手动上滑看历史时不打断。 */
    private fun followScroll() {
        if (followBottom) scrollToEnd()
    }

    private fun loadModel() {
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                modelFile.inputStream().use { ModelFile.load(it) }
            }
            model = loaded.model
            tokenizer = loaded.tokenizer
        }
    }

    private fun onSend() {
        val text = b.etMessage.text.toString().trim()
        if (text.isEmpty()) return
        // 用户主动发送：强制跟随到底部
        followBottom = true

        // 井号续写：接着上一条助手回复的结尾继续写，适合续写故事
        if (text == "#") {
            continueStory()
            return
        }

        // 含 LaTeX 特征（反斜杠命令或花括号）时先转成普通可计算表达式；用户气泡仍显示原文
        val input = if (text.contains('\\') || text.contains('{'))
            runCatching { Latex.toPlain(text) }.getOrDefault(text) else text

        // 纯算术计算：不依赖模型，空白/未训练模型也能直接算出答案
        val mathAnswer = MathCalculator.tryCalculate(input)
        if (mathAnswer != null) {
            answerMathDirectly(text, mathAnswer)
            return
        }

        // 方程求解：一元一次、二元一次、分式方程，同样不依赖模型
        val equation = EquationSolver.solve(input)
        if (equation != null) {
            answerEquation(text, equation)
            return
        }

        // 本地知识库：检索到相关内容就直接返回通顺原文，不依赖模型好坏
        if (kbSentences.isNotEmpty()) {
            // 放宽阈值，让更多问题优先走可靠的知识库而不是模型随机生成
            val hits = KnowledgeBase.search(kbSentences, input, minScore = 0.12)
            if (hits.isNotEmpty()) {
                answerFromKnowledge(text, hits)
                return
            }
        }

        // 纯符号等无意义输入不喂给模型，避免硬吐语料片段
        if (input.none { it.isLetterOrDigit() }) {
            answerDirect(text, "我没太看懂，可以把想问的内容用文字描述出来吗？")
            return
        }

        val m = model
        if (m == null) { Toast.makeText(this, "模型仍在加载…", Toast.LENGTH_SHORT).show(); return }
        tokenizer ?: return

        // 用户消息
        meta.messages.add(ChatMessage("user", text))
        b.etMessage.clearInput()
        ensureAdapter()
        adapter?.notifyItemInserted(meta.messages.size - 1)

        generating = true
        stopRequested = false
        b.btnSend.setImageResource(R.drawable.ic_pause)

        // 只有开启了联网或思考时才做智能判断；两个都关则直接回答，不显示任何判断提示
        val decision = if (webEnabled || thinkEnabled) {
            BrainRouter.decide(text, webEnabled, thinkEnabled)
        } else {
            BrainRouter.Decision(useWeb = false, useThink = false, reason = "")
        }

        lifecycleScope.launch {
            var thinking = ""

            // 1. 深度思考（可折叠卡片，默认展开）
            if (decision.useThink) {
                val thinkPos = addFold("think", "深度思考中…")
                thinking = withContext(Dispatchers.Default) { runThinking(text) }
                updateMessage(thinkPos, thinking.ifEmpty { "（思考被中止）" })
            }

            // 1.5 没开深度思考但属于推理类问题：后台静默跑一轮轻量推理，不显示卡片
            if (!decision.useThink  !decision.useWeb  BrainRouter.needsReasoning(text)) {
                thinking = withContext(Dispatchers.Default) { runInnerThinking(text) }
            }

            // 2. 联网搜索（可结合思考，可折叠卡片）
            var webSummary = ""
            if (decision.useWeb) {
                val webPos = addFold("web", "正在联网搜索…")
                val (brief, summary, sources) = withContext(Dispatchers.IO) {
                    buildWebContext(text)
                }
                webSummary = summary
                meta.messages[webPos].sources.clear()
                meta.messages[webPos].sources.addAll(sources)
                updateMessage(webPos, brief.ifEmpty { "联网搜索失败，改用本地回答" })
            }

            // 3. 最终回答
            val replyPos = meta.messages.size
            meta.messages.add(ChatMessage("assistant", "", typing = true))
            adapter?.notifyItemInserted(replyPos)
            scrollToEnd()
            if (webSummary.isNotEmpty()) {
                // 联网总结：直接逐字展示抽取结果，不经过模型
                streamFixedReply(webSummary, replyPos)
            } else {
                streamReply(composeFinal(text, thinking), text, replyPos)
            }
        }
    }

    /**
     * 井号续写：以上一条助手回复的结尾为种子，让模型自由往下写，不做问答式 prompt。
     * 不显示用户气泡，直接新增一条助手消息，适合续写故事。
     */
    private fun continueStory() {
        val m = model
        val tok = tokenizer
        if (m == null || tok == null) { toast("模型仍在加载…"); return }

        val last = meta.messages.lastOrNull {
            it.role == "assistant"  it.content.isNotBlank()
        }
        if (last == null) {
            toast("还没有可续写的内容，先让模型输出一段吧")
            return
        }

        b.etMessage.clearInput()
        followBottom = true

        val maxNew = replyMaxNew
        val seedBudget = (m.cfg.blockSize - 24).coerceAtLeast(16)
        val seedText = last.content.takeLast(seedBudget)

        generating = true
        stopRequested = false
        b.btnSend.setImageResource(R.drawable.ic_pause)

        val pos = meta.messages.size
        meta.messages.add(ChatMessage("assistant", "", typing = true))
        ensureAdapter()
        adapter?.notifyItemInserted(pos)
        scrollToEnd()

        streamContinuation(seedText, maxNew, pos)
    }

    /** 续写的流式生成：温度稍高保留创意，不按换行截断，不做问答质量校验。 */
    private fun streamContinuation(seedText: String, maxNew: Int, pos: Int) {
        val m = model ?: return
        val tok = tokenizer ?: return

        val channel = ChannelInt(capacity = Channel.UNLIMITED)
        val producer = lifecycleScope.launch(Dispatchers.Default) {
            m.generateStream(
                tok.encode(seedText), maxNew, 0.85f,
                Random(System.currentTimeMillis()),
                repPenalty
            ) { id, _ -
                if (stopRequested) false else { channel.trySend(id); true }
            }
            channel.close()
        }

        lifecycleScope.launch {
            val sb = StringBuilder()
            for (id in channel) {
                val ch = tok.decode(intArrayOf(id))
                sb.append(ch)
                // 串到语料结构标记时截断，不把标记显示出来
                val hitMark = metaMarks.firstOrNull { sb.endsWith(it) }
                if (hitMark != null) {
                    sb.delete(sb.length - hitMark.length, sb.length)
                    stopRequested = true
                    break
                }
                meta.messages[pos].content = sb.toString()
                adapter?.notifyItemChanged(pos, ChatAdapter.PAYLOAD_TEXT)
                followScroll()
                delay(typeDelayMs)
            }
            producer.join()

            meta.messages[pos].content = sb.toString().trim()
            meta.messages[pos].typing = false
            adapter?.notifyItemChanged(pos)
            withContext(Dispatchers.IO) { ModelMeta.save(modelFile, meta) }

            generating = false
            stopRequested = false
            b.btnSend.setImageResource(R.drawable.ic_send)
            scrollToEnd()
        }
    }

    /** 直接用内置计算器回答：用户算式在右、答案在左，并保存记录。 */
    private fun answerMathDirectly(question: String, answer: String) {
        meta.messages.add(ChatMessage("user", question))
        b.etMessage.clearInput()
        ensureAdapter()
        adapter?.notifyItemInserted(meta.messages.size - 1)

        val pos = meta.messages.size
        meta.messages.add(ChatMessage("assistant", answer))
        adapter?.notifyItemInserted(pos)
        scrollToEnd()
        lifecycleScope.launch(Dispatchers.IO) { ModelMeta.save(modelFile, meta) }
    }

    /** 方程答案：以数学消息保存（含可读文本与 LaTeX 源码）。 */
    private fun answerEquation(question: String, r: EquationSolver.Result) {
        meta.messages.add(ChatMessage("user", question))
        b.etMessage.clearInput()
        ensureAdapter()
        adapter?.notifyItemInserted(meta.messages.size - 1)

        val pos = meta.messages.size
        meta.messages.add(ChatMessage("math", r.plain, latex = r.latex))
        adapter?.notifyItemInserted(pos)
        scrollToEnd()
        lifecycleScope.launch(Dispatchers.IO) { ModelMeta.save(modelFile, meta) }
    }

    /** 知识库答案：把检索到的通顺原文拼接后作为普通回复。 */
    private fun answerFromKnowledge(question: String, hits: ListString) {
        meta.messages.add(ChatMessage("user", question))
        b.etMessage.clearInput()
        ensureAdapter()
        adapter?.notifyItemInserted(meta.messages.size - 1)

        val pos = meta.messages.size
        meta.messages.add(ChatMessage("assistant", hits.joinToString("")))
        adapter?.notifyItemInserted(pos)
        scrollToEnd()
        lifecycleScope.launch(Dispatchers.IO) { ModelMeta.save(modelFile, meta) }
    }

    /** 不经过模型的直接回复（如无意义输入的礼貌提示）。 */
    private fun answerDirect(question: String, reply: String) {
        meta.messages.add(ChatMessage("user", question))
        b.etMessage.clearInput()
        ensureAdapter()
        adapter?.notifyItemInserted(meta.messages.size - 1)

        val pos = meta.messages.size
        meta.messages.add(ChatMessage("assistant", reply))
        adapter?.notifyItemInserted(pos)
        scrollToEnd()
        lifecycleScope.launch(Dispatchers.IO) { ModelMeta.save(modelFile, meta) }
    }

    /** 多步思考：迭代生成，每轮以上一轮末尾延续，可被暂停中止。 */
    private fun runThinking(question: String): String {
        val m = model ?: return ""
        val tok = tokenizer ?: return ""
        val full = StringBuilder()
        var seed = "问题：$question\n思考："
        repeat(4) { round -
            val ids = ArrayListInt()
            m.generateStream(
                tok.encode(seed), 64, 0.9f,
                Random(System.currentTimeMillis()),
                repPenalty
            ) { id, _ -
                if (stopRequested) false else { ids.add(id); true }
            }
            full.append(tok.decode(ids.toIntArray()))
            seed = "思考：" + full.toString().takeLast(40)
            if (stopRequested) return full.toString().replace(Regex("\\s+"), " ")
        }
        return full.toString().replace(Regex("\\s+"), " ").take(400)
    }

    /**
     * 静默内部推理：用户没开深度思考卡片时，对推理类问题在后台跑 2 轮短思考，
     * 结果只注入最终回答的 prompt，不单独展示，控制额外耗时。
     */
    private fun runInnerThinking(question: String): String {
        val m = model ?: return ""
        val tok = tokenizer ?: return ""
        val full = StringBuilder()
        var seed = "问题：$question\n思考："
        repeat(2) {
            val ids = ArrayListInt()
            m.generateStream(
                tok.encode(seed), 48, 0.7f,
                Random(System.currentTimeMillis()),
                repPenalty
            ) { id, _ -
                if (stopRequested) false else { ids.add(id); true }
            }
            full.append(tok.decode(ids.toIntArray()))
            seed = "思考：" + full.toString().takeLast(36)
            if (stopRequested) return ""
        }
        return full.toString().replace(Regex("\\s+"), " ").take(200)
    }

    /** 搜索并逐个点开链接抓取正文，返回（简报, 总结, 来源链接）。 */
    private fun buildWebContext(
        question: String
    ): TripleString, String, ListPairString, String {
        val results = WebSearch.search(question, 5)
        if (results.isEmpty()) return Triple("", "", emptyList())

        val top = results.take(3)
        val sources = top.map { it.title to it.url }

        // 逐个点开链接抓正文（每页 4000 字符），失败的页面跳过
        val bodySb = StringBuilder()
        var fetched = 0
        for (r in top) {
            val body = WebSearch.fetchText(r.url, 4000)
            if (body.isNotEmpty()) {
                bodySb.append(body).append('\n')
                fetched++
            }
        }

        // 总结以网页正文为主；一个页面都没抓到时才回退到搜索摘要
        val summary = if (fetched  0) {
            WebSearch.summarize(question, bodySb.toString(), emptyList(), topK = 6)
                .ifEmpty {
                    WebSearch.summarize(
                        question, bodySb.toString(), results.map { it.snippet }, topK = 6)
                }
        } else {
            WebSearch.summarize(
                question, "", results.map { it.snippet }, topK = 5)
        }
        return Triple("", summary, sources)
    }

    /** 组装本地模型回答的 prompt（思考内容在预算内附在前面）。 */
    private fun composeFinal(question: String, thinking: String): String {
        val sb = StringBuilder()
        if (thinking.isNotEmpty()) {
            val budget = (model!!.cfg.blockSize - question.length - 10).coerceAtLeast(0)
            if (budget  0) sb.append("思考：").append(thinking.takeLast(budget)).append('\n')
        }
        sb.append("问题：").append(question).append('\n').append("回答：")
        return sb.toString()
    }

    /** 插入一条可折叠卡片（think/web），默认展开。 */
    private fun addFold(role: String, placeholder: String): Int {
        val pos = meta.messages.size
        meta.messages.add(ChatMessage(role, placeholder, expanded = true))
        adapter?.notifyItemInserted(pos)
        scrollToEnd()
        return pos
    }

    private fun updateMessage(pos: Int, content: String) {
        meta.messages[pos].content = content
        adapter?.notifyItemChanged(pos)
        scrollToEnd()
    }

    /** 语料中的结构标记，生成时一旦出现说明模型串到了别的问答对，立即停止。 */
    private val metaMarks = listOf("问题：", "回答：", "资料：", "思考：")

    /** 回答质量校验：空、复读问题、吐出一个问句，都视为不合格。 */
    private fun isBadAnswer(answer: String, question: String): Boolean {
        val a = answer.trim()
        if (a.isEmpty()) return true
        if (a.endsWith("？") || a.endsWith("?")) return true
        val qSet = question.toSet()
        if (qSet.isNotEmpty()) {
            val overlap = a.count { it in qSet }.toDouble() / a.length
            if (overlap  0.85  a.length = question.length + 2) return true
        }
        return false
    }

    /** 后台静默生成（用于质量不合格时贪心重试），按换行/标记截断。 */
    private fun silentGenerate(promptText: String, temperature: Float): String {
        val m = model ?: return ""
        val tok = tokenizer ?: return ""
        val ids = m.generate(
            tok.encode(promptText), replyMaxNew, temperature,
            Random(System.currentTimeMillis()), repPenalty
        )
        val sb = StringBuilder()
        for (id in ids) {
            val ch = tok.decode(intArrayOf(id))
            // 连续两个换行视为本篇结束，单换行允许（长回答可以分段）
            if (ch == "\n"  sb.endsWith("\n")) break
            sb.append(ch)
            if (metaMarks.any { sb.endsWith(it) }) {
                sb.delete(sb.length - 2, sb.length)
                break
            }
        }
        return sb.toString().trim()
    }

    /** 确定文本的打字机展示（联网总结等不经过模型的回复）。 */
    private fun streamFixedReply(fixedText: String, replyPos: Int) {
        lifecycleScope.launch {
            val sb = StringBuilder()
            for (ch in fixedText) {
                if (stopRequested) break
                sb.append(ch)
                meta.messages[replyPos].content = sb.toString()
                adapter?.notifyItemChanged(replyPos, ChatAdapter.PAYLOAD_TEXT)
                followScroll()
                delay(typeDelayMs)
            }
            meta.messages[replyPos].content = fixedText
            meta.messages[replyPos].typing = false
            adapter?.notifyItemChanged(replyPos)
            withContext(Dispatchers.IO) { ModelMeta.save(modelFile, meta) }

            generating = false
            stopRequested = false
            b.btnSend.setImageResource(R.drawable.ic_send)
            scrollToEnd()
        }
    }

    /** 用给定 prompt 跑打字机生成，结果写入 replyPos。 */
    private fun streamReply(promptText: String, question: String, replyPos: Int) {
        val m = model ?: return
        val tok = tokenizer ?: return

        val channel = ChannelInt(capacity = Channel.UNLIMITED)
        val producer = lifecycleScope.launch(Dispatchers.Default) {
            // 问答场景用低温度，输出更稳定，减少随机乱吐语料
            m.generateStream(
                tok.encode(promptText), replyMaxNew, 0.3f,
                Random(System.currentTimeMillis()),
                repPenalty
            ) { id, _ -
                if (stopRequested) false else { channel.trySend(id); true }
            }
            channel.close()
        }

        lifecycleScope.launch {
            val sb = StringBuilder()
            for (id in channel) {
                val ch = tok.decode(intArrayOf(id))
                // 不再见到换行就停：允许分段的长回答（作文、长解释），
                // 只在连续两个换行（段间空行，等于走出了本篇）或结构标记时收尾。
                if (ch == "\n"  sb.endsWith("\n")) { stopRequested = true; break }
                sb.append(ch)
                // 串到语料结构标记时截断，不把标记显示出来
                val hitMark = metaMarks.firstOrNull { sb.endsWith(it) }
                if (hitMark != null) {
                    sb.delete(sb.length - hitMark.length, sb.length)
                    stopRequested = true
                    break
                }
                meta.messages[replyPos].content = sb.toString()
                adapter?.notifyItemChanged(replyPos, ChatAdapter.PAYLOAD_TEXT)
                followScroll()
                delay(typeDelayMs)
            }
            producer.join()

            var finalText = sb.toString().trim()
            // 质量不合格：用贪心（温度 0）静默重试一次
            if (isBadAnswer(finalText, question)  !stopRequested) {
                meta.messages[replyPos].content = "正在换一种方式回答…"
                finalText = withContext(Dispatchers.Default) { silentGenerate(promptText, 0f) }
            }
            // 仍然不合格：明确告知，而不是硬塞语料片段
            if (isBadAnswer(finalText, question)) {
                finalText = "这个问题我还没学会，可以换个问法，或在训练语料里补充相关内容。"
            }
            meta.messages[replyPos].content = finalText
            meta.messages[replyPos].typing = false
            adapter?.notifyItemChanged(replyPos)
            withContext(Dispatchers.IO) { ModelMeta.save(modelFile, meta) }

            generating = false
            stopRequested = false
            b.btnSend.setImageResource(R.drawable.ic_send)
            scrollToEnd()
        }
    }

    private fun toast(msg: String) =
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    /** 彻底清空输入：同时清输入法组字文本，避免旧字符被重新拼回。 */
    private fun android.widget.EditText.clearInput() {
        clearComposingText()
        setText("")
    }

    /** 不保存任何视图层级状态，彻底杜绝 Activity 重建后旧输入被恢复。 */
    override fun onSaveInstanceState(outState: Bundle) {
        // 故意不调用 super
    }
}
