package com.minillm.trainer.engine

import kotlin.math.sqrt

/** AdamW 优化器，对 Transformer 的全部参数维护一阶/二阶动量。 */
class AdamW(
    private val model: Transformer,
    private val lr: Float = 1e-3f,
    private val beta1: Float = 0.9f,
    private val beta2: Float = 0.999f,
    private val eps: Float = 1e-8f,
    private val weightDecay: Float = 0.01f
) {
    private val m = Array(model.params.size) { FloatArray(model.params[it].size) }
    private val v = Array(model.params.size) { FloatArray(model.params[it].size) }
    private var t = 0

    fun step() {
        t++
        val bc1 = 1f - beta1
        val bc2 = 1f - beta2
        val bias1 = 1f - Math.pow(beta1.toDouble(), t.toDouble()).toFloat()
        val bias2 = 1f - Math.pow(beta2.toDouble(), t.toDouble()).toFloat()
        for (pi in model.params.indices) {
            val p = model.params[pi]
            val mp = m[pi]; val vp = v[pi]
            for (i in p.w.indices) {
                val g = p.g[i]
                mp[i] = beta1 * mp[i] + bc1 * g
                vp[i] = beta2 * vp[i] + bc2 * g * g
                val mHat = mp[i] / bias1
                val vHat = vp[i] / bias2
                // 解耦权重衰减（AdamW）
                p.w[i] -= lr * (mHat / (sqrt(vHat) + eps) + weightDecay * p.w[i])
            }
        }
    }
}
