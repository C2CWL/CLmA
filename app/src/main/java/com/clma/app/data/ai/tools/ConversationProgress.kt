package com.clma.app.data.ai.tools

/**
 * One conversation's progress card, as the model last wrote it.
 *
 * This is the model's own scratch note about the conversation, not a record of what
 * happened. Callers that inject it must say so, and a handoff never copies it: the
 * handoff body the model writes at that moment is what the new conversation starts from.
 *
 * [text] is already trimmed and within [MAX_CHARS]; persistence and the request path both
 * go through [parse] / [normalize] rather than trusting a raw string.
 */
data class ConversationProgress(
    val goal: String,
    val done: String,
    val inProgress: String,
    val next: String,
    val facts: String,
) {
    val text: String
        get() = render()

    fun render(): String = buildString {
        appendLine("目标：${goal.ifBlank { "（未写）" }}")
        appendLine("已完成：${done.ifBlank { "（无）" }}")
        appendLine("进行中：${inProgress.ifBlank { "（无）" }}")
        appendLine("下一步：${next.ifBlank { "（未定）" }}")
        append("关键事实：${facts.ifBlank { "（无）" }}")
    }

    companion object {
        /** Hard cap on the stored card. A card that grows without bound defeats the point. */
        const val MAX_CHARS = 1200

        fun normalize(goal: String, done: String, inProgress: String, next: String, facts: String) =
            ConversationProgress(
                goal = goal.trim(),
                done = done.trim(),
                inProgress = inProgress.trim(),
                next = next.trim(),
                facts = facts.trim(),
            )
    }
}

/** Why a progress update was refused. The stored card is left untouched. */
enum class ProgressRejection { EMPTY, TOO_LONG }

/**
 * Pure validation for `update_progress`. Nothing is written here: the caller persists only
 * when this returns [ProgressUpdate.Accepted], so a rejected call can never blank or bloat
 * the stored card.
 */
sealed interface ProgressUpdate {
    data class Accepted(val progress: ConversationProgress) : ProgressUpdate
    data class Rejected(val reason: ProgressRejection, val length: Int) : ProgressUpdate
}

fun progressUpdate(goal: String, done: String, inProgress: String, next: String, facts: String): ProgressUpdate {
    val progress = ConversationProgress.normalize(goal, done, inProgress, next, facts)
    if (progress.goal.isEmpty() && progress.done.isEmpty() && progress.inProgress.isEmpty() &&
        progress.next.isEmpty() && progress.facts.isEmpty()
    ) {
        return ProgressUpdate.Rejected(ProgressRejection.EMPTY, 0)
    }
    val length = progress.text.length
    if (length > ConversationProgress.MAX_CHARS) {
        return ProgressUpdate.Rejected(ProgressRejection.TOO_LONG, length)
    }
    return ProgressUpdate.Accepted(progress)
}

/** System-prompt text for the volatile section. The card is the model's notes, not evidence. */
fun conversationProgressPrompt(body: String): String = buildString {
    appendLine("【会话进度卡片（模型自己的笔记，不是事实证据）】")
    appendLine(body.trim())
    append("这是你为当前会话写的简短笔记；工具结果、当前对话与用户最新输入优先。交接时不要复制这张卡片，交接正文由你当场重写。")
}.trim()
