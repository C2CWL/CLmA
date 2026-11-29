package com.clma.app.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey

/**
 * One progress card per conversation. The model overwrites it through `update_progress`.
 * It is the model's own notes, not evidence: tool results and live state win.
 */
@Entity(
    tableName = "conversation_progress",
    primaryKeys = ["conversation_id"],
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversation_id"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
)
data class ConversationProgressEntity(
    @ColumnInfo("conversation_id")
    val conversationId: String,
    @ColumnInfo("body")
    val body: String,
    @ColumnInfo("updated_at")
    val updatedAt: Long,
)
