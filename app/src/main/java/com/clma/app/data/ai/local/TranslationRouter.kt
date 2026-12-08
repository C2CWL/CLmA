package com.clma.app.data.ai.local

import android.content.Context
import com.clma.app.R
import com.clma.app.data.ai.TranslationHandler
import com.clma.app.data.datastore.Settings
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

class TranslationRouter internal constructor(
    private val context: Context,
    private val modelTranslator: TranslationHandler,
    private val openSource: OfflineTranslationEngine?,
) {
    internal fun supports(choice: TranslationEngineChoice, source: String, target: Locale): Boolean =
        engineFor(choice)?.supports(source, target.toLanguageTag()) == true

    internal suspend fun packState(
        choice: TranslationEngineChoice,
        source: String,
        target: Locale,
    ): OfflinePackState {
        val engine = engineFor(choice)
        val targetTag = target.toLanguageTag()
        if (engine == null || !engine.supports(source, targetTag)) return OfflinePackState.UNSUPPORTED
        return if (engine.isReady(source, targetTag)) OfflinePackState.READY else OfflinePackState.NOT_DOWNLOADED
    }

    internal suspend fun downloadBytes(choice: TranslationEngineChoice, source: String, target: Locale): Long? =
        engineFor(choice)?.downloadBytes(source, target.toLanguageTag())

    internal suspend fun download(
        choice: TranslationEngineChoice,
        source: String,
        target: Locale,
        wifiOnly: Boolean,
    ) = localizeErrors(OfflineTranslationError.DOWNLOAD_FAILED) {
        val engine = engineFor(choice) ?: throw OfflineTranslationException(OfflineTranslationError.UNSUPPORTED_LANGUAGE)
        engine.download(source, target.toLanguageTag(), wifiOnly)
    }

    fun translateText(
        settings: Settings,
        sourceText: String,
        targetLanguage: Locale,
        onStreamUpdate: ((String) -> Unit)? = null,
    ): Flow<String> = flow {
        val choice = settings.translationEngine
        if (choice == TranslationEngineChoice.MODEL) {
            emitAll(modelTranslator.translateText(settings, sourceText, targetLanguage, onStreamUpdate))
        } else {
            val sourceTag = settings.translationOfflineSourceTag
            val targetTag = targetLanguage.toLanguageTag()
            val translated = localizeErrors(OfflineTranslationError.TRANSLATION_FAILED) {
                val engine = engineFor(choice)
                    ?: throw OfflineTranslationException(OfflineTranslationError.ENGINE_UNAVAILABLE)
                if (!engine.supports(sourceTag, targetTag)) {
                    throw OfflineTranslationException(OfflineTranslationError.UNSUPPORTED_LANGUAGE)
                }
                if (!engine.isReady(sourceTag, targetTag)) {
                    throw OfflineTranslationException(OfflineTranslationError.MODEL_NOT_DOWNLOADED)
                }
                engine.withTranslator(sourceTag, targetTag) { translator ->
                    translateOfflineMarkdown(sourceText, sourceTag, targetTag, translator)
                }
            }
            // Fail closed: this branch never calls the configured cloud model.
            onStreamUpdate?.invoke(translated)
            emit(translated)
        }
    }.flowOn(Dispatchers.IO)

    private fun engineFor(choice: TranslationEngineChoice) = when (choice) {
        TranslationEngineChoice.MODEL -> null
        TranslationEngineChoice.OPEN_SOURCE -> openSource
    }

    private suspend fun <T> localizeErrors(default: OfflineTranslationError, action: suspend () -> T): T =
        try {
            action()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val reason = (e as? OfflineTranslationException)?.reason ?: default
            val id = when (reason) {
                OfflineTranslationError.ENGINE_UNAVAILABLE -> R.string.translator_engine_unavailable
                OfflineTranslationError.UNSUPPORTED_LANGUAGE -> R.string.translator_offline_unsupported
                OfflineTranslationError.MODEL_NOT_DOWNLOADED -> R.string.translator_offline_missing
                OfflineTranslationError.TRANSLATION_FAILED -> R.string.translator_offline_translate_failed
                OfflineTranslationError.DOWNLOAD_FAILED -> R.string.translator_offline_download_failed
            }
            throw IllegalStateException(context.getString(id), e)
        }
}
