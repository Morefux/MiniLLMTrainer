package com.minillm.trainer

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.minillm.trainer.databinding.ActivitySettingsBinding

class SettingsActivity : AppCompatActivity() {

    private lateinit var b: ActivitySettingsBinding
    private var particleOverlay: ParticleOverlayView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(b.root)
        ThemeManager.applyWindow(this)
        applyThemeSkin()

        setSupportActionBar(b.toolbar)
        supportActionBar?.title = "设置"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        b.toolbar.setNavigationOnClickListener { finish() }

        if (ThemeManager.isNeon(this)) {
            particleOverlay = ParticleOverlayView.attach(b.root as android.view.ViewGroup)
        }

        b.rowClearData.setOnClickListener { confirmClearAll() }
        b.rowTheme.setOnClickListener {
            startActivity(Intent(this, ThemeActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        ThemeManager.applyWindow(this)
        applyThemeSkin()
    }

    private fun applyThemeSkin() {
        b.toolbar.setBackgroundColor(ThemeManager.primaryColor(this))
        ThemeSkin.applyCard(this, b.rowClearData, b.rowTheme)
        b.tvClearData.setTextColor(ThemeManager.textPrimaryColor(this))
        b.tvTheme.setTextColor(ThemeManager.textPrimaryColor(this))
        b.tvClearDataDesc.setTextColor(ThemeManager.textSecondaryColor(this))
        b.tvThemeDesc.setTextColor(ThemeManager.textSecondaryColor(this))
    }

    private fun confirmClearAll() {
        AlertDialog.Builder(this)
            .setTitle("清除所有数据")
            .setMessage("将删除全部模型与对话记录，并回到初始状态。此操作不可恢复，确定继续吗？")
            .setPositiveButton("清除") { _, _ - performClearWithEffect() }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun performClearWithEffect() {
        if (ThemeManager.isNeon(this) && particleOverlay != null) {
            // 灵动光效：先碎成粒子飘走，再清空
            val loc = IntArray(2)
            b.rowClearData.getLocationOnScreen(loc)
            val cx = loc[0] + b.rowClearData.width / 2f
            val cy = loc[1] + b.rowClearData.height / 2f
            particleOverlay?.burst(cx, cy, count = 36, directionDeg = -30f)
            Handler(Looper.getMainLooper()).postDelayed({ performClear() }, 420)
        } else {
            performClear()
        }
    }

    private fun performClear() {
        try {
            val modelsDir = java.io.File(filesDir, "models")
            if (modelsDir.exists()) {
                modelsDir.listFiles()?.forEach { f -
                    if (f.extension in listOf("mllm", "meta", "kb")) f.delete()
                }
            }
            // 重置主题偏好
            getSharedPreferences("theme_prefs", MODE_PRIVATE).edit().clear().apply()
        } catch (_: Exception) {
        }
        // 回主界面清栈
        val intent = Intent(this, HomeActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        startActivity(intent)
        finish()
    }
}
