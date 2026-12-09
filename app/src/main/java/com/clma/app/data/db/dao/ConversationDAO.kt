package com.clma.app.data.db.dao

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import com.clma.app.data.db.entity.ConversationEntity
import com.clma.app.data.repository.LightConversationEntity

data class ConversationModelReference(val assistantId: String, val chatModelId: String)

@Dao
interface ConversationDAO {
    @Query("SELECT * FROM conversationentity ORDER BY is_pinned DESC, update_at DESC")
    fun getAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversationentity ORDER BY is_pinned DESC, update_at DESC")
    fun getAllPaging(): PagingSource<Int, ConversationEntity>

    @Query("SELECT id, assistant_id as assistantId, title, is_pinned as isPinned, create_at as createAt, update_at as updateAt, folder_id as folderId, parent_conversation_id as parentConversationId, is_delegated_conversation as isDelegatedConversation FROM conversationentity WHERE (:allowAll OR assistant_id IN (:include)) AND assistant_id NOT IN (:exclude) AND (id IN (:includedIds) OR id IN (SELECT id FROM conversationentity WHERE (:allowAll OR assistant_id IN (:include)) AND assistant_id NOT IN (:exclude) ORDER BY update_at DESC LIMIT :limit)) ORDER BY update_at DESC")
    fun observeOverlayConversations(includedIds: List<String>, limit: Int, allowAll: Boolean, include: List<String>, exclude: List<String>): Flow<List<LightConversationEntity>>

    @Query("SELECT * FROM conversationentity WHERE assistant_id = :assistantId ORDER BY is_pinned DESC, update_at DESC")
    fun getConversationsOfAssistant(assistantId: String): Flow<List<ConversationEntity>>

    @Query("SELECT id, assistant_id as assistantId, title, is_pinned as isPinned, create_at as createAt, update_at as updateAt, folder_id as folderId, parent_conversation_id as parentConversationId, is_delegated_conversation as isDelegatedConversation FROM conversationentity WHERE assistant_id = :assistantId ORDER BY is_pinned DESC, update_at DESC")
    fun getConversationsOfAssistantPaging(assistantId: String): PagingSource<Int, LightConversationEntity>

    @Query("SELECT id, assistant_id as assistantId, title, is_pinned as isPinned, create_at as createAt, update_at as updateAt, folder_id as folderId, parent_conversation_id as parentConversationId, is_delegated_conversation as isDelegatedConversation FROM conversationentity WHERE assistant_id = :assistantId AND folder_id = '' ORDER BY is_pinned DESC, update_at DESC")
    fun getUnfiledConversationsOfAssistantPaging(assistantId: String): PagingSource<Int, LightConversationEntity>

    @Query("SELECT id, assistant_id as assistantId, title, is_pinned as isPinned, create_at as createAt, update_at as updateAt, folder_id as folderId, parent_conversation_id as parentConversationId, is_delegated_conversation as isDelegatedConversation FROM conversationentity WHERE assistant_id = :assistantId AND folder_id = '' AND NOT EXISTS (SELECT 1 FROM conversationentity parent WHERE parent.id = conversationentity.parent_conversation_id AND parent.assistant_id = conversationentity.assistant_id) ORDER BY is_pinned DESC, update_at DESC")
    fun getDrawerUnfiledPaging(assistantId: String): PagingSource<Int, LightConversationEntity>

    @Query("SELECT id FROM conversationentity WHERE assistant_id = :assistantId AND folder_id = ''")
    fun getUnfiledConversationIdsFlow(assistantId: String): Flow<List<String>>

    @Query("SELECT id, assistant_id as assistantId, title, is_pinned as isPinned, create_at as createAt, update_at as updateAt, folder_id as folderId, parent_conversation_id as parentConversationId, is_delegated_conversation as isDelegatedConversation FROM conversationentity WHERE folder_id = :folderId AND (:allowAll OR assistant_id IN (:include)) AND assistant_id NOT IN (:exclude) ORDER BY is_pinned DESC, update_at DESC")
    fun getConversationsOfFolderPaging(folderId: String, allowAll: Boolean, include: List<String>, exclude: List<String>): PagingSource<Int, LightConversationEntity>

    @Query("SELECT id, assistant_id as assistantId, title, is_pinned as isPinned, create_at as createAt, update_at as updateAt, folder_id as folderId, parent_conversation_id as parentConversationId, is_delegated_conversation as isDelegatedConversation FROM conversationentity WHERE folder_id = :folderId AND NOT EXISTS (SELECT 1 FROM conversationentity parent WHERE parent.id = conversationentity.parent_conversation_id AND parent.assistant_id = conversationentity.assistant_id) ORDER BY is_pinned DESC, update_at DESC")
    fun getDrawerFolderPaging(folderId: String): PagingSource<Int, LightConversationEntity>

    @Query("SELECT id FROM conversationentity WHERE folder_id = :folderId")
    fun getConversationIdsOfFolderFlow(folderId: String): Flow<List<String>>

    @Query("SELECT * FROM conversationentity WHERE assistant_id = :assistantId ORDER BY is_pinned DESC, update_at DESC LIMIT :limit")
    suspend fun getRecentConversationsOfAssistant(assistantId: String, limit: Int): List<ConversationEntity>

    @Query("SELECT * FROM conversationentity WHERE title LIKE '%' || :searchText || '%' ORDER BY is_pinned DESC, update_at DESC")
    fun searchConversations(searchText: String): Flow<List<ConversationEntity>>

    @Query("SELECT id, assistant_id as assistantId, title, is_pinned as isPinned, create_at as createAt, update_at as updateAt, folder_id as folderId, parent_conversation_id as parentConversationId, is_delegated_conversation as isDelegatedConversation FROM conversationentity WHERE title LIKE '%' || :searchText || '%' ORDER BY is_pinned DESC, update_at DESC")
    fun searchConversationsPaging(searchText: String): PagingSource<Int, LightConversationEntity>

    @Query("SELECT * FROM conversationentity WHERE assistant_id = :assistantId AND title LIKE '%' || :searchText || '%' ORDER BY is_pinned DESC, update_at DESC")
    fun searchConversationsOfAssistant(assistantId: String, searchText: String): Flow<List<ConversationEntity>>

    @Query("SELECT id, assistant_id as assistantId, title, is_pinned as isPinned, create_at as createAt, update_at as updateAt, folder_id as folderId, parent_conversation_id as parentConversationId, is_delegated_conversation as isDelegatedConversation FROM conversationentity WHERE assistant_id = :assistantId AND title LIKE '%' || :searchText || '%' ORDER BY is_pinned DESC, update_at DESC")
    fun searchConversationsOfAssistantPaging(assistantId: String, searchText: String): PagingSource<Int, LightConversationEntity>

    @Query("SELECT id, assistant_id as assistantId, title, is_pinned as isPinned, create_at as createAt, update_at as updateAt, folder_id as folderId, parent_conversation_id as parentConversationId, is_delegated_conversation as isDelegatedConversation FROM conversationentity WHERE assistant_id = :assistantId AND parent_conversation_id != '' ORDER BY update_at DESC")
    fun observeSubAgentConversations(assistantId: String): Flow<List<LightConversationEntity>>

    @Query("SELECT * FROM conversationentity WHERE id = :id")
    fun getConversationFlowById(id: String): Flow<ConversationEntity?>

    @Query("SELECT id FROM conversationentity")
    suspend fun getAllIds(): List<String>

    @Query("SELECT * FROM conversationentity WHERE id = :id")
    suspend fun getConversationById(id: String): ConversationEntity?

    @Query("SELECT assistant_id AS assistantId, chat_model_id AS chatModelId FROM conversationentity WHERE id = :id")
    suspend fun getModelReference(id: String): ConversationModelReference?

    @Query("SELECT assistant_id FROM conversationentity WHERE id = :id")
    suspend fun getAssistantIdOf(id: String): String?

    @Query("SELECT EXISTS(SELECT 1 FROM conversationentity WHERE id = :id)")
    suspend fun existsById(id: String): Boolean

    @Insert
    suspend fun insert(conversation: ConversationEntity)

    @Update
    suspend fun update(conversation: ConversationEntity)

    @Delete
    suspend fun delete(conversation: ConversationEntity)

    @Query("UPDATE conversationentity SET nodes = '[]' WHERE id = :id")
    suspend fun resetConversationNodes(id: String)

    @Query("DELETE FROM conversationentity WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM conversationentity")
    suspend fun deleteAll()

    @Query("SELECT * FROM conversationentity WHERE is_pinned = 1 ORDER BY update_at DESC")
    fun getPinnedConversations(): Flow<List<ConversationEntity>>

    @Query("UPDATE conversationentity SET is_pinned = :isPinned WHERE id = :id")
    suspend fun updatePinStatus(id: String, isPinned: Boolean)

    /** Toggle is_pinned atomically in a single UPDATE — avoids read→write TOCTOU. */
    @Query("UPDATE conversationentity SET is_pinned = NOT is_pinned WHERE id = :id")
    suspend fun togglePinStatus(id: String)

    @Query("UPDATE conversationentity SET folder_id = :folderId WHERE id = :id")
    suspend fun updateFolderId(id: String, folderId: String)

    /**
     * Make a sub-agent conversation independent: clear its parent link and delegated flag in one
     * statement. A full entity update would rewrite every message node, so this is the only safe
     * way to change these fields. When [clearFolder] is set, also clear an archive folder so the
     * detached chat is not left hidden there; a folder the user chose is kept.
     */
    @Query("UPDATE conversationentity SET parent_conversation_id = '', is_delegated_conversation = 0, folder_id = CASE WHEN :clearFolder THEN '' ELSE folder_id END WHERE id = :id")
    suspend fun detachSubAgentConversation(id: String, clearFolder: Boolean)

    /** Batch update folder_id for multiple conversations (empty [ids] is a no-op at the call site). */
    @Query("UPDATE conversationentity SET folder_id = :folderId WHERE id IN (:ids)")
    suspend fun updateFolderIdBatch(ids: List<String>, folderId: String)

    @Query("UPDATE conversationentity SET title = :title WHERE id = :id")
    suspend fun updateTitle(id: String, title: String)

    @Query("UPDATE conversationentity SET folder_id = '' WHERE folder_id = :folderId")
    suspend fun clearFolder(folderId: String)

    /** Number of conversations filed in [folderId] — the input to the folder delete guard. */
    @Query("SELECT COUNT(*) FROM conversationentity WHERE folder_id = :folderId")
    suspend fun countInFolder(folderId: String): Int

    /** Flow form of [countInFolder], so the guard follows conversations coming and going. */
    @Query("SELECT COUNT(*) FROM conversationentity WHERE folder_id = :folderId")
    fun countInFolderFlow(folderId: String): kotlinx.coroutines.flow.Flow<Int>

    @Query("SELECT COUNT(*) FROM conversationentity")
    suspend fun countAll(): Int

    @Query("SELECT assistant_id AS assistantId, COUNT(*) AS count FROM conversationentity GROUP BY assistant_id")
    suspend fun countByAssistant(): List<AssistantConversationCount>

    @Query(
        "SELECT strftime('%Y-%m-%d', create_at/1000, 'unixepoch', 'localtime') AS day, " +
            "COUNT(*) AS count " +
            "FROM conversationentity " +
            "WHERE create_at >= :startMillis " +
            "GROUP BY day"
    )
    suspend fun getConversationCountPerDay(startMillis: Long): List<ConversationDayCount>
}

data class ConversationDayCount(val day: String, val count: Int)

data class AssistantConversationCount(val assistantId: String, val count: Int)
