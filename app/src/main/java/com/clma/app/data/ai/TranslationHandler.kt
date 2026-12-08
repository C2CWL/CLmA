package com.clma.app.data.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import com.clma.ai.core.ReasoningLevel
import com.clma.ai.provider.CustomBody
import com.clma.ai.provider.Model
import com.clma.ai.provider.ProviderManager
import com.clma.ai.provider.TextGenerationParams
import com.clma.ai.registry.ModelRegistry
import com.clma.ai.ui.StreamChunkHandler
import com.clma.ai.ui.UIMessage
import com.clma.app.data.ai.prompts.DEFAULT_TRANSLATION_PROMPT
import com.clma.app.data.ai.prompts.QUOTE_TRANSLATION_REPAIR_PROMPT
import com.clma.app.data.ai.prompts.isBuiltInTranslationPrompt
import com.clma.app.data.datastore.DEFAULT_AUTO_MODEL_ID
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.getCurrentChatModel
import com.clma.app.data.datastore.findModelById
import com.clma.app.data.datastore.findProvider
import com.clma.app.utils.applyPlaceholders
import java.util.Locale
import com.clma.app.data.usage.UsageCallContext
import com.clma.app.data.usage.UsagePurpose
import kotlinx.coroutines.withContext

class TranslationHandler(
    private val providerManager: ProviderManager,
) {
    fun translateText(
        settings: Settings,
        sourceText: String,
        targetLanguage: Locale,
        onStreamUpdate: ((String) -> Unit)? = null,
    ): Flow<String> = flow {
        val model = resolveTranslationModel(settings)
            ?: error("No available model for translation")
        val provider = model.findProvider(settings.providers)
            ?: error("Translation provider not found")

        val providerHandler = providerManager.getProviderByType(provider)

        val isQwenMt = ModelRegistry.QWEN_MT.match(model.modelId)
        val builtInPrompt = isBuiltInTranslationPrompt(settings.translatePrompt)
        var translation = ""

        suspend fun generateQwenTranslation(text: String): String =
            withContext(UsageCallContext(purpose = UsagePurpose.TRANSLATION)) {
                providerHandler.generateText(
                    providerSetting = provider,
                    messages = listOf(UIMessage.user(text)),
                    params = TextGenerationParams(
                        model = model,
                        temperature = 0.3f,
                        topP = 0.95f,
                        customBody = listOf(
                            CustomBody(
                                key = "translation_options",
                                value = buildJsonObject {
                                    put("source_lang", JsonPrimitive("auto"))
                                    put(
                                        "target_lang",
                                        JsonPrimitive(targetLanguage.getDisplayLanguage(Locale.ENGLISH)),
                                    )
                                },
                            )
                        ),
                    ),
                ).message.toText()
            }

        if (!isQwenMt) {
            val template = if (builtInPrompt) DEFAULT_TRANSLATION_PROMPT else settings.translatePrompt
            val prompt = template.applyPlaceholders(
                "source_text" to sourceText,
                "target_lang" to targetLanguage.toString(),
            )

            var messages = listOf(UIMessage.user(prompt))
            val streamChunkHandler = StreamChunkHandler(model)

            providerHandler.streamText(
                providerSetting = provider,
                messages = messages,
                params = TextGenerationParams(
                    model = model,
                    reasoningLevel = ReasoningLevel.fromBudgetTokens(settings.translateThinkingBudget),
                ),
            ).collect { chunk ->
                messages = streamChunkHandler.handle(messages, chunk)
                val translatedText = messages.lastOrNull()?.toText() ?: ""
                if (translatedText.isNotBlank()) {
                    translation = translatedText
                    onStreamUpdate?.invoke(translation)
                    emit(translation)
                }
            }
        } else {
            translation = generateQwenTranslation(sourceText)
        }

        if (translation.isNotBlank()) {
            // An explicit custom prompt may have deliberately requested verbatim quotes.
            val repaired = if (isQwenMt || builtInPrompt) {
                repairUntranslatedQuotes(sourceText, translation, targetLanguage) { quote ->
                    try {
                        if (isQwenMt) {
                            generateQwenTranslation(quote)
                        } else {
                            withContext(UsageCallContext(purpose = UsagePurpose.TRANSLATION)) {
                                providerHandler.generateText(
                                    providerSetting = provider,
                                    messages = listOf(UIMessage.user(
                                        QUOTE_TRANSLATION_REPAIR_PROMPT.applyPlaceholders(
                                            "source_text" to quote,
                                            "target_lang" to targetLanguage.toString(),
                                        )
                                    )),
                                    params = TextGenerationParams(
                                        model = model,
                                        reasoningLevel = ReasoningLevel.fromBudgetTokens(settings.translateThinkingBudget),
                                    ),
                                ).message.toText()
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // A repair is best-effort. Keep the primary result on provider errors.
                        null
                    }
                }
            } else {
                translation
            }
            if (isQwenMt || repaired != translation) {
                onStreamUpdate?.invoke(repaired)
                emit(repaired)
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun resolveTranslationModel(settings: Settings): Model? {
        fun Model.takeIfUsable(): Model? {
            if (id == DEFAULT_AUTO_MODEL_ID) return null
            val provider = findProvider(settings.providers) ?: return null
            return if (provider.enabled) this else null
        }

        settings.findModelById(settings.translateModeId)?.takeIfUsable()?.let { return it }
        settings.getCurrentChatModel()?.takeIfUsable()?.let { return it }
        for (provider in settings.providers) {
            if (!provider.enabled) continue
            for (model in provider.models) {
                model.takeIfUsable()?.let { return it }
            }
        }
        return null
    }
}
