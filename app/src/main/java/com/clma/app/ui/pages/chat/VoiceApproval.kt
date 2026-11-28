package com.clma.app.ui.pages.chat

import java.util.Locale

internal enum class VoiceApproval { Approve, Deny }

internal fun parseVoiceApproval(text: String, approve: String, deny: String): VoiceApproval? {
    fun normalize(value: String) = value.trim()
        .trimEnd('.', '!', '?', '。', '！', '？')
        .trimEnd()
        .lowercase(Locale.ROOT)
    return when (normalize(text)) {
        normalize(approve) -> VoiceApproval.Approve
        normalize(deny) -> VoiceApproval.Deny
        else -> null
    }
}
