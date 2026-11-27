package com.minillm.trainer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * 训练前台服务：系统为其保留进程，APP 切后台/离开训练页训练都能继续。
 * 进行中通知实时显示步数、进度与剩余时间；训练结束后换成“训练完成”提示通知。
 */
class TrainingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob())
    private var collectJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
        startForeground(NOTIF_ID, buildProgressNotification(null))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (collectJob == null) {
            collectJob = serviceScope.launch {
                TrainingManager.state.collectLatest { st ->
                    val nm = getSystemService(NotificationManager::class.java)
                    if (st == null) {
                        stopSelf()
                        return@collectLatest
                    }
                    if (st.running) {
                        nm.notify(NOTIF_ID, buildProgressNotification(st))
                    } else {
                        // 结束：取消进度通知，完成的训练再弹一条完成通知
                        nm.cancel(NOTIF_ID)
                        if (st.done) nm.notify(DONE_NOTIF_ID, buildDoneNotification(st))
                        stopSelf()
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        collectJob?.cancel()
        super.onDestroy()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val progressCh = NotificationChannel(
                CHANNEL_PROGRESS, "模型训练", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "后台训练进度" }
            val doneCh = NotificationChannel(
                CHANNEL_DONE, "训练完成提醒", NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "训练完成时弹出提示" }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(progressCh)
            nm.createNotificationChannel(doneCh)
        }
    }

    /** 剩余秒数格式化为“x秒”或“x分xx秒”或“x小时xx分”。 */
    private fun formatRemain(secs: Long): String {
        if (secs <= 0) return "即将完成"
        val h = secs / 3600
        val m = (secs % 3600) / 60
        val s = secs % 60
        return when {
            h > 0 -> "剩余 %d小时%02d分".format(h, m)
            m > 0 -> "剩余 %d分%02d秒".format(m, s)
            else -> "剩余 %d秒".format(s)
        }
    }

    private fun buildProgressNotification(st: TrainingState?): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, CHANNEL_PROGRESS)
        else @Suppress("DEPRECATION") Notification.Builder(this)

        val contentText = if (st == null) "准备中…"
        else {
            val lossText = if (st.loss.isNaN()) "" else "  loss=%.3f".format(st.loss)
            "第 ${st.step}/${st.total} 步 · ${formatRemain(st.secs)}$lossText"
        }
        val progress = st?.progress ?: 0
        return builder
            .setContentTitle("MiniLLM 正在训练")
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_send)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, false)
            .setOngoing(true)
            .build()
    }

    private fun buildDoneNotification(st: TrainingState): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, CHANNEL_DONE)
        else @Suppress("DEPRECATION") Notification.Builder(this)

        val openIntent = packageManager.getLaunchIntentForPackage(packageName)
        val pi = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val lossText = if (st.loss.isNaN()) "" else "，最终 loss=%.4f".format(st.loss)
        return builder
            .setContentTitle("MiniLLM 训练完成")
            .setContentText("共 ${st.total} 步$lossText，点击查看")
            .setSmallIcon(R.drawable.ic_send)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
    }

    companion object {
        private const val CHANNEL_PROGRESS = "minillm_training"
        private const val CHANNEL_DONE = "minillm_training_done"
        private const val NOTIF_ID = 1001
        private const val DONE_NOTIF_ID = 1002

        fun start(context: Context) {
            val intent = Intent(context, TrainingService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                context.startForegroundService(intent)
            else context.startService(intent)
        }
    }
}
