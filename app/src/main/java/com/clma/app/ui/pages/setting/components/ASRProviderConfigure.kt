package com.clma.app.ui.pages.setting.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.clma.asr.ASRProviderSetting
import com.clma.app.R
import com.clma.app.ui.components.ui.FormItem
import com.clma.app.ui.components.ui.OutlinedNumberInput

@Composable
fun ASRProviderConfigure(
    setting: ASRProviderSetting,
    modifier: Modifier = Modifier,
    onValueChange: (ASRProviderSetting) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.verticalScroll(rememberScrollState())
    ) {
        FormItem(
            label = { Text(stringResource(R.string.setting_asr_configure_provider_type)) },
            description = { Text(stringResource(R.string.setting_asr_configure_provider_type_desc)) }
        ) {
            OutlinedTextField(
                value = when (setting) {
                    is ASRProviderSetting.OpenAIRealtime -> "OpenAI Realtime"
                    is ASRProviderSetting.DashScope -> "DashScope"
                    is ASRProviderSetting.Volcengine -> "Volcengine"
                    is ASRProviderSetting.MiMo -> "MiMo"
                    is ASRProviderSetting.Step -> "Step"
                    is ASRProviderSetting.DashScopeStreaming -> "DashScope Streaming"
                },
                onValueChange = {},
                readOnly = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        FormItem(
            label = { Text(stringResource(R.string.setting_asr_configure_name)) },
            description = { Text(stringResource(R.string.setting_asr_configure_name_desc)) }
        ) {
            val fieldLabel = stringResource(R.string.setting_asr_configure_name)
            ProviderFilledTextField(
                value = setting.name,
                onValueChange = { onValueChange(setting.copyProvider(name = it)) },
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
                label = "",
                maxLines = Int.MAX_VALUE,
                placeholder = "OpenAI Realtime"
            )
        }

        when (setting) {
            is ASRProviderSetting.OpenAIRealtime -> OpenAIRealtimeASRConfiguration(setting, onValueChange)
            is ASRProviderSetting.DashScope -> DashScopeASRConfiguration(setting, onValueChange)
            is ASRProviderSetting.Volcengine -> VolcengineASRConfiguration(setting, onValueChange)
            is ASRProviderSetting.MiMo -> MiMoASRConfiguration(setting, onValueChange)
            is ASRProviderSetting.Step -> StepASRConfiguration(setting, onValueChange)
            is ASRProviderSetting.DashScopeStreaming -> DashScopeStreamingASRConfiguration(setting, onValueChange)
        }
    }
}

@Composable
private fun OpenAIRealtimeASRConfiguration(
    setting: ASRProviderSetting.OpenAIRealtime,
    onValueChange: (ASRProviderSetting) -> Unit
) {
    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_api_key)) },
        description = { Text(stringResource(R.string.setting_asr_configure_openai_api_key_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_api_key)
        ProviderFilledTextField(
            value = setting.apiKey,
            onValueChange = { onValueChange(setting.copy(apiKey = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "sk-..."
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_websocket_url)) },
        description = { Text(stringResource(R.string.setting_asr_configure_openai_websocket_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_websocket_url)
        ProviderFilledTextField(
            value = setting.websocketUrl,
            onValueChange = { onValueChange(setting.copy(websocketUrl = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "wss://api.openai.com/v1/realtime?intent=transcription"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_model)) },
        description = { Text(stringResource(R.string.setting_asr_configure_model_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_model)
        ProviderFilledTextField(
            value = setting.model,
            onValueChange = { onValueChange(setting.copy(model = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "gpt-4o-transcribe"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_language)) },
        description = { Text(stringResource(R.string.setting_asr_configure_language_iso_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_language)
        ProviderFilledTextField(
            value = setting.language,
            onValueChange = { onValueChange(setting.copy(language = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "auto"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_prompt)) },
        description = { Text(stringResource(R.string.setting_asr_configure_prompt_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_prompt)
        ProviderFilledTextField(
            value = setting.prompt,
            onValueChange = { onValueChange(setting.copy(prompt = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            minLines = 2,
            placeholder = stringResource(R.string.ui_optional)
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_vad_threshold)) },
        description = { Text(stringResource(R.string.setting_asr_configure_vad_desc)) }
    ) {
        OutlinedNumberInput(
            value = setting.vadThreshold,
            onValueChange = { value ->
                if (value in 0.0f..1.0f) {
                    onValueChange(setting.copy(vadThreshold = value))
                }
            },
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.setting_asr_configure_vad_threshold)
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_prefix_padding)) },
        description = { Text(stringResource(R.string.setting_asr_configure_prefix_padding_desc)) }
    ) {
        OutlinedNumberInput(
            value = setting.prefixPaddingMs,
            onValueChange = { value ->
                if (value in 0..2000) {
                    onValueChange(setting.copy(prefixPaddingMs = value))
                }
            },
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.setting_asr_configure_prefix_padding)
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_silence_duration)) },
        description = { Text(stringResource(R.string.setting_asr_configure_silence_duration_desc)) }
    ) {
        OutlinedNumberInput(
            value = setting.silenceDurationMs,
            onValueChange = { value ->
                if (value in 100..5000) {
                    onValueChange(setting.copy(silenceDurationMs = value))
                }
            },
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.setting_asr_configure_silence_duration)
        )
    }
}

@Composable
private fun DashScopeASRConfiguration(
    setting: ASRProviderSetting.DashScope,
    onValueChange: (ASRProviderSetting) -> Unit
) {
    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_api_key)) },
        description = { Text(stringResource(R.string.setting_asr_configure_dashscope_api_key_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_api_key)
        ProviderFilledTextField(
            value = setting.apiKey,
            onValueChange = { onValueChange(setting.copy(apiKey = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "sk-..."
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_websocket_url)) },
        description = { Text(stringResource(R.string.setting_asr_configure_dashscope_websocket_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_websocket_url)
        ProviderFilledTextField(
            value = setting.websocketUrl,
            onValueChange = { onValueChange(setting.copy(websocketUrl = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "wss://dashscope.aliyuncs.com/api-ws/v1/realtime"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_model)) },
        description = { Text(stringResource(R.string.setting_asr_configure_model_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_model)
        ProviderFilledTextField(
            value = setting.model,
            onValueChange = { onValueChange(setting.copy(model = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "qwen3-asr-flash-realtime-2026-02-10"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_language)) },
        description = { Text(stringResource(R.string.setting_asr_configure_language_iso_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_language)
        ProviderFilledTextField(
            value = setting.language,
            onValueChange = { onValueChange(setting.copy(language = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "zh"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_vad_threshold)) },
        description = { Text(stringResource(R.string.setting_asr_configure_dashscope_vad_desc)) }
    ) {
        OutlinedNumberInput(
            value = setting.vadThreshold,
            onValueChange = { value ->
                if (value in -1.0f..1.0f) {
                    onValueChange(setting.copy(vadThreshold = value))
                }
            },
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.setting_asr_configure_vad_threshold)
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_silence_duration)) },
        description = { Text(stringResource(R.string.setting_asr_configure_silence_duration_desc)) }
    ) {
        OutlinedNumberInput(
            value = setting.silenceDurationMs,
            onValueChange = { value ->
                if (value in 200..6000) {
                    onValueChange(setting.copy(silenceDurationMs = value))
                }
            },
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.setting_asr_configure_silence_duration)
        )
    }
}

@Composable
private fun VolcengineASRConfiguration(
    setting: ASRProviderSetting.Volcengine,
    onValueChange: (ASRProviderSetting) -> Unit
) {
    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_api_key)) },
        description = { Text(stringResource(R.string.setting_asr_configure_volcengine_api_key_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_api_key)
        ProviderFilledTextField(
            value = setting.apiKey,
            onValueChange = { onValueChange(setting.copy(apiKey = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "your-api-key"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_websocket_url)) },
        description = { Text(stringResource(R.string.setting_asr_configure_volcengine_websocket_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_websocket_url)
        ProviderFilledTextField(
            value = setting.websocketUrl,
            onValueChange = { onValueChange(setting.copy(websocketUrl = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "wss://openspeech.bytedance.com/api/v3/sauc/bigmodel_async"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_resource_id)) },
        description = { Text(stringResource(R.string.setting_asr_configure_resource_id_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_resource_id)
        ProviderFilledTextField(
            value = setting.resourceId,
            onValueChange = { onValueChange(setting.copy(resourceId = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "volc.seedasr.sauc.duration"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_language)) },
        description = { Text(stringResource(R.string.setting_asr_configure_language_code_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_language)
        ProviderFilledTextField(
            value = setting.language,
            onValueChange = { onValueChange(setting.copy(language = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "auto"
        )
    }
    FormItem(
        label = { Text(stringResource(R.string.setting_page_asr_silence_duration)) },
        description = { Text(stringResource(R.string.setting_page_asr_silence_duration_desc)) },
    ) {
        OutlinedNumberInput(
            value = setting.silenceDurationMs,
            onValueChange = { value ->
                if (value in 300..5000) onValueChange(setting.copy(silenceDurationMs = value))
            },
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.setting_page_asr_milliseconds),
        )
    }

}

@Composable
private fun MiMoASRConfiguration(
    setting: ASRProviderSetting.MiMo,
    onValueChange: (ASRProviderSetting) -> Unit
) {
    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_api_key)) },
        description = { Text(stringResource(R.string.setting_asr_configure_mimo_api_key_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_api_key)
        ProviderFilledTextField(
            value = setting.apiKey,
            onValueChange = { onValueChange(setting.copy(apiKey = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "sk-... or tp-..."
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_base_url)) },
        description = { Text(stringResource(R.string.setting_asr_configure_mimo_base_url_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_base_url)
        ProviderFilledTextField(
            value = setting.baseUrl,
            onValueChange = { onValueChange(setting.copy(baseUrl = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "https://api.xiaomimimo.com/v1"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_model)) },
        description = { Text(stringResource(R.string.setting_asr_configure_mimo_model_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_model)
        ProviderFilledTextField(
            value = setting.model,
            onValueChange = { onValueChange(setting.copy(model = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "mimo-v2.5-asr"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_language)) },
        description = { Text(stringResource(R.string.setting_asr_configure_mimo_language_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_language)
        ProviderFilledTextField(
            value = setting.language,
            onValueChange = { onValueChange(setting.copy(language = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "auto"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_sample_rate)) },
        description = { Text(stringResource(R.string.setting_asr_configure_mimo_sample_rate_desc)) }
    ) {
        OutlinedNumberInput(
            value = setting.sampleRate,
            onValueChange = { value ->
                if (value in 8000..48000) {
                    onValueChange(setting.copy(sampleRate = value))
                }
            },
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.ui_sample_rate)
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_segment_duration)) },
        description = { Text(stringResource(R.string.setting_asr_configure_mimo_segment_desc)) }
    ) {
        OutlinedNumberInput(
            value = setting.segmentDurationSec,
            onValueChange = { value ->
                if (value in 0..300) {
                    onValueChange(setting.copy(segmentDurationSec = value))
                }
            },
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.ui_segment)
        )
    }
}

@Composable
private fun StepASRConfiguration(
    setting: ASRProviderSetting.Step,
    onValueChange: (ASRProviderSetting) -> Unit
) {
    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_api_key)) },
        description = { Text(stringResource(R.string.setting_asr_configure_step_api_key_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_api_key)
        ProviderFilledTextField(
            value = setting.apiKey,
            onValueChange = { onValueChange(setting.copy(apiKey = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "your-stepfun-api-key"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_base_url)) },
        description = { Text(stringResource(R.string.setting_asr_configure_step_base_url_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_base_url)
        ProviderFilledTextField(
            value = setting.baseUrl,
            onValueChange = { onValueChange(setting.copy(baseUrl = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "https://api.stepfun.com"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_model)) },
        description = { Text(stringResource(R.string.setting_asr_configure_step_model_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_model)
        ProviderFilledTextField(
            value = setting.model,
            onValueChange = { onValueChange(setting.copy(model = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "stepaudio-2.5-asr"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_language)) },
        description = { Text(stringResource(R.string.setting_asr_configure_step_language_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_language)
        ProviderFilledTextField(
            value = setting.language,
            onValueChange = { onValueChange(setting.copy(language = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "auto"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_sample_rate)) },
        description = { Text(stringResource(R.string.setting_asr_configure_step_sample_rate_desc)) }
    ) {
        OutlinedNumberInput(
            value = setting.sampleRate,
            onValueChange = { value ->
                if (value in 8000..48000) {
                    onValueChange(setting.copy(sampleRate = value))
                }
            },
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.ui_sample_rate)
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_segment_duration)) },
        description = { Text(stringResource(R.string.setting_asr_configure_step_segment_desc)) }
    ) {
        OutlinedNumberInput(
            value = setting.segmentDurationSec,
            onValueChange = { value ->
                if (value in 0..300) {
                    onValueChange(setting.copy(segmentDurationSec = value))
                }
            },
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.ui_segment)
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_step_itn)) },
        description = { Text(stringResource(R.string.setting_asr_configure_step_itn_desc)) }
    ) {
        top.yukonga.miuix.kmp.basic.Switch(
            checked = setting.enableItn,
            onCheckedChange = { onValueChange(setting.copy(enableItn = it)) }
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_step_timestamp)) },
        description = { Text(stringResource(R.string.setting_asr_configure_step_timestamp_desc)) }
    ) {
        top.yukonga.miuix.kmp.basic.Switch(
            checked = setting.enableTimestamp,
            onCheckedChange = { onValueChange(setting.copy(enableTimestamp = it)) }
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_step_hotwords)) },
        description = { Text(stringResource(R.string.setting_asr_configure_step_hotwords_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_step_hotwords)
        ProviderFilledTextField(
            // 用逗号分隔展示, 输入时按逗号 split 回 List
            value = setting.hotwords.joinToString(","),
            onValueChange = { text ->
                val list = text.split(",")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                onValueChange(setting.copy(hotwords = list))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "热词1, 热词2, 热词3"
        )
    }
}

@Composable
private fun DashScopeStreamingASRConfiguration(
    setting: ASRProviderSetting.DashScopeStreaming,
    onValueChange: (ASRProviderSetting) -> Unit
) {
    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_api_key)) },
        description = { Text("阿里云百炼 API Key (sk-...)，需已开通 qwen-audio-3.x-asr-flash-streaming 服务。") }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_api_key)
        ProviderFilledTextField(
            value = setting.apiKey,
            onValueChange = { onValueChange(setting.copy(apiKey = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "sk-..."
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_websocket_url)) },
        description = { Text("百炼实时语音识别 WebSocket 端点 (…/api-ws/v1/inference)。") }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_websocket_url)
        ProviderFilledTextField(
            value = setting.websocketUrl,
            onValueChange = { onValueChange(setting.copy(websocketUrl = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "wss://dashscope.aliyuncs.com/api-ws/v1/inference"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_model)) },
        description = { Text(stringResource(R.string.setting_asr_configure_model_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_model)
        ProviderFilledTextField(
            value = setting.model,
            onValueChange = { onValueChange(setting.copy(model = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "qwen-audio-3.1-asr-flash-streaming"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_language)) },
        description = { Text(stringResource(R.string.setting_asr_configure_language_iso_desc)) }
    ) {
        val fieldLabel = stringResource(R.string.setting_asr_configure_language)
        ProviderFilledTextField(
            value = setting.language,
            onValueChange = { onValueChange(setting.copy(language = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            label = "",
            maxLines = Int.MAX_VALUE,
            placeholder = "zh"
        )
    }

    FormItem(
        label = { Text(stringResource(R.string.setting_asr_configure_sample_rate)) },
        description = { Text(stringResource(R.string.setting_asr_configure_step_sample_rate_desc)) }
    ) {
        OutlinedNumberInput(
            value = setting.sampleRate,
            onValueChange = { value ->
                if (value in 8000..48000) {
                    onValueChange(setting.copy(sampleRate = value))
                }
            },
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.ui_sample_rate)
        )
    }

    FormItem(
        label = { Text("保留方言") },
        description = { Text("仅 qwen-audio-3.1-asr-flash-streaming 支持：开启后保留方言表达，否则转写为普通话。") }
    ) {
        top.yukonga.miuix.kmp.basic.Switch(
            checked = setting.keepDialect,
            onCheckedChange = { onValueChange(setting.copy(keepDialect = it)) }
        )
    }
}
