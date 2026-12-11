package com.clma.app.data.ai

import com.clma.ai.provider.Model
import com.clma.ai.provider.ModelType
import com.clma.ai.provider.ProviderSetting
import com.clma.app.data.datastore.DEFAULT_AUTO_MODEL_ID
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.findModelById
import com.clma.app.data.datastore.findProvider
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

internal fun Settings.scheduledJobModel(id: String): Model? =
    Uuid.parseOrNull(id)?.let { findModelById(it) }?.takeIf {
        it.id != DEFAULT_AUTO_MODEL_ID && it.type == ModelType.CHAT && isEnabledModel(it)
    }

internal fun Settings.scheduledJobModelProviders(): List<ProviderSetting> =
    providers.mapNotNull { provider ->
        val models = provider.models.filter { scheduledJobModel(it.id.toString()) != null }
        provider.copyProvider(models = models).takeIf { models.isNotEmpty() }
    }

internal fun Settings.scheduledJobModelLabel(id: String): String? =
    scheduledJobModel(id)?.let { model ->
        val name = model.displayName.ifBlank { model.modelId }
        val provider = model.findProvider(providers)?.name.orEmpty()
        if (provider.isBlank()) name else "$name · $provider"
    }

/** A pin only applies to execution of a scheduled job, not a later interactive turn in its history. */
internal object ScheduledJobModelPins {
    private val active = ConcurrentHashMap<Uuid, String>()

    operator fun get(conversationId: Uuid): String? = active[conversationId]

    fun add(conversationId: Uuid, modelId: String) {
        active[conversationId] = modelId
    }

    fun remove(conversationId: Uuid) {
        active.remove(conversationId)
    }
}
