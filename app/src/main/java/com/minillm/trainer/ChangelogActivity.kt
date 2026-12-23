package com.minillm.trainer

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.minillm.trainer.databinding.ActivityDocBinding

/** 全屏更新内容：从 4.0 开始记录所有版本。 */
class ChangelogActivity : AppCompatActivity() {

    private lateinit var b: ActivityDocBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.applyWindow(this)
        b = ActivityDocBinding.inflate(layoutInflater)
        setContentView(b.root)

        b.toolbar.title = "更新内容"
        b.toolbar.setNavigationOnClickListener { finish() }
        b.tvDoc.text = Changelog.buildText()
        applyThemeSkin()
    }

    override fun onResume() {
        super.onResume()
        ThemeManager.applyWindow(this)
        applyThemeSkin()
    }

    private fun applyThemeSkin() {
        ThemeManager.applyRootBackground(b.root)
        b.toolbar.setBackgroundColor(ThemeManager.primaryColor(this))
        b.tvDoc.setTextColor(ThemeManager.textPrimaryColor(this))
    }
}
