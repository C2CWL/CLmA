package com.clma.app.data.ai

import com.clma.common.android.LogLevel
import com.clma.common.android.Logging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import okhttp3.Request

internal object OAuthRequest

/** Keep credential-bearing exchanges metadata-only, including during temporary body capture. */
internal fun Request.Builder.oauthRequest(): Request.Builder = tag(OAuthRequest::class.java, OAuthRequest)

internal suspend fun <T> logOAuthRefresh(provider: String, block: suspend () -> T): T =
    withContext(Logging.correlationContext(Logging.currentCorrelation())) {
        Logging.log("Auth", "provider=$provider token_refresh=started")
        try {
            block().also { Logging.log("Auth", "provider=$provider token_refresh=success") }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Logging.log("Auth", "provider=$provider token_refresh=failed type=${error.javaClass.simpleName}", LogLevel.WARN)
            throw error
        }
    }
