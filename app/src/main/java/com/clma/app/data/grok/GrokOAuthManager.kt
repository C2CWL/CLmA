package com.clma.app.data.grok

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.MainThread
import com.clma.app.R
import com.clma.app.data.ai.oauthRequest
import com.clma.common.android.LogLevel
import com.clma.common.android.Logging
import com.clma.app.data.providercompat.ProviderCompatVersions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

/**
 * Drives the xAI Grok OAuth 2.0 Device Authorization Grant (RFC 8628): request a device+user code
 * from auth.x.ai, send the user to the verification page, then poll the token endpoint until they
 * approve. This is the flow the grok-cli / Hermes clients use for SuperGrok / X Premium+ accounts.
 */
class GrokOAuthManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val client: OkHttpClient,
    private val repository: GrokAccountRepository,
    private val json: Json,
) {
    private val _status = MutableStateFlow<GrokOAuthStatus>(GrokOAuthStatus.Idle)
    val status: StateFlow<GrokOAuthStatus> = _status.asStateFlow()
    private var pollJob: Job? = null
    private var loginOwner: Any? = null

    // The app scope dispatches on Main; UI entry points and status publication use the same thread.
    @MainThread
    fun startLogin(owner: Any) {
        if (pollJob?.isActive == true && loginOwner === owner &&
            (_status.value is GrokOAuthStatus.Starting || _status.value is GrokOAuthStatus.AwaitingApproval)
        ) return
        pollJob?.cancel()
        loginOwner = owner
        _status.value = GrokOAuthStatus.Starting
        pollJob = scope.launch(Logging.correlationContext(Logging.currentCorrelation())) {
            try {
                Logging.log("Auth", "provider=Grok login=started")
                val device = requestDeviceCode()
                currentCoroutineContext().ensureActive()
                _status.value = GrokOAuthStatus.AwaitingApproval(
                    userCode = device.userCode,
                    verificationUri = device.verificationUri,
                    browserUnavailable = !openBrowser(device.verificationUri),
                )
                val account = pollForToken(device)
                currentCoroutineContext().ensureActive()
                _status.value = GrokOAuthStatus.Success(account.id)
                try {
                    repository.refreshAccount(account.id)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    // Account verification succeeded; refreshing its usage is best-effort.
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                val details = (error as? GrokFailure)?.let {
                    " stage=${it.stage} kind=${it.kind} http=${it.status ?: "none"}"
                }.orEmpty()
                Logging.log("Auth", "provider=Grok login=failed type=${error.javaClass.simpleName}$details", LogLevel.WARN)
                val message = when (error) {
                    is DeviceLoginExpired -> R.string.grok_oauth_expired
                    is DeviceLoginDenied -> R.string.grok_oauth_denied
                    is GrokFailure -> when (error.kind) {
                        GrokFailureKind.TIMEOUT -> R.string.grok_oauth_timeout
                        GrokFailureKind.PERMISSION -> R.string.grok_oauth_forbidden
                        else -> if (error.stage == GrokStage.DEVICE_CODE) {
                            R.string.grok_oauth_device_code_failed
                        } else R.string.grok_oauth_failed
                    }
                    else -> R.string.grok_oauth_failed
                }
                _status.value = GrokOAuthStatus.Error(message)
            }
        }
    }

    @MainThread
    fun continueLogin(owner: Any) {
        if (loginOwner !== owner) return
        val pending = _status.value as? GrokOAuthStatus.AwaitingApproval ?: return
        _status.value = pending.copy(browserUnavailable = !openBrowser(pending.verificationUri))
    }

    /** A browser round trip is not a cancellation. Only the owning settings entry can cancel. */
    @MainThread
    fun cancel(owner: Any, showStatus: Boolean = false) {
        if (loginOwner !== owner) return
        if (!showStatus) loginOwner = null
        when (_status.value) {
            is GrokOAuthStatus.Starting, is GrokOAuthStatus.AwaitingApproval -> {
                pollJob?.cancel()
                pollJob = null
                _status.value = if (showStatus) GrokOAuthStatus.Cancelled else GrokOAuthStatus.Idle
            }
            GrokOAuthStatus.Cancelled, is GrokOAuthStatus.Error, is GrokOAuthStatus.Success -> _status.value = GrokOAuthStatus.Idle
            GrokOAuthStatus.Idle -> Unit
        }
    }

    @MainThread
    fun consumeResult(result: GrokOAuthStatus.Success) {
        _status.compareAndSet(result, GrokOAuthStatus.Idle)
    }

    private suspend fun requestDeviceCode(): DeviceAuthorization {
        val (status, body) = post(DEVICE_CODE_URL, GrokStage.DEVICE_CODE) {
            add("client_id", CLIENT_ID)
            add("scope", SCOPE)
        }
        if (status !in 200..299) throw grokHttpFailure(GrokStage.DEVICE_CODE, status)
        val obj = json.parseToJsonElement(body).jsonObject
        fun str(key: String) = obj[key]?.jsonPrimitive?.contentOrNull
        val browserUrl = grokVerificationUrl(str("verification_uri_complete"), str("verification_uri"))
            ?: error("Missing trusted Grok verification URL")
        return DeviceAuthorization(
            deviceCode = str("device_code")?.takeIf(String::isNotBlank) ?: error("Missing device_code"),
            userCode = str("user_code")?.takeIf(String::isNotBlank) ?: error("Missing user_code"),
            verificationUri = browserUrl,
            intervalSeconds = (obj["interval"]?.jsonPrimitive?.intOrNull ?: 5).coerceAtLeast(1),
            expiresAtMillis = SystemClock.elapsedRealtime() +
                (obj["expires_in"]?.jsonPrimitive?.intOrNull ?: 600).coerceIn(1, 900) * 1_000L,
        )
    }

    private suspend fun pollForToken(device: DeviceAuthorization): GrokAccount {
        var intervalMs = device.intervalSeconds * 1_000L
        while (true) {
            val remainingMs = device.expiresAtMillis - SystemClock.elapsedRealtime()
            if (remainingMs <= 0) throw DeviceLoginExpired()
            delay(minOf(intervalMs, remainingMs))
            val afterDelayMs = device.expiresAtMillis - SystemClock.elapsedRealtime()
            if (afterDelayMs <= 0) throw DeviceLoginExpired()
            val (status, body) = try {
                post(TOKEN_URL, GrokStage.DEVICE_APPROVAL, timeoutMs = minOf(afterDelayMs, REQUEST_TIMEOUT_MS)) {
                    add("grant_type", DEVICE_CODE_GRANT_TYPE)
                    add("device_code", device.deviceCode)
                    add("client_id", CLIENT_ID)
                }
            } catch (failure: GrokFailure) {
                if (SystemClock.elapsedRealtime() >= device.expiresAtMillis) throw DeviceLoginExpired()
                throw failure
            }
            currentCoroutineContext().ensureActive()
            if (SystemClock.elapsedRealtime() >= device.expiresAtMillis) throw DeviceLoginExpired()
            if (status in 200..299) return repository.saveLogin(body)
            when (json.runCatching {
                parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.contentOrNull
            }.getOrNull()) {
                "authorization_pending" -> Unit
                "slow_down" -> intervalMs += 5_000L
                "expired_token" -> throw DeviceLoginExpired()
                "access_denied", "authorization_denied" -> throw DeviceLoginDenied()
                else -> throw grokHttpFailure(GrokStage.DEVICE_APPROVAL, status)
            }
        }
    }

    private suspend fun post(
        url: String,
        stage: GrokStage,
        timeoutMs: Long = REQUEST_TIMEOUT_MS,
        form: FormBody.Builder.() -> Unit,
    ): Pair<Int, String> = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(
            Request.Builder()
                .oauthRequest()
                .url(url)
                .header("User-Agent", clientUserAgent)
                .header("Accept", "application/json")
                .post(FormBody.Builder().apply(form).build())
                .build()
        )
        call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(grokTransportFailure(stage, e))
            }

            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    response.use {
                        val source = it.body.source()
                        check(!source.request(MAX_OAUTH_BODY_BYTES + 1))
                        it.code to source.readUtf8()
                    }
                }
                // Keep the cancellation callback installed until the response body is closed.
                if (continuation.isActive) {
                    continuation.resumeWith(result.recoverCatching { error ->
                        throw if (error is IOException) grokTransportFailure(stage, error) else error
                    })
                }
            }
        })
    }

    private fun openBrowser(url: String): Boolean = try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    companion object {
        private const val REQUEST_TIMEOUT_MS = 20_000L
        private const val MAX_OAUTH_BODY_BYTES = 1_048_576L
        const val CLIENT_ID = "b1a00492-073a-47ea-816f-4c329264a828"
        const val ISSUER = "https://auth.x.ai"
        const val DEVICE_CODE_URL = "$ISSUER/oauth2/device/code"
        const val TOKEN_URL = "$ISSUER/oauth2/token"
        const val SCOPE = "openid profile email offline_access grok-cli:access api:access"
        const val DEVICE_CODE_GRANT_TYPE = "urn:ietf:params:oauth:grant-type:device_code"
        const val USER_AGENT = "grok-cli/1.0.52"
        val clientUserAgent: String get() = ProviderCompatVersions.current?.grok?.let { "grok-cli/$it" } ?: USER_AGENT
    }
}

private data class DeviceAuthorization(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val intervalSeconds: Int,
    val expiresAtMillis: Long,
)

private class DeviceLoginExpired : Exception()
private class DeviceLoginDenied : Exception()

sealed interface GrokOAuthStatus {
    data object Idle : GrokOAuthStatus
    data object Starting : GrokOAuthStatus
    data object Cancelled : GrokOAuthStatus
    data class AwaitingApproval(
        val userCode: String,
        val verificationUri: String,
        val browserUnavailable: Boolean = false,
    ) : GrokOAuthStatus

    data class Success(val accountId: String) : GrokOAuthStatus
    data class Error(@androidx.annotation.StringRes val message: Int) : GrokOAuthStatus
}
