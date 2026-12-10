package com.clma.app.data.model

import com.clma.ai.provider.NativeResponsesContext
import java.time.Instant
import kotlin.uuid.Uuid

data class ConversationCompaction(
    val conversationId: Uuid,
    val summary: String,
    val tailStartNodeId: Uuid?,
    val sourceEndNodeId: Uuid,
    val summaryModelId: Uuid,
    val isAuto: Boolean,
    val sourceTokenEstimate: Int,
    val createdAt: Instant,
    val sourcePrefixFingerprint: String? = null,
    val nativeContext: NativeResponsesContext? = null,
)
