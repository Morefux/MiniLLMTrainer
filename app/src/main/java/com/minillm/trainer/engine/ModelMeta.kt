package com.minillm.trainer.engine

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 一条聊天消息。
 * role: "user" / "assistant" 普通气泡，"system" 提示，"think"/"web" 可折叠卡片。
 * typing 表示逐字输出，expanded 表示折叠卡片是否展开，均不持久化。
 */
data class ChatMessage(
    val role: String,
    var content: String,
    var typing: Boolean = false,
    var expanded: Boolean = true,
    var latex: String = "",
    // 联网搜索来源（标题, 链接），web 卡片渲染为可点击的链接栏
    val sources: MutableList<Pair<String, String>> = mutableListOf(),
    // 显示删除：true 表示对用户隐藏，但记录保留（导出与喂模型历史仍含）
    var deleted: Boolean = false
) {
    val isUser: Boolean get() = role == "user"
    val isSystem: Boolean get() = role == "system"
    val isFoldable: Boolean get() = role == "think" || role == "web"
    val isMath: Boolean get() = role == "math"

    val foldTitle: String
        get() = if (role == "think") "深度思考" else "网络资料"
}

/**
 * 模型的 sidecar 元数据（与 .mllm 同目录的 .meta 文件）：
 * 是否完成过首次训练 + 对话历史。模型权重格式不变，保持兼容性。
 */
data class ModelMeta(
    var trained: Boolean = false,
    val messages: MutableList<ChatMessage> = mutableListOf(),
    // 联网/思考开关按模型独立保存，不再全局共用
    var webEnabled: Boolean = false,
    var thinkEnabled: Boolean = false,
    // 通顺度奖惩（标签平滑 + 重复惩罚），默认开启
    var fluencyEnabled: Boolean = true,
    // 是否已点过“进入对话”：训练完成/刚导入时为 false，点过一次后为 true
    var chatVisited: Boolean = false,
    // 最近一次训练的最终 loss；NaN 表示没有记录（如外部导入的模型）
    var finalLoss: Double = Double.NaN
) {

    fun toJson(): String {
        val arr = JSONArray()
        for (m in messages) {
            val o = JSONObject().put("role", m.role).put("content", m.content)
            if (m.latex.isNotEmpty()) o.put("latex", m.latex)
            if (m.deleted) o.put("deleted", true)
            if (m.sources.isNotEmpty()) {
                val srcArr = JSONArray()
                for ((t, u) in m.sources) {
                    srcArr.put(JSONObject().put("title", t).put("url", u))
                }
                o.put("sources", srcArr)
            }
            arr.put(o)
        }
        val json = JSONObject()
            .put("trained", trained)
            .put("messages", arr)
            .put("web", webEnabled)
            .put("think", thinkEnabled)
            .put("fluency", fluencyEnabled)
            .put("chatVisited", chatVisited)
        if (!finalLoss.isNaN()) json.put("finalLoss", finalLoss)
        return json.toString()
    }

    companion object {
        fun metaFile(modelFile: File): File =
            File(modelFile.parentFile, modelFile.nameWithoutExtension + ".meta")

        fun load(modelFile: File): ModelMeta {
            val f = metaFile(modelFile)
            if (!f.exists()) return ModelMeta()
            return runCatching {
                val obj = JSONObject(f.readText())
                val list = mutableListOf<ChatMessage>()
                val arr = obj.optJSONArray("messages")
                if (arr != null) for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val sources = mutableListOf<Pair<String, String>>()
                    val srcArr = o.optJSONArray("sources")
                    if (srcArr != null) for (j in 0 until srcArr.length()) {
                        val so = srcArr.getJSONObject(j)
                        sources.add(so.getString("title") to so.getString("url"))
                    }
                    list.add(ChatMessage(
                        o.getString("role"), o.getString("content"),
                        latex = o.optString("latex", ""),
                        sources = sources,
                        deleted = o.optBoolean("deleted", false)
                    ))
                }
                val visited = obj.optBoolean(
                    "chatVisited",
                    // 兼容旧版本：没有该字段但已有聊天记录，视为已进入过对话
                    list.isNotEmpty()
                )
                val loss = if (obj.has("finalLoss")) obj.getDouble("finalLoss") else Double.NaN
                ModelMeta(
                    obj.optBoolean("trained", false), list,
                    obj.optBoolean("web", false), obj.optBoolean("think", false),
                    obj.optBoolean("fluency", true),
                    visited, loss
                )
            }.getOrElse { ModelMeta() }
        }

        fun save(modelFile: File, meta: ModelMeta) {
            metaFile(modelFile).writeText(meta.toJson())
        }
    }
}
