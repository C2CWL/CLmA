package com.clma.app.data.repository

import com.clma.app.data.db.dao.ScheduledJobDao
import com.clma.app.data.db.entity.ScheduledJobEntity
import kotlinx.coroutines.flow.Flow

class ScheduledJobRepository(
    private val dao: ScheduledJobDao,
) {
    suspend fun getAll(): List<ScheduledJobEntity> = dao.getAll()
    fun observeAll(): Flow<List<ScheduledJobEntity>> = dao.observeAll()
    suspend fun getById(id: String): ScheduledJobEntity? = dao.getById(id)
    suspend fun getEnabled(): List<ScheduledJobEntity> = dao.getEnabled()
    suspend fun upsert(job: ScheduledJobEntity) = dao.upsert(job)
    suspend fun setModel(id: String, modelId: String?): Boolean = dao.setModel(id, modelId) == 1
    suspend fun setEnabled(id: String, enabled: Boolean): Boolean = dao.setEnabled(id, enabled) == 1
    suspend fun updateIfSameScheduleType(job: ScheduledJobEntity): Boolean = dao.updateIfSameScheduleType(job)
    suspend fun updateIfUnchanged(expected: ScheduledJobEntity, updated: ScheduledJobEntity): Boolean =
        dao.updateIfUnchanged(expected, updated)
    suspend fun deleteById(id: String) {
        dao.deleteById(id)
    }
    suspend fun listFiltered(tag: String?, mode: String?, enabled: Boolean?): List<ScheduledJobEntity> =
        dao.listFiltered(tag, mode, enabled)
}
