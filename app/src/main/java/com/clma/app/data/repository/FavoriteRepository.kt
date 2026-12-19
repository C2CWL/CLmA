package com.clma.app.data.repository

import kotlinx.coroutines.flow.Flow
import com.clma.app.data.db.dao.FavoriteDAO
import com.clma.app.data.db.entity.FavoriteEntity
import com.clma.app.data.favorite.NodeFavoriteAdapter
import com.clma.app.data.model.FavoriteType
import com.clma.app.data.model.NodeFavoriteTarget
import kotlin.uuid.Uuid

class FavoriteRepository(
    private val dao: FavoriteDAO,
) {
    suspend fun owners(ids: Set<Uuid>): Map<String, Uuid?> = ids.chunked(900)
        .flatMap { chunk -> dao.owners(chunk.map { it.toString() }) }
        .associate { row -> row.id to runCatching { Uuid.parse(row.assistantId) }.getOrNull() }

    suspend fun take(id: String, refKey: String) = dao.take(id, refKey)

    suspend fun restore(entity: FavoriteEntity) = dao.restore(entity) != -1L

    fun listAll(): Flow<List<FavoriteEntity>> = dao.listAll()

    fun listByType(type: FavoriteType): Flow<List<FavoriteEntity>> = dao.listByType(type.value)

    suspend fun getByRefKey(refKey: String): FavoriteEntity? = dao.getByRefKey(refKey)

    suspend fun existsByRefKey(refKey: String): Boolean = dao.existsByRefKey(refKey)

    suspend fun deleteByRefKey(refKey: String): Int = dao.deleteByRefKey(refKey)

    suspend fun deleteById(id: String): Int = dao.deleteById(id)

    suspend fun deleteByIds(ids: Set<String>): Int = dao.deleteByIds(ids)

    suspend fun nodeExists(conversationId: Uuid, nodeId: Uuid): Boolean =
        dao.nodeExists(conversationId.toString(), nodeId.toString())

    suspend fun upsert(entity: FavoriteEntity) = dao.upsert(entity)

    suspend fun addNodeFavorite(target: NodeFavoriteTarget): FavoriteEntity {
        val refKey = NodeFavoriteAdapter.buildRefKey(target)
        val existing = dao.getByRefKey(refKey)
        val favorite = NodeFavoriteAdapter.buildFavoriteEntity(
            target = target,
            existing = existing,
        )
        dao.upsert(favorite)
        return favorite
    }

    suspend fun removeNodeFavorite(conversationId: Uuid, nodeId: Uuid): Int {
        return dao.deleteByRefKey(NodeFavoriteAdapter.buildRefKey(conversationId.toString(), nodeId.toString()))
    }

    suspend fun isNodeFavorited(conversationId: Uuid, nodeId: Uuid): Boolean {
        return dao.existsByRefKey(NodeFavoriteAdapter.buildRefKey(conversationId.toString(), nodeId.toString()))
    }
}
