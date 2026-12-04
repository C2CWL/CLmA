package com.clma.app.ui.pages.assistant.detail

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import com.clma.app.ui.theme.SettingsSwitch as Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.ai.provider.Modality
import com.clma.ai.provider.ModelType
import com.clma.ai.provider.ProviderSetting
import com.clma.app.R
import com.clma.app.data.ai.transformers.supportsVideoTranscription
import com.clma.app.data.model.MediaReadingSettings
import com.clma.app.ui.components.ai.ModelSelector
import com.clma.app.ui.components.ui.Select
import com.clma.app.ui.components.ui.SettingSlider
import com.clma.app.ui.components.ui.parseIntInRange
import com.clma.app.ui.components.ui.snapToInt
import com.clma.llamacpp.LlamaCppCatalog
import com.clma.locallm.LocalRuntime
import com.clma.locallm.LocalRuntimePreferences
import org.koin.compose.koinInject

@Composable
internal fun MediaReadingControls(
    settings: MediaReadingSettings,
    providers: List<ProviderSetting>,
    localVisionEnabled: Boolean,
    onUpdate: ((MediaReadingSettings) -> MediaReadingSettings) -> Unit,
) {
    val limits = settings.bounded()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.media_reading_settings), style = MaterialTheme.typography.titleMedium)
        MediaReadingSlider(R.string.media_reading_frame_limit, limits.maxFrames, 1f..12f) { value ->
            onUpdate { it.copy(maxFrames = value) }
        }
        MediaReadingSlider(R.string.media_reading_scene_change, limits.sceneThreshold, 1f..50f) { value ->
            onUpdate { it.copy(sceneThreshold = value) }
        }
        MediaReadingSlider(R.string.media_reading_similarity, limits.similarityThreshold, 0f..50f) { value ->
            onUpdate { it.copy(similarityThreshold = value) }
        }
        MediaReadingSlider(R.string.media_reading_time_limit, limits.timeoutSeconds, 10f..180f) { value ->
            onUpdate { it.copy(timeoutSeconds = value) }
        }

        if (localVisionEnabled) {
            val preferences = koinInject<LocalRuntimePreferences>()
            val installedFlow = remember(preferences) { preferences.installedModelsFlow(LocalRuntime.LlamaCpp) }
            val installed by installedFlow.collectAsStateWithLifecycle(initialValue = emptyMap())
            val models = LlamaCppCatalog.ENTRIES.filter { it.projectorFile != null && it.file in installed }
            Text(stringResource(R.string.media_reading_vision_model))
            Select(
                options = listOf(null) + models.map { it.file },
                selectedOption = limits.visionModelFile,
                onOptionSelected = { file -> onUpdate { it.copy(visionModelFile = file) } },
                optionToString = { file ->
                    if (file == null) stringResource(R.string.media_reading_vision_auto)
                    else models.firstOrNull { it.file == file }?.displayName ?: file
                },
            )
            MediaReadingSwitch(R.string.media_reading_automatic_vision, limits.autoLocalVision) { enabled ->
                onUpdate { it.copy(autoLocalVision = enabled) }
            }
        }

        Text(stringResource(R.string.media_reading_video_vision_model))
        Text(stringResource(R.string.media_reading_video_vision_model_desc), style = MaterialTheme.typography.bodySmall)
        val visionProviders = remember(providers) {
            providers.filter { it.enabled && it !is ProviderSetting.LlamaCppLocal }.mapNotNull { provider ->
                val models = provider.models.filter { model ->
                    val target = model.providerOverwrite ?: provider
                    target.enabled && target !is ProviderSetting.LlamaCppLocal && Modality.IMAGE in model.inputModalities
                }
                provider.copyProvider(models = models).takeIf { models.isNotEmpty() }
            }
        }
        ModelSelector(
            modelId = limits.videoVisionModelId,
            providers = visionProviders,
            type = ModelType.CHAT,
            allowClear = true,
            onSelect = { model -> onUpdate { it.copy(videoVisionModelId = model.id.takeIf { model.modelId.isNotBlank() }) } },
        )

        MediaReadingSwitch(R.string.media_reading_transcribe, limits.transcribe) { enabled ->
            onUpdate { it.copy(transcribe = enabled) }
        }
        if (limits.transcribe) {
            Text(stringResource(R.string.media_reading_audio_model))
            Text(stringResource(R.string.media_reading_audio_model_desc), style = MaterialTheme.typography.bodySmall)
            val audioProviders = remember(providers) {
                providers.filter { it.enabled }.mapNotNull { provider ->
                    val models = provider.models.filter { model ->
                        val target = model.providerOverwrite ?: provider
                        target.enabled && supportsVideoTranscription(target, model)
                    }
                    provider.copyProvider(models = models).takeIf { models.isNotEmpty() }
                }
            }
            ModelSelector(
                modelId = limits.audioModelId,
                providers = audioProviders,
                type = ModelType.CHAT,
                allowClear = true,
                onSelect = { model -> onUpdate { it.copy(audioModelId = model.id.takeIf { model.modelId.isNotBlank() }) } },
            )
            MediaReadingSlider(R.string.media_reading_audio_segments, limits.maxAudioSegments, 1f..6f) { value ->
                onUpdate { it.copy(maxAudioSegments = value) }
            }
        }
    }
}

@Composable
private fun MediaReadingSlider(@StringRes label: Int, current: Int, range: ClosedFloatingPointRange<Float>, update: (Int) -> Unit) {
    val title = stringResource(label)
    Text(title)
    SettingSlider(
        title = title,
        value = current.toFloat(),
        valueRange = range,
        onValueChange = { update(it.toInt()) },
        valueLabel = { it.toInt().toString() },
        parseInput = { parseIntInRange(it, range) },
        snap = { snapToInt(it, range) },
    )
}

@Composable
private fun MediaReadingSwitch(@StringRes label: Int, checked: Boolean, update: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = update)
    }
}
