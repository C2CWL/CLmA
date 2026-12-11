package com.clma.app.data.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import com.clma.app.data.db.entity.ScheduledJobEntity
import com.clma.app.data.db.entity.sameScheduleState

@Dao
interface ScheduledJobDao {
    @Query("SELECT * FROM scheduled_jobs ORDER BY createdAtMs DESC")
    suspend fun getAll(): List<ScheduledJobEntity>

    @Query("SELECT * FROM scheduled_jobs ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<ScheduledJobEntity>>

    @Query("SELECT * FROM scheduled_jobs WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ScheduledJobEntity?

    @Query("SELECT * FROM scheduled_jobs WHERE enabled = 1")
    suspend fun getEnabled(): List<ScheduledJobEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(job: ScheduledJobEntity)

    @Update
    suspend fun update(job: ScheduledJobEntity)

    /** A stale timed worker must not overwrite a routine whose trigger type changed. */
    @Transaction
    suspend fun updateIfSameScheduleType(job: ScheduledJobEntity): Boolean {
        val current = getById(job.id) ?: return false
        if (current.scheduleType != job.scheduleType) return false
        // A running task can finish after the user switches its model.
        update(job.copy(modelId = current.modelId))
        return true
    }

    @Query("UPDATE scheduled_jobs SET modelId = :modelId WHERE id = :id AND mode = 'llm' AND scheduleType != 'event'")
    suspend fun setModel(id: String, modelId: String?): Int

    @Query("UPDATE scheduled_jobs SET enabled = :enabled WHERE id = :id AND scheduleType != 'event'")
    suspend fun setEnabled(id: String, enabled: Boolean): Int

    /** Recovery must not replace a concurrent edit, pause, or live cursor advance. */
    @Transaction
    suspend fun updateIfUnchanged(expected: ScheduledJobEntity, updated: ScheduledJobEntity): Boolean {
        val current = getById(expected.id) ?: return false
        if (!expected.sameScheduleState(current)) return false
        update(updated.copy(modelId = current.modelId))
        return true
    }

    @Delete
    suspend fun delete(job: ScheduledJobEntity)

    @Query("DELETE FROM scheduled_jobs WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM scheduled_jobs WHERE " +
           "(:tag IS NULL OR (',' || COALESCE(tags,'') || ',') LIKE '%,' || :tag || ',%') AND " +
           "(:mode IS NULL OR mode = :mode) AND " +
           "(:enabledOrNull IS NULL OR enabled = :enabledOrNull) " +
           "ORDER BY createdAtMs DESC")
    suspend fun listFiltered(tag: String?, mode: String?, enabledOrNull: Boolean?): List<ScheduledJobEntity>
}
