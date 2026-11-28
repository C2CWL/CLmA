// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/thread-model.ts, server/automatic-recovery.ts, server/image-generation.ts
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.

package com.clma.app.data.botmode.settings

import com.clma.ai.provider.Modality
import com.clma.ai.provider.Model
import com.clma.ai.provider.ModelAbility
import com.clma.ai.provider.ModelType
import com.clma.ai.util.HttpException
import com.clma.ai.util.HttpFailureMetadata
import com.clma.app.data.datastore.DEFAULT_AUTO_MODEL_ID
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.findModelById
import com.clma.app.data.datastore.findProvider
import com.clma.app.data.model.Assistant
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid

internal fun Settings.isEnabledModel(model: Model): Boolean =
    model.findProvider(providers, checkOverwrite = false)?.enabled == true &&
        model.findProvider(providers)?.enabled == true

internal fun Settings.availableBotChatModel(id: Uuid?): Model? =
    findModelById(id)?.takeIf { it.type == ModelType.CHAT && isEnabledModel(it) }

internal fun resolveBotChatModel(settings: Settings, bot: Assistant, conversationModelId: Uuid?): Model? =
    listOfNotNull(conversationModelId, bot.chatModelId, settings.chatModelId)
        .firstNotNullOfOrNull(settings::availableBotChatModel)

internal fun Model.canReplaceForBotChat(primary: Model): Boolean =
    type == ModelType.CHAT && id != DEFAULT_AUTO_MODEL_ID &&
        inputModalities.containsAll(primary.inputModalities) &&
        outputModalities.containsAll(primary.outputModalities) &&
        (ModelAbility.TOOL !in primary.abilities || ModelAbility.TOOL in abilities) &&
        tools.containsAll(primary.tools)

internal fun Model.canGenerateBotImages(): Boolean =
    type == ModelType.IMAGE || Modality.IMAGE in outputModalities

internal fun BotProfile.chatBackupIds(): List<Uuid> =
    (listOfNotNull(backupModelId) + additionalBackupModelIds).distinct()

internal fun Settings.nextBotChatBackup(profile: BotProfile, primary: Model, tried: Set<Uuid>): Model? =
    profile.chatBackupIds().asSequence()
        .filter { it != primary.id && it !in tried }
        .mapNotNull { availableBotChatModel(it) }
        .firstOrNull { it.canReplaceForBotChat(primary) }

internal fun Throwable.isBotStartupRefusal(image: Boolean = false): Boolean {
    if (this is CancellationException) return false
    val failures = generateSequence(this) { it.cause }.take(16).toList()
    if (failures.any { it is CancellationException }) return false
    val metadata = failures.flatMap { it.suppressed.filterIsInstance<HttpFailureMetadata>() }
    if (metadata.any { it.outputStarted }) return false
    val status = metadata.firstOrNull()?.status
        ?: failures.filterIsInstance<HttpException>().firstNotNullOfOrNull { it.statusCode }
    return status == 401 || status == 402 || status == 429 ||
        (if (image) status == 403 else status == 404)
}

internal fun Model.fallbackLabel(): String = displayName.ifBlank { modelId }
