package com.minillm.trainer

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.minillm.trainer.databinding.ActivityThemeBinding

class ThemeActivity : AppCompatActivity() {

    private lateinit var b: ActivityThemeBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityThemeBinding.inflate(layoutInflater)
        setContentView(b.root)
        ThemeManager.applyWindow(this)
        applyThemeSkin()

        setSupportActionBar(b.toolbar)
        supportActionBar?.title = "主题"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        b.toolbar.setNavigationOnClickListener { finish() }

        // 深色模式开关
        b.switchDark.isChecked = ThemeManager.isDarkMode(this)
        b.switchDark.setOnCheckedChangeListener { _, checked -
            ThemeManager.setDarkMode(this, checked)
            ThemeManager.applyWindow(this)
            applyThemeSkin()
            refreshCards()
        }

        b.recyclerThemes.layoutManager = LinearLayoutManager(this)
        refreshCards()
    }

    override fun onResume() {
        super.onResume()
        ThemeManager.applyWindow(this)
        applyThemeSkin()
        refreshCards()
    }

    private fun applyThemeSkin() {
        b.toolbar.setBackgroundColor(ThemeManager.primaryColor(this))
        b.tvDarkTitle.setTextColor(ThemeManager.textPrimaryColor(this))
        b.tvDarkDesc.setTextColor(ThemeManager.textSecondaryColor(this))
    }

    private fun refreshCards() {
        val themes = listOf(
            ThemeManager.THEME_DEFAULT to "默认" to "简洁明亮的默认样式",
            ThemeManager.THEME_LIQUID_GLASS to "液态玻璃" to "半透明磨砂玻璃质感",
            ThemeManager.THEME_NEON_GLOW to "灵动光效" to "粒子、光斑与霓虹渐变特效"
        )
        val current = ThemeManager.getThemeId(this)
        b.recyclerThemes.adapter = ThemeCardAdapter(themes, current) { id -
            ThemeManager.setThemeId(this, id)
            ThemeManager.applyWindow(this)
            applyThemeSkin()
            refreshCards()
        }
    }

    private class ThemeCardAdapter(
        private val themes: ListPairString, PairString, String,
        private val currentId: String,
        private val onApply: (String) - Unit
    ) : androidx.recyclerview.widget.RecyclerView.AdapterThemeCardAdapter.VH() {

        class VH(val v: com.minillm.trainer.databinding.ItemThemeCardBinding) : androidx.recyclerview.widget.RecyclerView.ViewHolder(v.root)

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): VH {
            val binding = com.minillm.trainer.databinding.ItemThemeCardBinding.inflate(
                android.view.LayoutInflater.from(parent.context), parent, false)
            return VH(binding)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val (id, pair) = themes[position]
            val (name, desc) = pair
            val ctx = holder.v.root.context
            holder.v.tvName.text = name
            holder.v.tvDesc.text = desc
            holder.v.cardRoot.background = ThemeSkin.cardBackground(ctx)
            holder.v.tvName.setTextColor(ThemeManager.textPrimaryColor(ctx))
            holder.v.tvDesc.setTextColor(ThemeManager.textSecondaryColor(ctx))
            val selected = id == currentId
            holder.v.tvSelected.visibility = if (selected) android.view.View.VISIBLE else android.view.View.GONE
            holder.v.btnApply.isEnabled = !selected
            holder.v.btnApply.text = if (selected) "已应用" else "应用"
            holder.v.btnApply.setOnClickListener { onApply(id) }
            holder.v.cardRoot.setOnClickListener { onApply(id) }
        }

        override fun getItemCount() = themes.size
    }
}
