package com.minillm.trainer

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.minillm.trainer.databinding.ActivityThemeBinding

/**
 * 主题页：顶部深色模式开关，下方三张内置主题卡片（默认 / 液态玻璃 / 灵动光效）。
 * 点击卡片即应用并实时生效。
 */
class ThemeActivity : AppCompatActivity() {

    private lateinit var b: ActivityThemeBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityThemeBinding.inflate(layoutInflater)
        setContentView(b.root)

        b.toolbar.title = "主题"
        b.toolbar.setNavigationOnClickListener { finish() }

        // 深色模式开关
        b.swDark.isChecked = ThemeManager.darkMode(this)
        b.swDark.setOnCheckedChangeListener { _, on ->
            ThemeManager.setDarkMode(this, on)
            refresh()
        }

        bindThemeCard(b.cardDefault, ThemeManager.DEFAULT, ThemeConfig(
            name = "默认",
            desc = "当前界面样式，简洁明快。"
        ))
        bindThemeCard(b.cardGlass, ThemeManager.LIQUID_GLASS, ThemeConfig(
            name = "液态玻璃",
            desc = "半透明磨砂玻璃质感，柔和光影与圆角，轻盈通透。"
        ))
        bindThemeCard(b.cardNeon, ThemeManager.NEON_GLOW, ThemeConfig(
            name = "灵动光效",
            desc = "华为风格灵动光效：粒子飘散、按压光斑、丝滑进度条。"
        ))

        refresh()

        // 灵动光效：深色开关面板与三张主题卡片按压光斑
        if (ThemeManager.isNeon(this)) {
            GlowOverlayView.attach(b.root as android.view.ViewGroup,
                b.cardDarkMode, b.cardDefault.root, b.cardGlass.root, b.cardNeon.root)
        }
    }

    private data class ThemeConfig(val name: String, val desc: String)

    /** 把介绍文字填进卡片，并绑定点击应用主题。 */
    private fun bindThemeCard(card: com.minillm.trainer.databinding.ItemThemeCardBinding,
                              id: String, cfg: ThemeConfig) {
        card.tvThemeName.text = cfg.name
        card.tvThemeDesc.text = cfg.desc
        card.btnThemeAction.text = "应用"
        card.preview.setTheme(id)
        card.root.setOnClickListener { applyTheme(id) }
        card.btnThemeAction.setOnClickListener { applyTheme(id) }
    }

    private fun applyTheme(id: String) {
        ThemeManager.setTheme(this, id)
        Toast.makeText(this, "已应用：" + ThemeManager.displayName(id), Toast.LENGTH_SHORT).show()
        refresh()
    }

    /** 刷新当前选中状态与全局配色。 */
    private fun refresh() {
        ThemeManager.applyWindow(this)
        applyThemeSkin()
        val current = ThemeManager.themeId(this)
        markSelected(b.cardDefault, current == ThemeManager.DEFAULT)
        markSelected(b.cardGlass, current == ThemeManager.LIQUID_GLASS)
        markSelected(b.cardNeon, current == ThemeManager.NEON_GLOW)
        b.swDark.isChecked = ThemeManager.darkMode(this)
    }

    /** 主题页深色开关卡片与三张主题卡片跟随当前主题。 */
    private fun applyThemeSkin() {
        val textP = ThemeManager.textPrimaryColor(this)
        val textS = ThemeManager.textSecondaryColor(this)
        b.toolbar.background = ThemeSkin.toolbarBackground(this)
        ThemeManager.applyRootBackground(b.root)
        b.cardDarkMode.background = ThemeSkin.cardBackground(this)
        b.tvDarkTitle.setTextColor(textP)
        b.tvDarkDesc.setTextColor(textS)
        b.swDark.buttonTintList = android.content.res.ColorStateList.valueOf(
            ThemeManager.primaryColor(this))
        for (card in listOf(b.cardDefault, b.cardGlass, b.cardNeon)) {
            card.root.background = ThemeSkin.cardBackground(this)
            card.tvThemeName.setTextColor(textP)
            card.tvThemeDesc.setTextColor(textS)
            card.tvThemeSelected.setTextColor(ThemeManager.accentColor(this))
        }
        val dark = ThemeManager.darkMode(this)
        b.cardDefault.preview.setTheme(ThemeManager.DEFAULT, dark)
        b.cardGlass.preview.setTheme(ThemeManager.LIQUID_GLASS, dark)
        b.cardNeon.preview.setTheme(ThemeManager.NEON_GLOW, dark)
    }

    /** 应用按钮改成和主题色同色系的小胶囊；选中时用强调色。 */
    private fun styleAction(card: com.minillm.trainer.databinding.ItemThemeCardBinding, selected: Boolean) {
        val color = if (selected) ThemeManager.accentColor(this) else ThemeManager.primaryColor(this)
        val csl = android.content.res.ColorStateList.valueOf(color)
        (card.btnThemeAction as? com.google.android.material.button.MaterialButton)?.strokeColor = csl
        card.btnThemeAction.setTextColor(color)
    }

    private fun markSelected(card: com.minillm.trainer.databinding.ItemThemeCardBinding, selected: Boolean) {
        card.tvThemeSelected.visibility = if (selected) android.view.View.VISIBLE else android.view.View.GONE
        card.btnThemeAction.text = if (selected) "使用中" else "应用"
        styleAction(card, selected)
    }
}
