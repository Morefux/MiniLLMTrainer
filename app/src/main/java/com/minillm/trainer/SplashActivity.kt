package com.minillm.trainer

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.appcompat.app.AppCompatActivity
import com.minillm.trainer.databinding.ActivitySplashBinding

class SplashActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val b = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(b.root)

        val interp = AccelerateDecelerateInterpolator()

        // logo：从 0.7 倍放大到 1 倍并淡入
        b.logo.scaleX = 0.7f; b.logo.scaleY = 0.7f
        b.logo.animate().alpha(1f).scaleX(1f).scaleY(1f)
            .setInterpolator(interp).setDuration(900).start()

        // 标题与副标题依次淡入
        b.title.animate().alpha(1f).setStartDelay(350).setDuration(700).start()
        b.subtitle.animate().alpha(1f).setStartDelay(550).setDuration(700).start()

        Handler(Looper.getMainLooper()).postDelayed({
            startActivity(Intent(this, HomeActivity::class.java))
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            finish()
        }, 1600)
    }
}
