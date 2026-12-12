package com.clma.app.data.db.fts

import androidx.room.withTransaction
import com.clma.app.data.assistant.AssistantScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.db.AppDatabase
import com.clma.app.data.model.Conversation
import java.time.Instant

data class MessageSearchResult(
    val nodeId: String,
    val messageId: String,
    val conversationId: String,
    val title: String,
    val updateAt: Instant,
    val snippet: String,
)

enum class MessageSearchSort(val orderBy: String) {
    RELEVANCE("rank, update_at DESC"),
    NEWEST_FIRST("update_at DESC, rank"),
    OLDEST_FIRST("update_at ASC, rank"),
}

/**
 * Schema for the message_fts FTS5 virtual table. Defined here so the table-init path in
 * DataSourceModule and the Doctor's "rebuild search index" repair path use the same DDL.
 * If the columns ever change, both the CREATE in DataSourceModule and the INSERT in
 * [MessageFtsManager.indexConversation] need updating in lock-step.
 */
const val MESSAGE_FTS_CREATE_SQL = """
    CREATE VIRTUAL TABLE IF NOT EXISTS message_fts USING fts5(
        text,
        node_id UNINDEXED,
        message_id UNINDEXED,
        conversation_id UNINDEXED,
        title UNINDEXED,
        update_at UNINDEXED,
        tokenize = 'simple'
    )
"""

class MessageFtsManager(private val database: AppDatabase) {

    private val db get() = database.openHelper.writableDatabase

    /**
     * Drop and recreate the message_fts virtual table. Use this when SQLite reports
     * a malformed inverted index (PRAGMA integrity_check) — DELETE-from-FTS5 doesn't
     * free corrupted index pages, only DROP TABLE does. Safe because message_fts is a
     * standalone search projection; the actual content lives in `messages` and gets
     * reinserted by the caller (see [com.clma.app.data.repository.ConversationRepository.rebuildAllIndexes]).
     */
    suspend fun dropAndRecreate() = withContext(Dispatchers.IO) {
        db.execSQL("DROP TABLE IF EXISTS message_fts")
        db.execSQL(MESSAGE_FTS_CREATE_SQL.trimIndent())
    }

    suspend fun indexConversation(conversation: Conversation) = withContext(Dispatchers.IO) {
        val conversationId = conversation.id.toString()
        // One commit per conversation, not one autocommit per historical message.
        database.withTransaction {
            db.execSQL("DELETE FROM message_fts WHERE conversation_id = ?", arrayOf(conversationId))
            conversation.messageNodes.forEach { node ->
                node.messages.forEach { message ->
                    val text = message.extractFtsText()
                    if (text.isNotBlank()) {
                        db.execSQL(
                            "INSERT INTO message_fts(text, node_id, message_id, conversation_id, title, update_at) VALUES (?, ?, ?, ?, ?, ?)",
                            arrayOf(
                                text,
                                node.id.toString(),
                                message.id.toString(),
                                conversationId,
                                conversation.title,
                                conversation.updateAt.toEpochMilli().toString(),
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun deleteConversation(conversationId: String) = withContext(Dispatchers.IO) {
        db.execSQL("DELETE FROM message_fts WHERE conversation_id = ?", arrayOf(conversationId))
    }

    /**
     * Narrow update of the denormalized `title` column for a rename, without touching the
     * indexed message rows. Use this instead of [indexConversation] when only the title
     * changed, so a title-only rename doesn't require deleting/reinserting every message.
     */
    suspend fun updateConversationTitle(conversationId: String, title: String) = withContext(Dispatchers.IO) {
        db.execSQL(
            "UPDATE message_fts SET title = ? WHERE conversation_id = ?",
            arrayOf(title, conversationId)
        )
    }

    suspend fun deleteAll() = withContext(Dispatchers.IO) {
        db.execSQL("DELETE FROM message_fts")
    }

    suspend fun search(
        keyword: String,
        sort: MessageSearchSort = MessageSearchSort.RELEVANCE,
        assistantId: String? = null,
        conversationId: String? = null,
        limit: Int = 50,
        offset: Int = 0,
        scope: AssistantScope = AssistantScope.ALL,
        recallTerms: List<String> = emptyList(),
        excludeConversationId: String? = null,
    ): List<MessageSearchResult> = withContext(Dispatchers.IO) {
        require(limit in 1..201 && offset >= 0)
        val results = mutableListOf<MessageSearchResult>()
        if (scope.isEmpty) return@withContext results
        // Library isolation (classic vs Bot): filtered in SQL so paging stays correct.
        val includeIds = scope.include?.toList()
        val excludeIds = scope.exclude.toList()
        val includeFilter = if (includeIds != null) {
            """
            AND EXISTS (
                SELECT 1 FROM conversationentity AS scoped
                WHERE scoped.id = message_fts.conversation_id
                  AND scoped.assistant_id IN (${includeIds.joinToString(",") { "?" }})
            )
            """.trimIndent()
        } else {
            ""
        }
        val excludeFilter = if (excludeIds.isNotEmpty()) {
            """
            AND NOT EXISTS (
                SELECT 1 FROM conversationentity AS excluded
                WHERE excluded.id = message_fts.conversation_id
                  AND excluded.assistant_id IN (${excludeIds.joinToString(",") { "?" }})
            )
            """.trimIndent()
        } else {
            ""
        }
        val assistantFilter = if (assistantId != null) {
            """
            AND EXISTS (
                SELECT 1 FROM conversationentity AS conversation
                WHERE conversation.id = message_fts.conversation_id
                  AND conversation.assistant_id = ?
            )
            """.trimIndent()
        } else {
            ""
        }
        val conversationFilter = if (conversationId != null) {
            "AND message_fts.conversation_id = ?"
        } else {
            ""
        }
        val recallFilter = if (excludeConversationId != null) {
            """
            AND message_fts.conversation_id != ?
            AND EXISTS (
                SELECT 1 FROM conversationentity AS source
                WHERE source.id = message_fts.conversation_id
                  AND source.parent_conversation_id = ''
                  AND source.is_delegated_conversation = 0
            )
            """.trimIndent()
        } else ""
        val matchQuery = if (recallTerms.isEmpty()) "jieba_query(?)"
            else recallTerms.joinToString(" || ' OR ' || ") { "jieba_query(?)" }
        val args = buildList<Any> {
            if (recallTerms.isEmpty()) add(keyword) else addAll(recallTerms)
            if (assistantId != null) add(assistantId)
            if (conversationId != null) add(conversationId)
            includeIds?.let { addAll(it) }
            addAll(excludeIds)
            excludeConversationId?.let { add(it) }
            add(limit)
            add(offset)
        }.toTypedArray()
        val cursor = db.query(
            """
            SELECT node_id, message_id, conversation_id, title, update_at,
                   simple_snippet(message_fts, 0, '[', ']', '...', 30) AS snippet
            FROM message_fts
            WHERE text MATCH ($matchQuery)
            $assistantFilter
            $conversationFilter
            $includeFilter
            $excludeFilter
            $recallFilter
            ORDER BY ${sort.orderBy}, rowid
            LIMIT ? OFFSET ?
            """.trimIndent(),
            args
        )
        cursor.use {
            while (it.moveToNext()) {
                results.add(
                    MessageSearchResult(
                        nodeId = it.getString(0),
                        messageId = it.getString(1),
                        conversationId = it.getString(2),
                        title = it.getString(3),
                        updateAt = Instant.ofEpochMilli(it.getLong(4)),
                        snippet = it.getString(5),
                    )
                )
            }
        }
        results
    }
}

private fun UIMessage.extractFtsText(): String =
    parts.filterIsInstance<UIMessagePart.Text>()
        .joinToString("\n") { it.text }
        .take(10_000)
