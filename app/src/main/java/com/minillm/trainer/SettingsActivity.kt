package com.minillm.trainer

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.minillm.trainer.databinding.ActivitySettingsBinding

/**
 * 设置页：清除所有数据、主题（深色模式开关 + 三套内置主题）。
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var b: ActivitySettingsBinding
    private var particleOverlay: ParticleOverlayView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.applyWindow(this)
        b = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(b.root)
        if (ThemeManager.isNeon(this)) {
            particleOverlay = ParticleOverlayView.attach(b.root as android.view.ViewGroup)
            GlowOverlayView.attach(b.root as android.view.ViewGroup,
                b.rowClearAll, b.rowTheme)
        }

        b.toolbar.title = "设置"
        b.toolbar.setNavigationOnClickListener { finish() }

        // 清除所有数据
        b.rowClearAll.setOnClickListener { confirmClearAll() }

        // 主题入口
        b.rowTheme.setOnClickListener {
            startActivity(android.content.Intent(this, ThemeActivity::class.java))
        }

        refreshThemeSummary()
    }

    override fun onResume() {
        super.onResume()
        ThemeManager.applyWindow(this)
        applyThemeSkin()
        refreshThemeSummary()
    }

    /** 设置页行卡片与文字跟随当前主题。 */
    private fun applyThemeSkin() {
        b.toolbar.background = ThemeSkin.toolbarBackground(this)
        ThemeManager.applyRootBackground(b.root)
        b.rowClearAll.background = ThemeSkin.cardBackground(this)
        b.rowTheme.background = ThemeSkin.cardBackground(this)
        b.tvThemeTitle.setTextColor(ThemeManager.textPrimaryColor(this))
        b.tvClearDesc.setTextColor(ThemeManager.textSecondaryColor(this))
        b.tvThemeSummary.setTextColor(ThemeManager.textSecondaryColor(this))
        // 分组小标题和底部版本号压得更淡一点，视线先落在卡片上
        val faint = ThemeManager.textSecondaryColor(this) and 0x00FFFFFF or 0x99000000.toInt()
        b.tvSectionLook.setTextColor(faint)
        b.tvSectionData.setTextColor(faint)
        b.tvVersion.setTextColor(faint)
        val arrowTint = android.content.res.ColorStateList.valueOf(faint)
        b.ivThemeArrow.imageTintList = arrowTint
        b.ivClearArrow.imageTintList = arrowTint
        b.tvVersion.text = "MiniLLM 训练器 v" + versionName()
    }

    private fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    } catch (e: Exception) {
        ""
    }

    private fun refreshThemeSummary() {
        val id = ThemeManager.themeId(this)
        val dark = ThemeManager.darkMode(this)
        b.tvThemeSummary.text = "当前：" + ThemeManager.displayName(id) + (if (dark) "（深色）" else "")
    }

    private fun confirmClearAll() {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("清除所有数据")
            .setMessage("将删除全部模型、知识库、对话记录与设置，恢复初始状态，且不可恢复。确定继续吗？")
            .setNegativeButton("取消", null)
            .setPositiveButton("清除") { _, _ -> doClearAll() }
            .showGlow()
    }

    /** 弹窗显示并挂灵动光效光斑。 */
    private fun androidx.appcompat.app.AlertDialog.Builder.showGlow(): androidx.appcompat.app.AlertDialog {
        val d = show()
        NeonGlow.attachToDialog(this@SettingsActivity, d)
        return d
    }

    /** 清空模型/知识库/meta/设置：灵动光效下先粒子飘散，再回到主界面。 */
    private fun doClearAll() {
        // 灵动光效：全部内容化作粒子朝同一方向飘走（burst 接收屏幕坐标）
        if (ThemeManager.isNeon(this)) {
            val loc = IntArray(2)
            b.root.getLocationOnScreen(loc)
            val w = loc[0] + b.root.width / 2f
            val h = loc[1] + b.root.height / 2f
            particleOverlay?.burst(w, h, count = 120, directionDeg = -30f, color = 0xFF7C4DFF.toInt(), speed = 520f)
            // 延迟执行清空与跳转，让动画先播放
            b.root.postDelayed({ performClear() }, 420)
        } else {
            performClear()
        }
    }

    private fun performClear() {
        // 删除 models 目录下所有 .mllm / .meta / .kb
        val modelsDir = java.io.File(filesDir, "models")
        modelsDir.listFiles()?.forEach { f ->
            if (f.isFile && (f.extension == "mllm" || f.extension == "meta" || f.extension == "kb")) {
                f.delete()
            }
        }
        // 清主题偏好（回到默认/浅色）
        ThemeManager.setTheme(this, ThemeManager.DEFAULT)
        ThemeManager.setDarkMode(this, false)

        // 回到主界面并清栈
        val intent = android.content.Intent(this, HomeActivity::class.java)
        intent.flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        android.widget.Toast.makeText(this, "已清除所有数据", android.widget.Toast.LENGTH_LONG).show()
        finish()
    }
}
