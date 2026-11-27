package com.minillm.trainer.engine

/**
 * 本地“智能路由”：没有大模型做调度时，用关键词与启发式规则，
 * 判断一个问题本次是否需要联网、是否需要深度思考。
 * 两个总开关只表示“允许使用”，最终是否调用由这里决定。
 */
object BrainRouter {

    data class Decision(
        val useWeb: Boolean,
        val useThink: Boolean,
        val reason: String
    )

    /** 需要外部或实时信息的信号。 */
    private val webHints = listOf(
        "最新", "新闻", "现在", "今天", "今年", "当前", "目前", "天气", "气温",
        "网址", "链接", "官网", "搜索", "是谁", "哪里", "在哪", "多少钱",
        "价格", "发布", "上线", "版本", "实时", "最近", "排名", "排行", "几号", "什么时候"
    )

    /** 需要多步推理或计算的信号。 */
    private val thinkHints = listOf(
        "为什么", "怎么", "如何", "证明", "计算", "算", "等于", "推理", "步骤",
        "分析", "原理", "推导", "解", "方程", "逻辑", "思考", "办法", "区别", "比较", "对比"
    )

    /** 明显的简单寒暄/闲聊。 */
    private val simpleHints = listOf(
        "你好", "您好", "谢谢", "再见", "在吗", "早上好", "晚上好", "哈喽"
    )

    /** 问题是否属于推理类（即使没开深度思考，也需要内部先做一轮静默推理）。 */
    fun needsReasoning(question: String): Boolean =
        thinkHints.any { question.contains(it) }

    fun decide(question: String, webOn: Boolean, thinkOn: Boolean): Decision {
        val q = question.trim()
        val hasQuestionMark = q.contains("?") || q.contains("？")
        val webScore = webHints.count { q.contains(it) }
        val thinkScore = thinkHints.count { q.contains(it) }
        val isSimple = simpleHints.any { q.contains(it) } && q.length <= 8

        // 联网开关打开即走联网搜索+总结；简单寒暄仍本地直接回答
        var useWeb = webOn
        var useThink = thinkOn && (thinkScore > 0 || (hasQuestionMark && q.length >= 12))

        // 简单寒暄直接回答，不触发任何能力
        if (isSimple) {
            useWeb = false
            useThink = false
        }

        // 两个都开启且问题较长（复杂问题）时，默认允许思考
        if (webOn && thinkOn && q.length >= 15 && !useWeb) useThink = true

        val reason = when {
            useWeb && useThink -> "问题既需要查证资料，又需要推理，将先思考再联网"
            useWeb -> "问题涉及实时或外部信息，需要联网查证"
            useThink -> "问题需要多步分析，启动深度思考"
            else -> "问题较简单，直接回答"
        }
        return Decision(useWeb, useThink, reason)
    }
}
