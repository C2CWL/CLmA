package com.clma.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.clma.app.data.db.entity.ConversationProgressEntity

@Dao
interface ConversationProgressDAO {
    @Query("SELECT * FROM conversation_progress WHERE conversation_id = :conversationId")
    suspend fun getByConversationId(conversationId: String): ConversationProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progress: ConversationProgressEntity)

    @Query("DELETE FROM conversation_progress WHERE conversation_id = :conversationId")
    suspend fun deleteByConversationId(conversationId: String)
}
