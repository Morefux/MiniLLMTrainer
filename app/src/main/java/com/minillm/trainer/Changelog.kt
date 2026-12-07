package com.minillm.trainer

/**
 * 一个版本的更新记录。
 */
data class ReleaseNote(
    val versionName: String,
    val versionCode: Int,
    val date: String,
    val items: ListString
)

/**
 * 版本更新日志，从 4.0 开始记录；“更新内容”全屏页读取这里。
 * 以后每次发版在列表最前面追加一条。
 */
object Changelog {

    val notes: ListReleaseNote = listOf(
        ReleaseNote(
            versionName = "5.0",
            versionCode = 34,
            date = "2026-12-07",
            items = listOf(
                "新增长按删除消息：弹确认后消息不再显示，但记录保留，方便整理对话。",
                "新增侧边栏「设置」入口：可进入设置页，内含「清除所有数据」与「主题」两项。",
                "新增「清除所有数据」：一键清空全部模型与对话记录，清空后回到初始状态，请谨慎使用。",
                "新增三套内置主题：默认、液态玻璃、灵动光效，随时在主题页切换，整套装扮即时生效。",
                "新增深色模式：主题页顶部一键开启或关闭，深色下三套主题都会变成深色底。",
                "灵动光效主题专属特效：删除内容会碎成粒子朝同一方向飘散；训练进度条变成丝滑渐变并带粒子汇聚；面板与弹窗按下时会出现光斑，松手后消散。",
                "液态玻璃主题采用半透明磨砂质感，弹窗与输入框呈玻璃质感。"
            )
        ),
        ReleaseNote(
            versionName = "4.2.3",
            versionCode = 33,
            date = "2026-11-28",
            items = listOf(
                "单次回复的字数上限从 150 字放宽到 1100 字，所有模型都生效，可以一次写完整篇作文或较长回答。",
                "不再见到一个换行就停止：长回答可以正常分段，只有连续空行或撞到语料结构标记才收尾。",
                "长回复的打字机间隔从 28ms 缩短到 12ms，1000 字不会等太久，中途仍可点暂停。",
                "续写（井号）同样放宽到 1100 字。"
            )
        ),
        ReleaseNote(
            versionName = "4.2.2",
            versionCode = 32,
            date = "2026-11-27",
            items = listOf(
                "汉堡整体向右移动一点，三条横线间距进一步收窄到 1dp。"
            )
        ),
        ReleaseNote(
            versionName = "4.2.1",
            versionCode = 31,
            date = "2026-11-27",
            items = listOf(
                "汉堡三条横线进一步缩短、收窄间距，整体更紧凑。"
            )
        ),
        ReleaseNote(
            versionName = "4.2",
            versionCode = 30,
            date = "2026-11-27",
            items = listOf(
                "修复汉堡按钮位置错误（之前会跑到标题右侧），现在固定在左上角、紧贴最左边。",
                "三条横线改得更紧凑，动画全程可见：横线旋转成竖线、压合变色、再复制展开。",
                "打开后三条竖线分别为红、黄、蓝，侧边栏每个条目前的竖线和图标也改成对应颜色（检查更新红、更新内容黄、帮助文档蓝）。",
                "侧边栏三个条目横向从左往右依次滑入。",
                "更新内容里的版本标题改用 v 前缀，如 v4.0。"
            )
        ),
        ReleaseNote(
            versionName = "4.0",
            versionCode = 28,
            date = "2026-11-27",
            items = listOf(
                "新增左上角汉堡侧边栏：检查更新、更新内容、帮助文档三个入口，带流畅的变形与弹出动画。",
                "新增在线检查更新：核对 GitHub 上的最新版本，支持一键下载安装、忽略当前版本，每次打开应用会在后台静默检查。",
                "新增井号续写：对话里只发一个「#」，模型就接着上一段的结尾继续写，适合续写故事。",
                "帮助文档与更新内容改为全屏页面，阅读更沉浸。",
                "联网总结增强：会逐个点开链接抓取正文再总结，新增相似内容去重，来源改为可点击的链接栏。",
                "支持 Markdown 加粗渲染，**文字** 会显示为真正的粗体。",
                "训练更稳定：新增全局梯度裁剪与权重自动清洗，深层模型不再轻易出现 NaN。",
                "后台训练已支持：切到后台或点返回训练不中断，首页圆环实时同步进度。",
                "修复对话输入框残留上一次输入字符的问题，并优化了流式输出时的滚动跟随。"
            )
        )
    )

    /** 拼成可直接展示的多行文本。 */
    fun buildText(): String {
        val sb = StringBuilder()
        for ((i, note) in notes.withIndex()) {
            if (i  0) sb.append("\n\n")
            sb.append("v").append(note.versionName)
                .append("（").append(note.date).append("）\n")
            for (item in note.items) sb.append("· ").append(item).append("\n")
        }
        return sb.toString().trim()
    }
}
