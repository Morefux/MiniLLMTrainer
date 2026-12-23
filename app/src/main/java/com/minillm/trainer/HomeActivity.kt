package com.minillm.trainer

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.minillm.trainer.databinding.ActivityHomeBinding
import com.minillm.trainer.databinding.DialogNewBlankBinding
import com.minillm.trainer.engine.ModelEntry
import com.minillm.trainer.engine.ModelMeta
import com.minillm.trainer.engine.ModelRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class HomeActivity : AppCompatActivity() {

    private lateinit var b: ActivityHomeBinding
    private lateinit var repo: ModelRepository
    private lateinit var adapter: ModelAdapter
    private var pendingImportUri: Uri? = null

    private lateinit var hamburger: HamburgerView
    private var drawerWidth = 0
    private var drawerOpen = false

    // 灵动光效粒子覆盖层（删除模型用）
    private var particleOverlay: ParticleOverlayView? = null

    private val pickImport =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) askImportName(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.applyWindow(this)
        b = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(b.root)
        repo = ModelRepository(this)
        if (ThemeManager.isNeon(this)) {
            particleOverlay = ParticleOverlayView.attach(b.root as android.view.ViewGroup)
            // 按压光斑：模型列表、侧边栏四个入口都响应
            GlowOverlayView.attach(b.root as android.view.ViewGroup,
                b.recycler,
                b.drawer.btnCheckUpdate, b.drawer.btnChangelog,
                b.drawer.btnSettings, b.drawer.btnHelp)
        }

        setupHamburger()
        setupDrawer()

        adapter = ModelAdapter(emptyList(),
            onClick = { openModel(it) },
            onLongClick = { showModelActions(it) },
            onEnterChat = { enterChatFromHome(it) }
        )
        b.recycler.layoutManager = LinearLayoutManager(this)
        // 只保留位移/淡出动画，关掉交叉淡入，删除后下方模型平滑上挤不闪
        b.recycler.itemAnimator = androidx.recyclerview.widget.DefaultItemAnimator().apply {
            supportsChangeAnimations = false
            addDuration = 240
            removeDuration = 240
            moveDuration = 240
        }
        b.recycler.adapter = adapter

        b.btnNew.setOnClickListener { showNewChoices() }

        // 后台训练状态实时同步到列表圆环
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                TrainingManager.state.collect { st ->
                    if (st != null && st.running) adapter.updateTraining(st.path, st.progress)
                    else adapter.updateTraining(null, 0)
                }
            }
        }

        // 启动时静默检查更新：有新版本且未被忽略才弹窗
        silentCheckUpdate()
    }

    override fun onResume() {
        super.onResume()
        // 主题切换后返回首页时即时重着色
        ThemeManager.applyWindow(this)
        applyThemeSkin()
        refresh()
    }

    /** 首页控件统一跟随当前主题配色。 */
    private fun applyThemeSkin() {
        b.toolbar.background = ThemeSkin.toolbarBackground(this)
        ThemeManager.applyRootBackground(b.root)
        b.tvEmpty.setTextColor(ThemeManager.textSecondaryColor(this))
        // 空状态上方垫一枚淡淡的应用图标，别只是一段灰字
        val logo = getDrawable(R.drawable.ic_logo)?.mutate()
        logo?.setTintList(android.content.res.ColorStateList.valueOf(
            (ThemeManager.primaryColor(this) and 0x00FFFFFF) or 0x33000000))
        b.tvEmpty.setCompoundDrawablesWithIntrinsicBounds(null, logo, null, null)
        b.tvEmpty.compoundDrawablePadding = (18 * resources.displayMetrics.density).toInt()
        b.btnNew.backgroundTintList = android.content.res.ColorStateList.valueOf(
            ThemeManager.primaryColor(this))
        ThemeSkin.roundButton(b.btnNew)
        // “我的模型”标题：液态玻璃下垫一层磨砂小胶囊，别让文字直接贴在渐变上显得突兀
        val pill = ThemeSkin.sectionPill(this)
        if (pill != null) {
            b.tvSectionTitle.background = pill
            val d = resources.displayMetrics.density
            b.tvSectionTitle.setPadding((12 * d).toInt(), (6 * d).toInt(),
                (12 * d).toInt(), (6 * d).toInt())
            b.tvSectionTitle.setTextColor(ThemeManager.textPrimaryColor(this))
        } else {
            b.tvSectionTitle.background = null
            b.tvSectionTitle.setTextColor(ThemeManager.textPrimaryColor(this))
        }
        // 侧边栏抽屉底色与条目文字
        b.drawer.root.setBackgroundColor(
            if (ThemeManager.isGlass(this)) 0xF2F7FCFF.toInt()
            else ThemeManager.cardColor(this))
        val textP = ThemeManager.textPrimaryColor(this)
        b.drawer.tvDrawerTitle.setTextColor(textP)
        b.drawer.btnCheckUpdate.getChildAt(2).let {
            (it as? android.widget.TextView)?.setTextColor(textP)
        }
        b.drawer.btnChangelog.getChildAt(2).let {
            (it as? android.widget.TextView)?.setTextColor(textP)
        }
        b.drawer.btnSettings.getChildAt(2).let {
            (it as? android.widget.TextView)?.setTextColor(textP)
        }
        b.drawer.btnHelp.getChildAt(2).let {
            (it as? android.widget.TextView)?.setTextColor(textP)
        }
    }

    // ---------- 汉堡按钮 ----------

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()

    private fun setupHamburger() {
        // 汉堡已在布局里固定到左上角；标题让到它右侧
        b.toolbar.setContentInsetsAbsolute(0, b.toolbar.contentInsetRight)
        b.toolbar.titleMarginStart = 52.dp()
        hamburger = b.hamburger
        hamburger.setOnClickListener {
            if (drawerOpen) closeDrawer() else openDrawer()
        }
    }

    // ---------- 侧边栏 ----------

    private fun setupDrawer() {
        drawerWidth = (resources.displayMetrics.widthPixels * 0.78).toInt()
        b.drawer.root.layoutParams.width = drawerWidth
        b.drawer.root.translationX = -drawerWidth.toFloat()
        b.scrim.alpha = 0f
        b.scrim.setOnClickListener { closeDrawer() }

        b.drawer.btnCheckUpdate.setOnClickListener { onCheckUpdate() }
        b.drawer.btnChangelog.setOnClickListener {
            closeDrawer()
            startActivity(Intent(this, ChangelogActivity::class.java))
        }
        b.drawer.btnSettings.setOnClickListener {
            closeDrawer()
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        b.drawer.btnHelp.setOnClickListener {
            closeDrawer()
            startActivity(Intent(this, HelpActivity::class.java))
        }
        // 条目初始隐藏
        drawerItems().forEach { it.alpha = 0f }
    }

    private fun drawerItems(): List<View> =
        listOf(b.drawer.btnCheckUpdate, b.drawer.btnChangelog, b.drawer.btnSettings, b.drawer.btnHelp)

    private fun openDrawer() {
        if (drawerOpen) return
        drawerOpen = true

        b.scrim.visibility = View.VISIBLE
        b.scrim.animate().alpha(1f).setDuration(300).start()

        b.drawer.root.visibility = View.VISIBLE
        b.drawer.root.animate()
            .translationX(0f)
            .setDuration(300)
            .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
            .start()

        val itemDur = 360L
        val dx = 48.dp().toFloat()
        drawerItems().forEachIndexed { i, v ->
            v.alpha = 0f
            v.translationX = -dx   // 从左侧开始，横向往右滑入
            v.animate()
                .alpha(1f).translationX(0f)
                .setStartDelay(i * (itemDur / 3))   // 第一个弹 1/3 时弹第二个
                .setDuration(itemDur)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .start()
        }
        hamburger.open()
    }

    private fun closeDrawer() {
        if (!drawerOpen) return
        drawerOpen = false

        b.scrim.animate().alpha(0f).setDuration(300)
            .withEndAction { b.scrim.visibility = View.GONE }.start()
        b.drawer.root.animate()
            .translationX(-drawerWidth.toFloat())
            .setDuration(300)
            .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
            .withEndAction { b.drawer.root.visibility = View.INVISIBLE }
            .start()
        drawerItems().forEach { v ->
            v.animate().alpha(0f).setDuration(160).start()
        }
        hamburger.close()
    }

    // ---------- 检查更新 ----------

    private fun toast(msg: String) =
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun silentCheckUpdate() {
        lifecycleScope.launch(Dispatchers.IO) {
            val rel = UpdateChecker.fetchLatestRelease() ?: return@launch
            if (rel.versionCode > BuildConfig.VERSION_CODE
                && rel.versionCode != UpdatePrefs.ignoredCode(this@HomeActivity)
            ) {
                withContext(Dispatchers.Main) { showUpdateDialog(rel) }
            }
        }
    }

    private fun onCheckUpdate() {
        closeDrawer()
        toast("正在检查更新…")
        lifecycleScope.launch(Dispatchers.IO) {
            val rel = UpdateChecker.fetchLatestRelease()
            withContext(Dispatchers.Main) {
                when {
                    rel == null -> toast("检查失败，请检查网络后重试")
                    rel.versionCode <= BuildConfig.VERSION_CODE -> toast("已是最新版本")
                    else -> {
                        toast("发现新版本")
                        showUpdateDialog(rel)
                    }
                }
            }
        }
    }

    private fun showUpdateDialog(rel: ReleaseInfo) {
        val message = rel.notes.ifEmpty { "新版本 ${rel.versionName}，建议立即更新。" }
        val dialog = AlertDialog.Builder(this)
            .setTitle("发现新版本")
            .setMessage(message)
            .setPositiveButton("立即更新", null)
            .setNegativeButton("取消", null)
            .setCancelable(false)
            .showGlow()

        val positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        val negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)

        positive.setOnClickListener { startDownload(rel, dialog) }
        negative.setOnClickListener {
            // 取消 = 忽略此版本
            UpdatePrefs.ignore(this, rel.versionCode)
            dialog.dismiss()
        }
    }

    private fun startDownload(rel: ReleaseInfo, dialog: AlertDialog) {
        val positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        positive.isEnabled = false
        positive.text = "立即更新（0%）"

        lifecycleScope.launch(Dispatchers.IO) {
            val dir = File(cacheDir, "updates").apply { mkdirs() }
            val apkFile = File(dir, "minillm_${rel.versionCode}.apk")
            val result = UpdateChecker.downloadApk(apkFile, rel.apkUrl) { p ->
                lifecycleScope.launch(Dispatchers.Main) {
                    positive.text = "立即更新（$p%）"
                }
            }
            withContext(Dispatchers.Main) {
                if (result == null) {
                    positive.isEnabled = true
                    positive.text = "立即更新"
                    toast("下载失败，请重试")
                } else {
                    positive.text = "正在打开安装…"
                    dialog.dismiss()
                    installApk(result)
                }
            }
        }
    }

    private fun installApk(file: File) {
        val uri = FileProvider.getUriForFile(
            this, "${packageName}.fileprovider", file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    // ---------- 原有功能 ----------

    private fun refresh() {
        val entries = repo.list()
        adapter.submit(entries)
        b.tvEmpty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        b.recycler.visibility = if (entries.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun showNewChoices() {
        AlertDialog.Builder(this)
            .setTitle("新建")
            .setItems(arrayOf("新建空白", "导入模型")) { _, which ->
                if (which == 0) showBlankDialog() else pickImport.launch(arrayOf("*/*"))
            }
            .showGlow()
    }

    private fun showBlankDialog() {
        val binding = DialogNewBlankBinding.inflate(layoutInflater)
        binding.etName.setText(repo.defaultName())
        AlertDialog.Builder(this)
            .setTitle("新建空白模型")
            .setView(binding.root)
            .setNegativeButton("取消", null)
            .setPositiveButton("创建") { _, _ ->
                try {
                    val name = binding.etName.text.toString()
                    val T = binding.etT.text.toString().toInt()
                    val L = binding.etL.text.toString().toInt()
                    val C = binding.etC.text.toString().toInt()
                    val H = binding.etH.text.toString().toInt()
                    val divergence = binding.etDivergence.text.toString().toInt()
                    require(T in 8..512 && L in 1..128 && C in 16..512 && H in 1..8 && C % H == 0) {
                        "参数范围：T 8-512，L 1-128，C 16-512，H 1-8，且 C 能被 H 整除"
                    }
                    require(divergence in 0..100) { "思维发散请输入 0-100：越低越贴近续写，越高越发散" }
                    val entry = repo.createBlank(name, T, L, C, H, divergence)
                    refresh()
                    openModel(entry)
                } catch (e: Exception) {
                    alert(e.message ?: "参数无效")
                }
            }
            .showGlow()
    }

    private fun askImportName(uri: Uri) {
        val input = EditText(this).apply {
            setHint("模型名称")
            setText("导入模型")
        }
        AlertDialog.Builder(this)
            .setTitle("导入模型")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("导入") { _, _ ->
                try {
                    val entry = repo.import(this, uri, input.text.toString())
                    refresh()
                    openModel(entry)
                } catch (e: Exception) {
                    alert("导入失败：${e.message}")
                }
            }
            .showGlow()
    }

    private fun showModelActions(entry: ModelEntry) {
        AlertDialog.Builder(this)
            .setTitle(entry.name)
            .setItems(arrayOf("重命名", "删除")) { _, which ->
                if (which == 0) askRename(entry) else confirmDelete(entry)
            }
            .showGlow()
    }

    private fun askRename(entry: ModelEntry) {
        val input = EditText(this).apply {
            setHint("新名称")
            setText(entry.name)
        }
        AlertDialog.Builder(this)
            .setTitle("重命名模型")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("确定") { _, _ ->
                try {
                    repo.rename(entry, input.text.toString())
                    refresh()
                } catch (e: Exception) {
                    alert("重命名失败：${e.message}")
                }
            }
            .showGlow()
    }

    private fun confirmDelete(entry: ModelEntry) {
        AlertDialog.Builder(this)
            .setTitle("删除模型")
            .setMessage("确定删除“${entry.name}”吗？此操作不可恢复，建议先导出备份。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ -> deleteModel(entry) }
            .showGlow()
    }

    /** 删除模型：被删那一行整体化作粒子，下方模型带动画向上挤。 */
    private fun deleteModel(entry: ModelEntry) {
        val index = adapterPositionOf(entry)
        val neon = ThemeManager.isNeon(this)
        if (neon) {
            // 沿这一行的三个位置一起爆开，粒子铺满整块区域而不是一个点
            val holder = if (index >= 0) b.recycler.findViewHolderForAdapterPosition(index) else null
            if (holder != null) {
                val loc = IntArray(2)
                holder.itemView.getLocationOnScreen(loc)
                val w = holder.itemView.width.toFloat()
                val cy = loc[1] + holder.itemView.height / 2f
                val xs = floatArrayOf(loc[0] + w * 0.2f, loc[0] + w * 0.5f, loc[0] + w * 0.8f)
                xs.forEach { x ->
                    particleOverlay?.burst(x, cy, count = 34, directionDeg = -25f,
                        color = 0xFF7C4DFF.toInt(), speed = 460f)
                }
            }
        }
        b.root.postDelayed({
            repo.delete(entry.file)
            val entries = repo.list()
            if (index in 0 until adapter.itemCount && entries.size == adapter.itemCount - 1) {
                // 只动了这一条：用移除动画，让下面的模型滑上来
                adapter.removeAt(index)
            } else {
                adapter.submit(entries)
            }
            b.tvEmpty.visibility = if (adapter.itemCount == 0) View.VISIBLE else View.GONE
            b.recycler.visibility = if (adapter.itemCount == 0) View.GONE else View.VISIBLE
        }, if (neon) 340L else 0L)
    }

    /** 在列表中找到模型所在位置（用于粒子定位）。 */
    private fun adapterPositionOf(entry: ModelEntry): Int {
        val entries = repo.list()
        for (i in entries.indices) {
            if (entries[i].file.absolutePath == entry.file.absolutePath) return i
        }
        return -1
    }

    private fun openModel(entry: ModelEntry) {
        val intent = Intent(this, TrainActivity::class.java).apply {
            putExtra(TrainActivity.EXTRA_PATH, entry.file.absolutePath)
        }
        startActivity(intent)
    }

    private fun enterChatFromHome(entry: ModelEntry) {
        val m = ModelMeta.load(entry.file)
        m.chatVisited = true
        ModelMeta.save(entry.file, m)
        val intent = Intent(this, ChatActivity::class.java)
            .putExtra(TrainActivity.EXTRA_PATH, entry.file.absolutePath)
        startActivity(intent)
    }

    private fun alert(msg: String) {
        AlertDialog.Builder(this).setMessage(msg).setPositiveButton("好", null).showGlow()
    }

    /** 弹窗显示并挂灵动光效光斑。 */
    private fun AlertDialog.Builder.showGlow(): AlertDialog {
        val d = show()
        NeonGlow.attachToDialog(this@HomeActivity, d)
        return d
    }
}
