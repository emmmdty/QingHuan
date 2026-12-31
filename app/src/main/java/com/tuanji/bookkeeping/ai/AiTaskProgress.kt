package com.tuanji.bookkeeping.ai

/** AI 对话单轮处理的阶段状态，用于前台实时进度展示与后台通知摘要。 */
enum class AiProgressPhase {
    PREPARING,
    THINKING,
    TOOL_CALL,
    STREAMING,
    COMMITTING
}

data class AiProgressUpdate(
    val phase: AiProgressPhase,
    val label: String,
    val detail: String = "",
    val stepIndex: Int = 0,
    val stepTotal: Int = 0
)

/** 单个会话当前正在执行的 AI 任务快照。 */
data class AiSessionTaskState(
    val taskId: String,
    val sessionId: Long?,
    val startedAtMillis: Long,
    val phase: AiProgressPhase = AiProgressPhase.PREPARING,
    val statusText: String = "正在理解你的意思…",
    val detailText: String = "",
    val streamingText: String = "",
    val canStop: Boolean = true,
    val committing: Boolean = false
)
