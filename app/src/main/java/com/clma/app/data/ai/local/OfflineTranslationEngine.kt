package com.clma.app.data.ai.local

internal interface OfflineTranslationEngine {
    fun supports(source: String, target: String): Boolean
    suspend fun isReady(source: String, target: String): Boolean
    suspend fun downloadBytes(source: String, target: String): Long? = null
    suspend fun download(source: String, target: String, wifiOnly: Boolean)
    suspend fun translate(source: String, target: String, text: String): String

    /** Use one model session for a whole message rather than re-opening it per paragraph. */
    suspend fun <T> withTranslator(
        source: String,
        target: String,
        block: suspend (suspend (String) -> String) -> T,
    ): T = block { text -> translate(source, target, text) }
}

enum class TranslationEngineChoice { MODEL, OPEN_SOURCE }

internal enum class OfflineTranslationError {
    UNSUPPORTED_LANGUAGE,
    ENGINE_UNAVAILABLE,
    MODEL_NOT_DOWNLOADED,
    TRANSLATION_FAILED,
    DOWNLOAD_FAILED,
}

internal class OfflineTranslationException(
    val reason: OfflineTranslationError,
    cause: Throwable? = null,
) : IllegalStateException(reason.name, cause)

internal enum class OfflinePackState { READY, NOT_DOWNLOADED, UNSUPPORTED }
