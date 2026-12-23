package com.minillm.trainer.engine

import android.content.Context
import android.net.Uri
import java.io.File
import kotlin.random.Random

/** 首页列表中的一条模型记录。 */
data class ModelEntry(
    val file: File,
    val name: String,
    val config: ModelConfig?,
    val updated: Long,
    val sizeBytes: Long
)

/**
 * 模型仓库：所有模型以 .mllm 形式持久化在 App 内部存储 filesDir/models/。
 * 每次打开 App 都能列出，点进去继续训练；支持新建空白、导入、保存、删除。
 */
class ModelRepository(context: Context) {

    private val dir: File = File(context.filesDir, "models").apply { mkdirs() }

    fun list(): List<ModelEntry> {
        val files = dir.listFiles { f -> f.isFile && f.extension == "mllm" } ?: emptyArray()
        return files.map { f ->
            val cfg = runCatching {
                f.inputStream().use { ModelFile.peekConfig(it) }
            }.getOrNull()
            ModelEntry(f, f.nameWithoutExtension, cfg, f.lastModified(), f.length())
        }.sortedByDescending { it.updated }
    }

    private fun uniqueFile(name: String): File {
        val clean = name.trim().ifEmpty { "模型" }.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        var candidate = File(dir, "$clean.mllm")
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, "${clean}_$i.mllm")
            i++
        }
        return candidate
    }

    /** 新建一个空白（随机权重、最小词表）模型并落盘，返回其记录。 */
    fun createBlank(
        name: String, blockSize: Int, nLayer: Int, nEmbd: Int, nHead: Int,
        divergence: Int = ModelConfig.DEFAULT_DIVERGENCE
    ): ModelEntry {
        val file = uniqueFile(name)
        // 清掉可能残留的同名 meta，避免新模型继承旧的训练状态/聊天记录
        ModelMeta.metaFile(file).delete()
        val tokenizer = CharTokenizer.blank()
        val cfg = ModelConfig(tokenizer.vocabSize, blockSize, nLayer, nEmbd, nHead, divergence)
        val model = Transformer(cfg, seed = Random.nextLong())
        file.outputStream().use { ModelFile.save(model, tokenizer, it) }
        return ModelEntry(file, file.nameWithoutExtension, cfg, file.lastModified(), file.length())
    }

    /** 从外部 Uri 导入 .mllm 到仓库，可指定新名称。 */
    fun import(context: Context, uri: Uri, name: String): ModelEntry {
        val file = uniqueFile(name)
        // 清掉可能残留的同名 meta
        ModelMeta.metaFile(file).delete()
        context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "无法读取所选文件" }
            file.outputStream().use { out -> input.copyTo(out) }
        }
        // 校验文件确实合法
        val cfg = file.inputStream().use { ModelFile.peekConfig(it) }
        // 外部导入的完整模型视为已训练，导入后可直接进入对话界面
        ModelMeta.save(file, ModelMeta(trained = true))
        return ModelEntry(file, file.nameWithoutExtension, cfg, file.lastModified(), file.length())
    }

    fun load(entry: ModelEntry): ModelFile.Loaded =
        entry.file.inputStream().use { ModelFile.load(it) }

    fun save(entry: ModelEntry, model: Transformer, tokenizer: CharTokenizer) {
        entry.file.outputStream().use { ModelFile.save(model, tokenizer, it) }
    }

    fun delete(entry: File): Boolean {
        // 同时删除模型、meta、知识库，避免残留
        ModelMeta.metaFile(entry).delete()
        KnowledgeBase.kbFile(entry).delete()
        return entry.delete()
    }

    /** 重命名模型：同时移动 .mllm 与 .meta，目标名冲突时自动加后缀，返回新记录。 */
    fun rename(entry: ModelEntry, newName: String): ModelEntry {
        val target = uniqueFile(newName)
        check(entry.file.renameTo(target)) { "重命名失败" }
        val oldMeta = ModelMeta.metaFile(entry.file)
        if (oldMeta.exists()) {
            oldMeta.renameTo(ModelMeta.metaFile(target))
        }
        val oldKb = KnowledgeBase.kbFile(entry.file)
        if (oldKb.exists()) {
            oldKb.renameTo(KnowledgeBase.kbFile(target))
        }
        return ModelEntry(
            target, target.nameWithoutExtension, entry.config,
            target.lastModified(), target.length()
        )
    }

    fun defaultName(): String = "模型 ${list().size + 1}"
}
