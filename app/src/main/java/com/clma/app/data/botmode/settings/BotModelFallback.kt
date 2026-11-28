// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/thread-model.ts, server/automatic-recovery.ts, server/image-generation.ts
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.

package com.clma.app.data.botmode.settings

import com.clma.ai.provider.Modality
import com.clma.ai.provider.Model
import com.clma.ai.provider.ModelAbility
import com.clma.ai.provider.ModelType
import com.clma.app.data.datastore.DEFAULT_AUTO_MODEL_ID
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.findModelById
import com.clma.app.data.datastore.findProvider
import com.clma.app.data.model.Assistant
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

internal fun Model.fallbackLabel(): String = displayName.ifBlank { modelId }
