// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/AutomaticRecoverySettings.tsx, src/components/ImageGenerationSettings.tsx, src/locales/zh.json
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
// Adapted third-party code. See the repository’s third-party attribution for this file.
package com.clma.app.ui.pages.bot.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.clma.ai.provider.ModelType
import com.clma.ai.provider.ProviderSetting
import com.clma.app.R
import com.clma.app.data.botmode.settings.BotProfile
import com.clma.app.data.botmode.settings.BotProfileStore
import com.clma.app.data.botmode.settings.chatBackupIds
import com.clma.app.data.botmode.settings.fallbackLabel
import com.clma.app.data.datastore.DEFAULT_AUTO_MODEL_ID
import com.clma.app.data.datastore.findModelById
import com.clma.app.ui.pages.bot.BotButton
import com.clma.app.ui.pages.chat.botmode.BotModelPickerButton
import kotlin.uuid.Uuid
import top.yukonga.miuix.kmp.basic.Text as MiuixText

@Composable
internal fun BotFallbackSettings(
    botId: Uuid,
    providers: List<ProviderSetting>,
    profile: BotProfile,
    store: BotProfileStore,
) {
    val save = rememberBotSettingsSaver()
    val enabledProviders = providers.filter { it.enabled }
    MiuixText(stringResource(R.string.bot_fallback_chat_help))
    profile.additionalBackupModelIds.forEach { id ->
        val label = providers.findModelById(id)?.fallbackLabel()
            ?: stringResource(R.string.bot_fallback_unknown, id.toString())
        BotButton(onClick = {
            save {
                store.update(botId.toString()) {
                    it.copy(additionalBackupModelIds = it.additionalBackupModelIds - id)
                }
            }
        }) {
            MiuixText(stringResource(R.string.bot_fallback_remove_chat, label))
        }
    }
    BotModelPickerButton(
        modelId = null,
        modelLabel = stringResource(R.string.bot_fallback_add_chat),
        providers = enabledProviders,
        onSelect = { model ->
            if (model.id != DEFAULT_AUTO_MODEL_ID) {
                save {
                    store.update(botId.toString()) {
                        if (model.id in it.chatBackupIds()) it
                        else it.copy(additionalBackupModelIds = it.additionalBackupModelIds + model.id)
                    }
                }
            }
        },
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        MiuixText(stringResource(R.string.bot_fallback_image), Modifier.weight(1f))
        val imageLabel = profile.imageBackupModelId?.let { id ->
            providers.findModelById(id)?.fallbackLabel()
                ?: stringResource(R.string.bot_fallback_unknown, id.toString())
        }
        BotModelPickerButton(
            modelId = profile.imageBackupModelId,
            modelLabel = imageLabel ?: stringResource(R.string.bot_fallback_image_none),
            providers = enabledProviders,
            modelType = ModelType.IMAGE,
            onSelect = { model ->
                save { store.update(botId.toString()) { it.copy(imageBackupModelId = model.id) } }
            },
        )
    }
    MiuixText(stringResource(R.string.bot_fallback_image_help))
    if (profile.imageBackupModelId != null) {
        BotButton(onClick = {
            save { store.update(botId.toString()) { it.copy(imageBackupModelId = null) } }
        }) {
            MiuixText(stringResource(R.string.bot_quota_clear_backup))
        }
    }
}
