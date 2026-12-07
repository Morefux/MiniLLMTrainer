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
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -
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
        }

        setupHamburger()
        setupDrawer()

        adapter = ModelAdapter(emptyList(),
            onClick = { openModel(it) },
            onLongClick = { showModelActions(it) },
            onEnterChat = { enterChatFromHome(it) }
        )
        b.recycler.layoutManager = LinearLayoutManager(this)
        b.recycler.adapter = adapter

        b.btnNew.setOnClickListener { showNewChoices() }

        // 后台训练状态实时同步到列表圆环
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                TrainingManager.state.collect { st -
                    if (st != null  st.running) adapter.updateTraining(st.path, st.progress)
                    else adapter.updateTraining(null, 0)
                }
            }
        }

        // 启动时静默检查更新：有新版本且未被忽略才弹窗
        silentCheckUpdate()
    }

    override fun onResume() {
        super.onResume()
        refresh()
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

    private fun drawerItems(): ListView =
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
        drawerItems().forEachIndexed { i, v -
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
        drawerItems().forEach { v -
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
            if (rel.versionCode  BuildConfig.VERSION_CODE
                 rel.versionCode != UpdatePrefs.ignoredCode(this@HomeActivity)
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
                    rel == null - toast("检查失败，请检查网络后重试")
                    rel.versionCode = BuildConfig.VERSION_CODE - toast("已是最新版本")
                    else - {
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
            .show()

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
            val result = UpdateChecker.downloadApk(apkFile, rel.apkUrl) { p -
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
            .setItems(arrayOf("新建空白", "导入模型")) { _, which -
                if (which == 0) showBlankDialog() else pickImport.launch(arrayOf("*/*"))
            }
            .show()
    }

    private fun showBlankDialog() {
        val binding = DialogNewBlankBinding.inflate(layoutInflater)
        binding.etName.setText(repo.defaultName())
        AlertDialog.Builder(this)
            .setTitle("新建空白模型")
            .setView(binding.root)
            .setNegativeButton("取消", null)
            .setPositiveButton("创建") { _, _ -
                try {
                    val name = binding.etName.text.toString()
                    val T = binding.etT.text.toString().toInt()
                    val L = binding.etL.text.toString().toInt()
                    val C = binding.etC.text.toString().toInt()
                    val H = binding.etH.text.toString().toInt()
                    require(T in 8..512  L in 1..128  C in 16..512  H in 1..8  C % H == 0) {
                        "参数范围：T 8-512，L 1-128，C 16-512，H 1-8，且 C 能被 H 整除"
                    }
                    val entry = repo.createBlank(name, T, L, C, H)
                    refresh()
                    openModel(entry)
                } catch (e: Exception) {
                    alert(e.message ?: "参数无效")
                }
            }
            .show()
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
            .setPositiveButton("导入") { _, _ -
                try {
                    val entry = repo.import(this, uri, input.text.toString())
                    refresh()
                    openModel(entry)
                } catch (e: Exception) {
                    alert("导入失败：${e.message}")
                }
            }
            .show()
    }

    private fun showModelActions(entry: ModelEntry) {
        AlertDialog.Builder(this)
            .setTitle(entry.name)
            .setItems(arrayOf("重命名", "删除")) { _, which -
                if (which == 0) askRename(entry) else confirmDelete(entry)
            }
            .show()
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
            .setPositiveButton("确定") { _, _ -
                try {
                    repo.rename(entry, input.text.toString())
                    refresh()
                } catch (e: Exception) {
                    alert("重命名失败：${e.message}")
                }
            }
            .show()
    }

    private fun confirmDelete(entry: ModelEntry) {
        AlertDialog.Builder(this)
            .setTitle("删除模型")
            .setMessage("确定删除“${entry.name}”吗？此操作不可恢复，建议先导出备份。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ - deleteModel(entry) }
            .show()
    }

    /** 删除模型：灵动光效下行化作粒子飘走，下方模型挤上；普通主题直接删除。 */
    private fun deleteModel(entry: ModelEntry) {
        if (ThemeManager.isNeon(this)) {
            // 找到该行在屏幕上的中心，化作粒子飘走
            val holder = b.recycler.findViewHolderForAdapterPosition(
                adapterPositionOf(entry))
            val cx: Float
            val cy: Float
            if (holder != null) {
                val loc = IntArray(2)
                holder.itemView.getLocationOnScreen(loc)
                cx = loc[0] + holder.itemView.width / 2f
                cy = loc[1] + holder.itemView.height / 2f
            } else {
                cx = b.root.width / 2f
                cy = b.root.height / 2f
            }
            // 覆盖层坐标 = 屏幕坐标 - 覆盖层左上角偏移（根布局全屏，offset≈0）
            particleOverlay?.burst(cx, cy, count = 70, directionDeg = -25f,
                color = 0xFF7C4DFF.toInt(), speed = 500f)
            // 先删除再刷新，下方模型自动挤上（RecyclerView 重新布局）
            b.root.postDelayed({
                repo.delete(entry.file)
                refresh()
            }, 320)
        } else {
            repo.delete(entry.file)
            refresh()
        }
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
        AlertDialog.Builder(this).setMessage(msg).setPositiveButton("好", null).show()
    }
}
