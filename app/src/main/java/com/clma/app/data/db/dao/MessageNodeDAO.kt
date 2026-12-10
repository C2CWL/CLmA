package com.clma.app.data.db.dao

import com.clma.app.data.assistant.AssistantScope
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Update
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.clma.app.data.db.entity.MessageNodeEntity

@Dao
interface MessageNodeDAO {
    // 使用与 messages 相同的 JSON 编码，保守保留所有分支中出现的 URL。
    @Query("SELECT EXISTS(SELECT 1 FROM message_node WHERE instr(messages, :encodedFileUrl) > 0)")
    suspend fun hasFileReference(encodedFileUrl: String): Boolean

    // File handles can be in old branches, retained summary evidence or a favorite snapshot.
    @Query("""
        SELECT EXISTS(SELECT 1 FROM message_node WHERE instr(messages, :name) > 0)
            OR EXISTS(SELECT 1 FROM conversation_compaction WHERE instr(summary, :name) > 0)
            OR EXISTS(SELECT 1 FROM favorites WHERE instr(snapshot_json, :name) > 0)
    """)
    suspend fun hasToolOutputReference(name: String): Boolean

    @Query("SELECT DISTINCT c.assistant_id FROM message_node mn JOIN conversationentity c ON c.id = mn.conversation_id WHERE instr(mn.messages, :encodedFileUrl) > 0")
    suspend fun getFileReferenceAssistantIds(encodedFileUrl: String): List<String>

    @Query("SELECT * FROM message_node WHERE conversation_id = :conversationId ORDER BY node_index ASC")
    suspend fun getNodesOfConversation(conversationId: String): List<MessageNodeEntity>

    @Query("""
        SELECT mn.* FROM message_node mn
        JOIN conversationentity c ON c.id = mn.conversation_id
        WHERE mn.id = :nodeId AND c.id = :conversationId AND c.assistant_id = :assistantId
          AND c.parent_conversation_id = '' AND c.is_delegated_conversation = 0
          AND NOT EXISTS (
              SELECT 1 FROM message_node channel_node
              WHERE channel_node.conversation_id = c.id
                AND instr(channel_node.messages, '"text":"[Channel: ') > 0
          )
    """)
    suspend fun getRecallNode(nodeId: String, conversationId: String, assistantId: String): MessageNodeEntity?

    /**
     * Nodes holding a part whose `finishedAt` is still null, i.e. a stream that was cut off before
     * it could close the part (a killed process). Matches on the serialized marker so the scan
     * stays an `instr()` over the blob instead of a JSON parse of every row; the caller parses only
     * the rows this returns. Same trick as [hasFileReference].
     */
    @Query("SELECT * FROM message_node WHERE instr(messages, '\"finishedAt\":null') > 0")
    suspend fun getNodesWithOpenFinishedAt(): List<MessageNodeEntity>

    @Query(
        "SELECT * FROM message_node WHERE conversation_id = :conversationId " +
            "ORDER BY node_index ASC LIMIT :limit OFFSET :offset"
    )
    suspend fun getNodesOfConversationPaged(
        conversationId: String,
        limit: Int,
        offset: Int
    ): List<MessageNodeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(nodes: List<MessageNodeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(node: MessageNodeEntity)

    @Update
    suspend fun update(node: MessageNodeEntity)

    @Query("DELETE FROM message_node WHERE conversation_id = :conversationId")
    suspend fun deleteByConversation(conversationId: String)

    @Query("DELETE FROM message_node WHERE id = :nodeId")
    suspend fun deleteById(nodeId: String)

    // 使用 @RawQuery 绕过 Room 编译期校验，以便使用 json_each() 虚拟表
    @RawQuery
    suspend fun getTokenStatsRaw(query: SupportSQLiteQuery): MessageTokenStats

    @RawQuery
    suspend fun countVisibleMessagesRaw(query: SupportSQLiteQuery): Int

    @RawQuery
    suspend fun getMessageCountPerDayRaw(query: SupportSQLiteQuery): List<MessageDayCount>
}

data class MessageTokenStats(
    val totalMessages: Int = 0,
    val promptTokens: Long = 0,
    val completionTokens: Long = 0,
    val cachedTokens: Long = 0,
)

data class MessageDayCount(val day: String, val count: Int)

// 在 json_each() 的参数内校验 JSON，避免损坏行导致整个统计查询失败。
// 使用 CASE 而非依赖 WHERE 条件的求值顺序，无效 JSON 按空数组处理。
private const val VALID_MESSAGES_JSON = "CASE WHEN json_valid(mn.messages) THEN mn.messages ELSE '[]' END"

// 只统计用户可见的那一个分支。
//
// 一个 node 的 messages 数组同时保存着同一条消息的所有分支（重新生成、编辑都会往同一个
// 数组里追加），select_index 指向当前选中、也就是真正呈现在界面上并计入上下文的那一条。
// 不过滤的话，每次"重新生成"都会把被丢弃的旧回答的 usage 一并累加，统计数字随重新生成
// 次数线性虚高（例如一条消息三个助手分支，会按 3 倍 promptTokens 计入）。
//
// select_index 越界（历史数据损坏）时退回 0，与 ChatService 载入时的修复口径一致，而不是
// 让该节点整体掉出统计。
private const val SELECTED_BRANCH = "CAST(j.key AS INTEGER) = " +
    "CASE WHEN mn.select_index >= 0 AND mn.select_index < json_array_length($VALID_MESSAGES_JSON) " +
    "THEN mn.select_index ELSE 0 END"

// SQLite json_each() 展开 messages JSON 数组，json_extract() 提取 Token 字段并聚合
private val TOKEN_STATS_SQL = SimpleSQLiteQuery(
    "SELECT COUNT(*) AS totalMessages, " +
        "COALESCE(SUM(CAST(json_extract(j.value, '$.usage.promptTokens') AS INTEGER)), 0) AS promptTokens, " +
        "COALESCE(SUM(CAST(json_extract(j.value, '$.usage.completionTokens') AS INTEGER)), 0) AS completionTokens, " +
        "COALESCE(SUM(CAST(json_extract(j.value, '$.usage.cachedTokens') AS INTEGER)), 0) AS cachedTokens " +
        "FROM message_node mn, json_each($VALID_MESSAGES_JSON) j " +
        "WHERE $SELECTED_BRANCH"
)

suspend fun MessageNodeDAO.getTokenStats(): MessageTokenStats = getTokenStatsRaw(TOKEN_STATS_SQL)

suspend fun MessageNodeDAO.countVisibleMessages(scope: AssistantScope = AssistantScope.ALL): Int {
    if (scope.isEmpty) return 0
    val predicates = mutableListOf<String>()
    val args = mutableListOf<String>()
    scope.include?.let {
        predicates += "c.assistant_id IN (${it.joinToString(",") { "?" }})"
        args.addAll(it)
    }
    if (scope.exclude.isNotEmpty()) {
        predicates += "c.assistant_id NOT IN (${scope.exclude.joinToString(",") { "?" }})"
        args.addAll(scope.exclude)
    }
    val filter = predicates.joinToString("") { " AND $it" }
    return countVisibleMessagesRaw(SimpleSQLiteQuery(
        "SELECT COUNT(*) FROM message_node mn JOIN conversationentity c ON c.id = mn.conversation_id " +
            "WHERE json_array_length($VALID_MESSAGES_JSON) > 0$filter",
        args.toTypedArray(),
    ))
}

// 按用户消息的 createdAt 字段（LocalDateTime ISO 字符串前10位即日期）统计每日消息数
// 同样只算选中分支：编辑一条用户消息会在同一个 node 里留下旧版本，那不是"这一天多了一条消息"
suspend fun MessageNodeDAO.getMessageCountPerDay(startDate: String): List<MessageDayCount> =
    getMessageCountPerDayRaw(
        SimpleSQLiteQuery(
            "SELECT substr(json_extract(j.value, '$.createdAt'), 1, 10) AS day, " +
                "COUNT(*) AS count " +
                "FROM message_node mn, json_each($VALID_MESSAGES_JSON) j " +
                "WHERE $SELECTED_BRANCH " +
                "AND json_extract(j.value, '$.role') = 'user' " +
                "AND json_extract(j.value, '$.createdAt') >= ? " +
                "GROUP BY day",
            arrayOf(startDate)
        )
    )
