package com.minillm.trainer

import android.net.Uri
import android.os.Bundle
import android.content.Intent
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.minillm.trainer.databinding.ActivityTrainBinding
import com.minillm.trainer.engine.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.random.Random

class TrainActivity : AppCompatActivity() {

    private lateinit var b: ActivityTrainBinding
    private lateinit var modelFile: File
    private lateinit var meta: ModelMeta
    private var model: Transformer? = null
    private var tokenizer: CharTokenizer? = null
    private var corpusText: String? = null
    private var encoded: IntArray? = null
    private val logBuilder = StringBuilder()

    private val pickCorpus =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) loadCorpus(uri)
        }

    private val createModel =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            if (uri != null) exportModel(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.applyWindow(this)
        b = ActivityTrainBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.root.setupTapToClearFocus()
        // 灵动光效：按压光斑挂在日志面板、模型/语料/训练卡片上 + 进度条粒子汇聚
        if (ThemeManager.isNeon(this)) {
            GlowOverlayView.attach(b.root as android.view.ViewGroup,
                b.logScroll, b.cardModel, b.cardCorpus, b.cardTrain)
            b.progress.visibility = android.view.View.GONE
            b.neonProgress.visibility = android.view.View.VISIBLE
        } else {
            b.progress.visibility = android.view.View.VISIBLE
            b.neonProgress.visibility = android.view.View.GONE
        }
        applyThemeSkin()

        val path = intent.getStringExtra(EXTRA_PATH)
        if (path == null) { finish(); return }
        modelFile = File(path)

        b.toolbar.title = modelFile.nameWithoutExtension
        // 返回只退出页面，不影响后台训练
        b.toolbar.setNavigationOnClickListener { finish() }
        b.btnPickCorpus.setOnClickListener { pickCorpus.launch(arrayOf("text/plain", "*/*")) }
        b.btnTrain.setOnClickListener { startTraining() }
        b.btnStop.setOnClickListener { TrainingManager.requestStop() }
        b.btnExport.setOnClickListener {
            createModel.launch("model_${System.currentTimeMillis()}.mllm")
        }
        b.btnEnterChat.setOnClickListener { enterChat() }

        meta = ModelMeta.load(modelFile)
        b.swFluency.isChecked = meta.fluencyEnabled
        b.swFluency.setOnCheckedChangeListener { _, checked ->
            meta.fluencyEnabled = checked
            ModelMeta.save(modelFile, meta)
        }

        observeManager()
        loadModel()
    }

    override fun onResume() {
        super.onResume()
        // 主题切换后返回训练页时即时重着色
        ThemeManager.applyWindow(this)
        applyThemeSkin()
    }

    /** 训练页三张卡片、日志面板、文字统一跟随当前主题。 */
    private fun applyThemeSkin() {
        b.toolbar.background = ThemeSkin.toolbarBackground(this)
        ThemeManager.applyRootBackground(b.root)
        // 三张卡片统一用当前主题的卡片色
        val cardColor = ThemeManager.cardColor(this)
        b.cardModel.setCardBackgroundColor(cardColor)
        b.cardCorpus.setCardBackgroundColor(cardColor)
        b.cardTrain.setCardBackgroundColor(cardColor)
        val textP = ThemeManager.textPrimaryColor(this)
        val textS = ThemeManager.textSecondaryColor(this)
        b.tvModelInfo.setTextColor(textS)
        b.tvCorpusInfo.setTextColor(textS)
        b.tvTrainStatus.setTextColor(textS)
        b.swFluency.setTextColor(textP)
        b.tvLog.setTextColor(0xFFC9D4FF.toInt())
        b.logScroll.background = ThemeSkin.logBackground(this)
        b.btnTrain.backgroundTintList = android.content.res.ColorStateList.valueOf(
            ThemeManager.primaryColor(this))
        b.btnEnterChat.backgroundTintList = android.content.res.ColorStateList.valueOf(
            ThemeManager.primaryColor(this))
        ThemeSkin.roundButton(b.btnTrain)
        ThemeSkin.roundButton(b.btnEnterChat)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    /** 把毫秒格式化成“x秒”或“x分xx秒”（全程用 Long，避免大数值转 Int 溢出）。 */
    private fun formatDuration(ms: Long): String {
        val totalSec = ms / 1000
        if (totalSec <= 0) return "0秒"
        val m = totalSec / 60
        val s = totalSec % 60
        return if (m > 0) "%d分%02d秒".format(m, s) else "%d秒".format(s)
    }

    private fun renderLog(text: String) {
        b.tvLog.text = text
        b.logScroll.scrollTo(0, b.tvLog.bottom)
    }

    /** 观察全局训练状态与日志，页面与后台始终同步。 */
    private fun observeManager() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    TrainingManager.logs.collect { lines ->
                        renderLog(lines.joinToString("\n"))
                    }
                }
                launch {
                    TrainingManager.state.collect { st ->
                        if (st == null || st.path != modelFile.absolutePath) {
                            updateIdleButtons()
                            return@collect
                        }
                        b.progress.progress = st.progress
                        // 灵动光效进度条同步进度（之前只给系统条赋值，灵动条永远停在 0）
                        b.neonProgress.setProgress(st.progress)
                        if (st.running) {
                            b.tvTrainStatus.text =
                                if (st.step == 0) "正在计算第 1 步（首次初始化，请稍候）…"
                                else "第 ${st.step} / ${st.total} 步 | loss=%.4f | 剩余约 %s".format(
                                    st.loss, formatDuration(st.secs * 1000))
                            b.btnTrain.isEnabled = false
                            b.btnStop.isEnabled = true
                        } else {
                            b.btnTrain.isEnabled = true
                            b.btnStop.isEnabled = false
                            when {
                                st.done -> {
                                    b.tvTrainStatus.text =
                                        "训练结束，最终 loss=%.4f".format(st.loss)
                                    b.btnEnterChat.visibility = android.view.View.VISIBLE
                                }
                                st.error.isNotEmpty() ->
                                    b.tvTrainStatus.text = "训练出错：${st.error}"
                                else -> b.tvTrainStatus.text = "已停止 | 点开始训练可继续"
                            }
                        }
                    }
                }
            }
        }
    }

    private fun updateIdleButtons() {
        b.btnTrain.isEnabled = true
        b.btnStop.isEnabled = false
    }

    private fun loadModel() {
        // 后台正在训练该模型：直接复用管理器里的实例，不重新加载
        if (TrainingManager.isTraining(modelFile)) {
            model = TrainingManager.model
            tokenizer = TrainingManager.tokenizer
            showModelInfo()
            return
        }
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                modelFile.inputStream().use { ModelFile.load(it) }
            }
            model = loaded.model
            tokenizer = loaded.tokenizer
            showModelInfo()
            if (meta.trained) {
                reportTrainedModel()
                b.btnEnterChat.visibility = android.view.View.VISIBLE
            }
        }
    }

    /** 已训练模型进入训练页时，把配置、参数量、最终 loss 输出到日志框。 */
    private fun reportTrainedModel() {
        val m = model ?: return
        val c = m.cfg
        val nParams = m.params.sumOf { it.size }
        val lines = listOf(
            "模型已训练完成",
            "配置：V=%d T=%d L=%d C=%d H=%d 发散=%d".format(
                c.vocabSize, c.blockSize, c.nLayer, c.nEmbd, c.nHead, c.divergence),
            "参数量：$nParams",
            if (meta.finalLoss.isNaN()) "最终 loss：无记录（外部导入模型）"
            else "最终 loss：%.4f".format(meta.finalLoss)
        )
        renderLog(lines.joinToString("\n"))
    }

    /** 点击“进入对话”：标记已访问后跳转，下次从首页可直接进入对话。 */
    private fun enterChat() {
        meta.chatVisited = true
        ModelMeta.save(modelFile, meta)
        val intent = Intent(this, ChatActivity::class.java)
            .putExtra(EXTRA_PATH, modelFile.absolutePath)
        startActivity(intent)
        finish()
    }

    private fun showModelInfo() {
        val m = model ?: return
        val c = m.cfg
        b.tvModelInfo.text = "V=%d  T=%d  L=%d  C=%d  H=%d  发散=%d".format(
            c.vocabSize, c.blockSize, c.nLayer, c.nEmbd, c.nHead, c.divergence)
    }

    private fun loadCorpus(uri: Uri) {
        if (TrainingManager.isTraining(modelFile)) return toast("训练进行中，请先停止")
        val m = model ?: return toast("模型仍在加载")
        val tok = tokenizer ?: return
        lifecycleScope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?.toString(Charsets.UTF_8) ?: error("无法读取文件")
                }
                corpusText = text
                val added = tok.addCharacters(text)
                if (added > 0) {
                    m.resizeVocab(tok.vocabSize, Random(System.currentTimeMillis()))
                    toast("词表新增 $added 个字符，已扩容到 V=${tok.vocabSize}")
                }
                encoded = tok.encode(text)
                b.tvCorpusInfo.text =
                    "语料长度：${text.length} 字符 | 词表：${tok.vocabSize} | 可训练 token：${encoded!!.size}"
                withContext(Dispatchers.IO) {
                    ModelFile.save(m, tok, modelFile.outputStream())
                    ModelMeta.save(modelFile, meta)
                    KnowledgeBase.saveFromText(modelFile, text)
                }
                showModelInfo()
            } catch (e: Exception) {
                toast("语料加载失败：${e.message}")
            }
        }
    }

    private fun startTraining() {
        val m = model ?: return toast("请稍候，模型仍在加载")
        val data = encoded ?: return toast("请先选择语料")
        val steps = b.etSteps.text.toString().toIntOrNull() ?: return toast("步数无效")
        val batchSize = b.etBatch.text.toString().toIntOrNull() ?: return toast("Batch 无效")
        val lr = b.etLr.text.toString().toFloatOrNull() ?: return toast("学习率无效")
        if (data.size <= m.cfg.blockSize + 1) return toast("语料太短，需要比上下文长度更长")
        if (TrainingManager.isRunning) return toast("已有模型正在训练")

        TrainingManager.start(
            applicationContext, modelFile, m, tokenizer!!, data,
            steps, batchSize, lr, b.swFluency.isChecked
        )
    }

    private fun exportModel(uri: Uri) {
        val m = model ?: return toast("没有可导出的模型")
        val tok = tokenizer ?: return toast("缺少 tokenizer")
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use { ModelFile.save(m, tok, it) }
                        ?: error("无法写入文件")
                }
                toast("模型已导出")
            } catch (e: Exception) {
                toast("导出失败：${e.message}")
            }
        }
    }

    companion object {
        const val EXTRA_PATH = "extra_model_path"
    }
}
