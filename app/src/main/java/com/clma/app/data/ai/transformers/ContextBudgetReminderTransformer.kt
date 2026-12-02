package com.clma.app.data.ai.transformers

import com.clma.ai.provider.CONTEXT_BUDGET_REMINDER_PREFIX
import com.clma.ai.ui.UIMessage
import com.clma.app.data.ai.ContextBudgetPlanner

/**
 * 上下文预算提醒辅助函数
 *
 * 当请求上下文估算值达到助手配置的提醒阈值时，在请求末尾追加一条合成的
 * `<context_reminder>`，让模型知道上下文快满了。提醒只建议保持简洁并用进度卡片
 * `update_progress` 保存当前进度，不提示调用 `compact_context`，也不要求写入长期记忆。
 * 自动压缩仍由客户端自动执行，不因这条提醒改为手动触发。
 *
 * 估算必须在工具输出落盘裁剪之后进行，否则会按未裁剪的旧工具输出数字误报。
 * 注入方式参照 [TimeReminderTransformer]（合成 user 消息），放在请求末尾避免破坏缓存前缀。
 */
internal fun applyContextBudgetReminderAfterProjection(
    messages: List<UIMessage>,
    enabled: Boolean,
    contextLength: Int?,
    reminderPercent: Int,
): List<UIMessage> {
    if (!enabled || contextLength == null) return messages
    val reminder = buildContextBudgetReminder(
        messages = messages,
        contextLength = contextLength,
        reminderPercent = reminderPercent,
    ) ?: return messages
    return injectContextReminder(messages, reminder)
}

/**
 * 纯函数: 估算 [messages] 的上下文占用, 达到阈值时返回提醒文本, 否则返回 null。
 * 抽离出来以便单元测试, 不依赖 Android / Compose。
 */
internal fun buildContextBudgetReminder(
    messages: List<UIMessage>,
    contextLength: Int,
    reminderPercent: Int,
): String? {
    // Re-estimate the messages that are actually about to be sent. Provider usage belongs to the
    // previous request and may still contain old, unprojected tool outputs; using it here makes
    // the reminder report a stale number that no longer matches the request prefix.
    val estimatedTokens = ContextBudgetPlanner.estimateContextTokens(messages)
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
        append("Keep replies concise. If useful, call update_progress to record the current goal, ")
        append("decisions, files, and next step in the progress card. Do not write long-term memory. ")
        append("Do not call compact_context unless the user explicitly asks; automatic compaction ")
        append("is handled by the app.")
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
