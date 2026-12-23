package com.minillm.trainer

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.minillm.trainer.databinding.ActivityDocBinding

/** 全屏帮助文档：左上角返回，不再有“知道了”按钮。 */
class HelpActivity : AppCompatActivity() {

    private lateinit var b: ActivityDocBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.applyWindow(this)
        b = ActivityDocBinding.inflate(layoutInflater)
        setContentView(b.root)

        b.toolbar.title = "帮助文档"
        b.toolbar.setNavigationOnClickListener { finish() }

        val html = getText(R.string.help_text).toString()
        b.tvDoc.text = android.text.Html.fromHtml(
            html, android.text.Html.FROM_HTML_MODE_COMPACT)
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
