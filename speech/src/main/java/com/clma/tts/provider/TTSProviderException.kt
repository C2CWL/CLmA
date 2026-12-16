package com.clma.tts.provider

/**
 * A speech vendor answered with a non-success HTTP status.
 *
 * [statusCode] is the raw HTTP status so callers can decide whether another attempt makes sense.
 */
class TTSProviderException(
    message: String,
    val statusCode: Int,
    cause: Throwable? = null,
) : Exception(message, cause) {
    /** Request timeout (408), rate limiting (429) and any 5xx server fault are transient. */
    val isRetryable: Boolean
        get() = when (statusCode) {
            408, 429 -> true
            else -> statusCode / 100 == 5
        }
}
