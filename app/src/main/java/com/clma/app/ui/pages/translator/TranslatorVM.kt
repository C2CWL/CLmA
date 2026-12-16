package com.clma.app.ui.pages.translator

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clma.app.data.ai.local.OfflinePackState
import com.clma.app.data.ai.local.TranslationEngineChoice
import com.clma.app.data.ai.local.TranslationRouter
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.SettingsStore
import java.util.Locale
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal data class OfflinePackInfo(
    val choice: TranslationEngineChoice,
    val source: String,
    val target: Locale,
    val state: OfflinePackState,
    val downloadBytes: Long? = null,
)

class TranslatorVM(
    private val settingsStore: SettingsStore,
    private val translationHandler: TranslationRouter,
) : ViewModel() {
    val settings: StateFlow<Settings> = settingsStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Lazily,
        initialValue = Settings.dummy(),
    )

    private val draft = MutableStateFlow("")
    private val result = MutableStateFlow("")
    private val destination = MutableStateFlow(Locale.SIMPLIFIED_CHINESE)
    private val pack = MutableStateFlow<OfflinePackInfo?>(null)
    private val streaming = MutableStateFlow(false)
    private val fetching = MutableStateFlow(false)
    private var translation: Job? = null
    private var download: Job? = null

    val inputText: StateFlow<String> get() = draft
    val translatedText: StateFlow<String> get() = result
    val targetLanguage: StateFlow<Locale> get() = destination
    internal val packInfo: StateFlow<OfflinePackInfo?> get() = pack
    val translating: StateFlow<Boolean> get() = streaming
    val downloading: StateFlow<Boolean> get() = fetching
    val errorFlow = MutableSharedFlow<Throwable>()

    private fun edit(transform: (Settings) -> Settings) {
        viewModelScope.launch { settingsStore.update(transform) }
    }

    fun setTranslationModel(id: Uuid) = edit { it.copy(translateModeId = id) }

    fun setTranslationEngine(engine: TranslationEngineChoice) = edit {
        it.copy(translationEngine = engine)
    }

    fun setSourceLanguage(locale: Locale) = edit {
        it.copy(translationOfflineSourceTag = locale.toLanguageTag())
    }

    fun updateInputText(text: String) {
        draft.value = text
    }

    fun updateTargetLanguage(language: Locale) {
        destination.value = language
    }

    private fun runTask(finish: (Job?) -> Unit, work: suspend () -> Unit): Job =
        viewModelScope.launch {
            try {
                work()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                errorFlow.emit(failure)
            } finally {
                finish(coroutineContext[Job])
            }
        }

    fun translate() {
        val text = draft.value.takeUnless { it.isBlank() } ?: return
        translation?.cancel()
        streaming.value = true
        result.value = ""
        val snapshot = settings.value

        translation = runTask(finish = { completed ->
            // A replacement may already be streaming when cancellation completes.
            if (translation == completed) streaming.value = false
        }) {
            val updates = translationHandler.translateText(
                sourceText = text,
                targetLanguage = targetLanguage.value,
                settings = snapshot,
            ) { result.value = it }
            updates.collect {}
        }
    }

    fun cancelTranslation() {
        translation?.cancel()
        streaming.value = false
    }

    internal suspend fun refreshPackState(
        choice: TranslationEngineChoice,
        source: String,
        target: Locale,
    ) {
        pack.value = null
        if (choice != TranslationEngineChoice.MODEL) {
            pack.value = inspectPack(choice, source, target)
        }
    }

    private suspend fun inspectPack(
        choice: TranslationEngineChoice,
        source: String,
        target: Locale,
    ): OfflinePackInfo {
        val missing = OfflinePackInfo(choice, source, target, OfflinePackState.NOT_DOWNLOADED)
        return try {
            when (val status = translationHandler.packState(choice, source, target)) {
                OfflinePackState.NOT_DOWNLOADED ->
                    missing.copy(downloadBytes = translationHandler.downloadBytes(choice, source, target))
                else -> missing.copy(state = status)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            missing
        }
    }

    fun downloadTranslationPack(wifiOnly: Boolean) {
        if (download?.isActive == true) return
        val engine = settings.value.translationEngine
        val tag = settings.value.translationOfflineSourceTag
        val locale = targetLanguage.value
        if (translationHandler.supports(engine, tag, locale)) {
            fetching.value = true
            download = runTask(finish = { fetching.value = false }) {
                translationHandler.download(engine, tag, locale, wifiOnly)
            }
        }
    }

    fun cancelDownload() {
        download?.cancel()
        fetching.value = false
    }
}
