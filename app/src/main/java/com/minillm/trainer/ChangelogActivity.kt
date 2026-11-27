package com.minillm.trainer

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.minillm.trainer.databinding.ActivityDocBinding

/** 全屏更新内容：从 4.0 开始记录所有版本。 */
class ChangelogActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val b = ActivityDocBinding.inflate(layoutInflater)
        setContentView(b.root)

        b.toolbar.title = "更新内容"
        b.toolbar.setNavigationOnClickListener { finish() }
        b.tvDoc.text = Changelog.buildText()
    }
}
