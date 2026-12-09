package com.clma.app.ui.pages.translator

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.clma.app.data.ai.local.TranslationRouter
import com.clma.app.data.ai.local.TranslationEngineChoice
import com.clma.app.data.ai.local.OfflinePackState
import kotlinx.coroutines.CancellationException
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.SettingsStore
import java.util.Locale
import kotlin.uuid.Uuid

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
    val settings: StateFlow<Settings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Lazily, Settings.dummy())

    // 翻译状态
    private val _translating = MutableStateFlow(false)
    val translating: StateFlow<Boolean> = _translating

    // 输入文本
    private val _inputText = MutableStateFlow("")
    val inputText: StateFlow<String> = _inputText

    // 翻译结果
    private val _translatedText = MutableStateFlow("")
    val translatedText: StateFlow<String> = _translatedText

    // 翻译目标语言
    private val _targetLanguage = MutableStateFlow(Locale.SIMPLIFIED_CHINESE)
    val targetLanguage: StateFlow<Locale> = _targetLanguage

    // 错误流
    val errorFlow = MutableSharedFlow<Throwable>()

    private val _packInfo = MutableStateFlow<OfflinePackInfo?>(null)
    internal val packInfo: StateFlow<OfflinePackInfo?> = _packInfo
    private val _downloading = MutableStateFlow(false)
    val downloading: StateFlow<Boolean> = _downloading
    private var downloadJob: Job? = null

    fun setTranslationEngine(engine: TranslationEngineChoice) {
        viewModelScope.launch {
            settingsStore.update { it.copy(translationEngine = engine) }
        }
    }

    fun setSourceLanguage(locale: Locale) {
        viewModelScope.launch {
            settingsStore.update { it.copy(translationOfflineSourceTag = locale.toLanguageTag()) }
        }
    }

    internal suspend fun refreshPackState(choice: TranslationEngineChoice, source: String, target: Locale) {
        _packInfo.value = null
        if (choice == TranslationEngineChoice.MODEL) return
        val info = try {
            val state = translationHandler.packState(choice, source, target)
            val size = if (state == OfflinePackState.NOT_DOWNLOADED) {
                translationHandler.downloadBytes(choice, source, target)
            } else null
            OfflinePackInfo(choice, source, target, state, size)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            OfflinePackInfo(choice, source, target, OfflinePackState.NOT_DOWNLOADED)
        }
        _packInfo.value = info
    }

    fun downloadTranslationPack(wifiOnly: Boolean) {
        if (downloadJob?.isActive == true) return
        val choice = settings.value.translationEngine
        val source = settings.value.translationOfflineSourceTag
        val target = targetLanguage.value
        if (!translationHandler.supports(choice, source, target)) return
        _downloading.value = true
        downloadJob = viewModelScope.launch {
            try {
                translationHandler.download(choice, source, target, wifiOnly)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorFlow.emit(e)
            } finally {
                _downloading.value = false
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        _downloading.value = false
    }

    // 当前任务
    private var currentJob: Job? = null

    fun setTranslationModel(id: Uuid) {
        viewModelScope.launch {
            settingsStore.update { it.copy(translateModeId = id) }
        }
    }

    fun updateInputText(text: String) {
        _inputText.value = text
    }

    fun updateTargetLanguage(language: Locale) {
        _targetLanguage.value = language
    }

    fun translate() {
        val inputText = _inputText.value
        if (inputText.isBlank()) return

        // 取消当前任务
        currentJob?.cancel()

        // 设置翻译中状态
        _translating.value = true
        _translatedText.value = ""
        val translationSettings = settings.value

        currentJob = viewModelScope.launch {
            try {
                translationHandler.translateText(
                    settings = translationSettings,
                    sourceText = inputText,
                    targetLanguage = targetLanguage.value
                ) { translatedText ->
                    // Update translation in real-time
                    _translatedText.value = translatedText
                }.collect { /* Final translation already handled in onStreamUpdate */ }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorFlow.emit(e)
            } finally {
                if (currentJob == coroutineContext[Job]) _translating.value = false
            }
        }
    }

    fun cancelTranslation() {
        currentJob?.cancel()
        _translating.value = false
    }
}
