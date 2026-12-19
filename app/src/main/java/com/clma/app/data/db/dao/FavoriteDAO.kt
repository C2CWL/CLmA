package com.clma.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import com.clma.app.data.db.entity.FavoriteEntity

data class FavoriteOwner(val id: String, val assistantId: String)

@Dao
interface FavoriteDAO {
    @Query("SELECT id, assistant_id AS assistantId FROM conversationentity WHERE id IN (:ids)")
    suspend fun owners(ids: List<String>): List<FavoriteOwner>

    @Transaction
    suspend fun take(id: String, refKey: String): FavoriteEntity? {
        val entity = getByRefKey(refKey) ?: return null
        return entity.takeIf { it.id == id && deleteById(id) == 1 }
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun restore(entity: FavoriteEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(favorite: FavoriteEntity)

    @Query("SELECT * FROM favorites ORDER BY created_at DESC")
    fun listAll(): Flow<List<FavoriteEntity>>

    @Query("SELECT * FROM favorites WHERE type = :type ORDER BY created_at DESC")
    fun listByType(type: String): Flow<List<FavoriteEntity>>

    @Query("SELECT ref_key FROM favorites WHERE type = :type")
    suspend fun getRefKeysByType(type: String): List<String>

    @Query("SELECT substr(ref_key, length('node:' || :conversationId || ':') + 1) FROM favorites WHERE ref_key LIKE 'node:' || :conversationId || ':%'")
    suspend fun getFavoriteNodeIdsOfConversation(conversationId: String): List<String>

    @Query("SELECT * FROM favorites WHERE ref_key = :refKey LIMIT 1")
    suspend fun getByRefKey(refKey: String): FavoriteEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE ref_key = :refKey)")
    suspend fun existsByRefKey(refKey: String): Boolean

    @Query("DELETE FROM favorites WHERE ref_key = :refKey")
    suspend fun deleteByRefKey(refKey: String): Int

    @Query("DELETE FROM favorites WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query("SELECT EXISTS(SELECT 1 FROM message_node WHERE conversation_id = :conversationId AND id = :nodeId)")
    suspend fun nodeExists(conversationId: String, nodeId: String): Boolean

    @Query("DELETE FROM favorites WHERE id IN (:ids)")
    suspend fun deleteChunk(ids: List<String>): Int

    @Transaction
    suspend fun deleteByIds(ids: Set<String>): Int {
        // Stay below SQLite's 999 bind parameter limit even when selecting all.
        return ids.chunked(900).sumOf { deleteChunk(it) }
    }
}
