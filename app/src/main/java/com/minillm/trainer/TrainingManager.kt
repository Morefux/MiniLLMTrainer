package com.minillm.trainer

import android.content.Context
import com.minillm.trainer.engine.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import kotlin.random.Random

/** 一次训练的实时状态，供训练页、首页、通知共同观察。 */
data class TrainingState(
    val path: String,
    val total: Int,
    val step: Int,
    val loss: Float,
    val running: Boolean,
    val done: Boolean = false,
    val stopped: Boolean = false,
    val error: String = "",
    val secs: Long = 0L
) {
    val progress: Int get() = if (total <= 0) 0 else step * 100 / total
}

/**
 * 全局训练管理器：训练逻辑脱离 Activity 运行，页面切后台、点返回都不影响。
 * 配合 [TrainingService] 前台服务保证后台存活，状态通过 StateFlow 同步给所有界面。
 */
object TrainingManager {

    private val _state = MutableStateFlow<TrainingState?>(null)
    val state: StateFlow<TrainingState?> = _state

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    @Volatile private var stopRequested = false

    var model: Transformer? = null
        private set
    var tokenizer: CharTokenizer? = null
        private set
    private var data: IntArray? = null

    val isRunning: Boolean get() = _state.value?.running == true

    /** 当前训练是否作用于指定模型文件。 */
    fun isTraining(file: File): Boolean =
        isRunning && _state.value?.path == file.absolutePath

    private fun log(line: String) {
        _logs.update { (it + line).takeLast(300) }
    }

    /**
     * 启动训练：由训练页传入已加载的模型与编码数据，同时拉起前台服务。
     */
    fun start(
        context: Context,
        modelFile: File,
        m: Transformer,
        tok: CharTokenizer,
        encoded: IntArray,
        steps: Int,
        batchSize: Int,
        lr: Float,
        smooth: Boolean
    ) {
        if (isRunning) return
        model = m
        tokenizer = tok
        data = encoded
        stopRequested = false
        _logs.value = emptyList()
        _state.value = TrainingState(modelFile.absolutePath, steps, 0, Float.NaN, running = true)

        TrainingService.start(context)
        job = appScope.launch { runLoop(modelFile, m, encoded, steps, batchSize, lr, smooth) }
    }

    fun requestStop() {
        if (isRunning) stopRequested = true
    }

    @Suppress("ReturnCount")
    private suspend fun runLoop(
        modelFile: File,
        m: Transformer,
        data: IntArray,
        steps: Int,
        batchSize: Int,
        lr: Float,
        smooth: Boolean
    ) {
        val optimizer = AdamW(m, lr = lr)
        val rnd = Random(System.currentTimeMillis())
        val T = m.cfg.blockSize
        val logInterval = maxOf(1, kotlin.math.round(steps / 20.0).toInt())
        val startMs = System.currentTimeMillis()

        var lastLoss = Float.NaN
        var wasStopped = false
        var diverged = false
        // 记录每步实际耗时，剩余时间按最近窗口估算，排除首步一次性初始化的污染
        val stepMsList = ArrayList<Long>()
        try {
            log("开始训练：$steps 步, batch=$batchSize, lr=$lr")
            for (step in 1..steps) {
                if (stopRequested) { log("已在第 $step 步停止"); wasStopped = true; break }
                val batch = Array(batchSize) {
                    val start = rnd.nextInt(data.size - T)
                    data.copyOfRange(start, start + T)
                }
                val labelSmooth = if (smooth) 0.05f else 0f
                val stepStart = System.currentTimeMillis()
                val loss = m.trainBatch(batch, { stopRequested }, labelSmooth)
                if (loss.isNaN()) {
                    log("数值异常（loss 无效），训练中止，已保留上一版模型文件")
                    wasStopped = true; diverged = true; break
                }
                optimizer.step()
                lastLoss = loss
                stepMsList.add(System.currentTimeMillis() - stepStart)

                // 剩余时间：首步含一次性初始化不参与估算，其后取最近 5 步平均
                val remainMs = if (stepMsList.size >= 2) {
                    val window = stepMsList.drop(1).takeLast(5)
                    (window.average() * (steps - step)).toLong()
                } else 0L
                _state.value = TrainingState(
                    modelFile.absolutePath, steps, step, loss,
                    running = true, secs = remainMs / 1000
                )
                if (step % logInterval == 0 || step == steps) {
                    log("step $step  loss=%.4f".format(loss))
                }
            }

            // 保存权重与元数据；数值发散时不覆盖旧文件，只更新 meta
            val meta = ModelMeta.load(modelFile)
            if (!diverged) {
                meta.trained = true
                if (!wasStopped) meta.finalLoss = lastLoss.toDouble()
                withContext(Dispatchers.IO) {
                    ModelFile.save(m, tokenizer!!, modelFile.outputStream())
                    ModelMeta.save(modelFile, meta)
                }
            }

            val totalSecs = (System.currentTimeMillis() - startMs) / 1000
            if (wasStopped) {
                if (!diverged) log("训练已停止，当前进度已保存")
                _state.value = _state.value?.copy(running = false, stopped = true)
            } else {
                log("训练结束，最终 loss=%.4f，已自动保存".format(lastLoss))
                _state.value = TrainingState(
                    modelFile.absolutePath, steps, steps, lastLoss,
                    running = false, done = true, secs = totalSecs
                )
            }
        } catch (e: Exception) {
            log("训练出错：${e.message}")
            _state.value = _state.value?.copy(running = false, error = e.message ?: "未知错误")
        } finally {
            job = null
            // 通知服务可以收尾（服务自行观察状态后停止）
            delay(1500)
        }
    }
}
