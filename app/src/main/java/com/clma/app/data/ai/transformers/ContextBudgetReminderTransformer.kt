package com.clma.app.data.ai.transformers

import com.clma.ai.provider.CONTEXT_BUDGET_REMINDER_PREFIX
import com.clma.ai.ui.UIMessage
import com.clma.app.data.ai.ContextBudgetPlanner

/**
 * 上下文预算提醒辅助函数
 *
 * 当请求上下文估算值达到助手配置的提醒阈值时，在请求末尾追加一条合成的
 * `<context_reminder>`，让模型知道上下文快满了。提醒建议保持简洁，必要时调用
 * `compact_context` 就地压缩（或在用户要求时用 `handoff_conversation`），而不是硬撑到窗口耗尽。
 *
 * 估算必须在工具输出落盘裁剪之后进行，否则会按未裁剪的旧工具输出数字误报。
 * 注入方式参照 [TimeReminderTransformer]（合成 user 消息），放在请求末尾避免破坏缓存前缀。
 */
internal fun applyContextBudgetReminderAfterProjection(
    messages: List<UIMessage>,
    enabled: Boolean,
    contextLength: Int?,
    reminderPercent: Int,
    calibratedTokens: Int? = null,
): List<UIMessage> {
    if (!enabled || contextLength == null) return messages
    val reminder = buildContextBudgetReminder(
        messages = messages,
        contextLength = contextLength,
        reminderPercent = reminderPercent,
        calibratedTokens = calibratedTokens,
    ) ?: return messages
    return injectContextReminder(messages, reminder)
}

/**
 * 纯函数: 估算 [messages] 的上下文占用, 达到阈值时返回提醒文本, 否则返回 null。
 * 抽离出来以便单元测试, 不依赖 Android / Compose。
 *
 * [calibratedTokens] 是 GenerationLoop 用 [com.clma.app.data.ai.RequestTokenBudget] 算出的校准值
 * （服务商最近一次实测 usage + 之后投影请求的字符增量）。纯字符粗估
 * `ContextBudgetPlanner.estimateContextTokens` 会把不回传的历史 reasoning 和英文工具输出
 * 按 1/3 字符 1 token 累加, 比真实输入高出 2 倍以上, 会让模型误以为上下文已满, 因此优先用校准值。
 */
internal fun buildContextBudgetReminder(
    messages: List<UIMessage>,
    contextLength: Int,
    reminderPercent: Int,
    calibratedTokens: Int? = null,
): String? {
    val estimatedTokens = calibratedTokens ?: ContextBudgetPlanner.estimateContextTokens(messages)
    val triggerTokens = contextLength.toLong() * reminderPercent.coerceIn(1, 100).toLong() / 100L
    if (estimatedTokens < triggerTokens) return null
    val percent = (estimatedTokens.toLong() * 100L / contextLength).coerceIn(0L, 100L)
    return buildString {
        append(CONTEXT_BUDGET_REMINDER_PREFIX)
        append(estimatedTokens)
        append(" / ")
        append(contextLength)
        append(" estimated tokens (")
        append(percent)
        append("%) used, at or above the configured reminder threshold (~")
        append(triggerTokens)
        append(" tokens). ")
        append("Keep replies concise. If context savings are needed, call compact_context to summarize ")
        append("older history in place (optionally update_progress first for key decisions and next step). ")
        append("Prefer compact_context over handoff_conversation unless the user asked to move to a new chat. ")
        append("Do not write long-term memory.")
        append("</context_reminder>")
    }
}

// The estimate changes on tool steps. Keep it after the entire history, including tool results,
// so a new estimate does not invalidate the cached prefix before the last user message.
internal fun injectContextReminder(messages: List<UIMessage>, reminder: String): List<UIMessage> =
    messages + UIMessage.user(reminder).copy(isSynthetic = true)

/**
 * The progress card is rewritten whenever the model updates it. Appending it after history keeps
 * that rewrite out of the cached prefix; the note inside the card already says it is not evidence
 * and loses to tool results and the current conversation.
 */
internal fun injectProgressCard(messages: List<UIMessage>, progressPrompt: String): List<UIMessage> {
    val text = progressPrompt.trim()
    if (text.isEmpty()) return messages
    return messages + UIMessage.user(text).copy(isSynthetic = true)
}
