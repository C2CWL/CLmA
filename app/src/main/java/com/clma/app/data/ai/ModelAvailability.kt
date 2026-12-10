// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/thread-model.ts, server/automatic-recovery.ts, server/image-generation.ts
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
// Adapted third-party code. See the repository’s third-party attribution for this file.

package com.clma.app.data.ai

import com.clma.ai.provider.Modality
import com.clma.ai.provider.Model
import com.clma.ai.provider.ModelType
import com.clma.ai.provider.ProviderSetting
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.findModelById
import com.clma.app.data.datastore.findProvider
import kotlin.uuid.Uuid

internal fun Settings.isEnabledModel(model: Model): Boolean =
    model.findProvider(providers, checkOverwrite = false)?.enabled == true &&
        model.findProvider(providers)?.enabled == true

private fun Model.canGenerateImages(): Boolean =
    type == ModelType.IMAGE || Modality.IMAGE in outputModalities

internal fun Settings.availableImageBackup(id: Uuid?, primaryId: Uuid?): Model? =
    findModelById(id)?.takeIf {
        it.id != primaryId && it.canGenerateImages() && isEnabledModel(it) &&
            when (it.findProvider(providers)) {
                is ProviderSetting.OpenAI, is ProviderSetting.Google, is ProviderSetting.Grok -> true
                else -> false
            }
    }
