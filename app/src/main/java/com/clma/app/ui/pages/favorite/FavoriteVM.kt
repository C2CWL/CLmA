package com.clma.app.ui.pages.favorite

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import com.clma.app.data.assistant.activeLibraryIsBot
import com.clma.app.data.assistant.isBotAssistantId
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.db.entity.FavoriteEntity
import com.clma.app.data.favorite.NodeFavoriteAdapter
import com.clma.app.data.model.FavoriteType
import com.clma.app.data.repository.FavoriteRepository
import kotlin.uuid.Uuid

data class NodeFavoriteListItem(
    val id: String,
    val refKey: String,
    val conversationId: Uuid,
    val nodeId: Uuid,
    val conversationTitle: String,
    val preview: String,
    val createdAt: Long,
)

@OptIn(ExperimentalCoroutinesApi::class)
class FavoriteVM(
    private val favoriteRepository: FavoriteRepository,
    private val settingsStore: SettingsStore,
) : ViewModel() {
    // Favorites are global records; the list only shows the active library's (classic vs Bot).
    // A favorite whose conversation is gone keeps showing in classic mode, as before.
    val nodeFavorites = combine(
        favoriteRepository.listByType(FavoriteType.NODE),
        settingsStore.settingsFlow,
    ) { favorites, settings -> favorites to settings }
        .mapLatest { (favorites, settings) ->
            val bot = settings.activeLibraryIsBot()
            val entries = favorites.mapNotNull { entity ->
                NodeFavoriteAdapter.decodeRef(entity)?.let { entity to it }
            }
            val owners = favoriteRepository.owners(entries.mapTo(mutableSetOf()) { it.second.conversationId })
            entries.mapNotNull { (entity, ref) ->
                val owner = owners[ref.conversationId.toString()]
                val isBot = owner != null && settings.isBotAssistantId(owner)
                if (isBot != bot) return@mapNotNull null
                val meta = NodeFavoriteAdapter.decodeMeta(entity)

                NodeFavoriteListItem(
                    id = entity.id,
                    refKey = entity.refKey,
                    conversationId = ref.conversationId,
                    nodeId = ref.nodeId,
                    conversationTitle = meta?.title.orEmpty(),
                    preview = meta?.previewText ?: "",
                    createdAt = entity.createdAt,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    suspend fun sourceExists(item: NodeFavoriteListItem): Boolean =
        favoriteRepository.nodeExists(item.conversationId, item.nodeId)

    suspend fun removeFavorites(ids: Set<String>) = favoriteRepository.deleteByIds(ids)

    suspend fun removeFavorite(item: NodeFavoriteListItem) = favoriteRepository.take(item.id, item.refKey)

    suspend fun restoreFavorite(entity: FavoriteEntity) = favoriteRepository.restore(entity)
}
