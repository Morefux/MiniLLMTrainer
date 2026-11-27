package com.minillm.trainer

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.minillm.trainer.databinding.ItemModelBinding
import com.minillm.trainer.engine.ModelEntry
import com.minillm.trainer.engine.ModelMeta
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ModelAdapter(
    private var items: List<ModelEntry>,
    private val onClick: (ModelEntry) -> Unit,
    private val onLongClick: (ModelEntry) -> Unit,
    private val onEnterChat: (ModelEntry) -> Unit
) : RecyclerView.Adapter<ModelAdapter.VH>() {

    private val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

    // 当前后台训练的模型路径与进度（首页观察 TrainingManager 后更新）
    private var trainingPath: String? = null
    private var trainingProgress: Int = 0

    inner class VH(val b: ItemModelBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemModelBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val e = items[position]
        with(holder.b) {
            tvName.text = e.name
            tvAvatar.text = e.name.trim().firstOrNull()?.toString() ?: "模"
            tvCfg.text = e.config?.let {
                "V=%d  T=%d  L=%d  C=%d  H=%d".format(it.vocabSize, it.blockSize, it.nLayer, it.nEmbd, it.nHead)
            } ?: "文件无法识别"
            val kb = e.sizeBytes / 1024.0
            tvMeta.text = "%s  ·  %.1f KB".format(dateFmt.format(Date(e.updated)), kb)

            if (e.file.absolutePath == trainingPath) {
                trainingBadge.visibility = android.view.View.VISIBLE
                btnEnterChat.visibility = android.view.View.GONE
                ringProgress.progress = trainingProgress
            } else {
                trainingBadge.visibility = android.view.View.GONE
                // 训练完成但还没进入过对话：显示“进入对话”按钮
                val m = runCatching { ModelMeta.load(e.file) }.getOrNull()
                if (m != null && m.trained && !m.chatVisited) {
                    btnEnterChat.visibility = android.view.View.VISIBLE
                    btnEnterChat.setOnClickListener { onEnterChat(e) }
                } else {
                    btnEnterChat.visibility = android.view.View.GONE
                }
            }
            root.setOnClickListener { onClick(e) }
            root.setOnLongClickListener { onLongClick(e); true }
        }
    }

    override fun getItemCount() = items.size

    fun submit(items: List<ModelEntry>) {
        this.items = items
        notifyDataSetChanged()
    }

    /** 同步后台训练状态；path 为空表示当前没有训练。 */
    fun updateTraining(path: String?, progress: Int) {
        trainingPath = path
        trainingProgress = progress
        notifyItemRangeChanged(0, itemCount)
    }
}
