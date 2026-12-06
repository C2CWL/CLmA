package com.clma.app.data.chatgptplan

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.clma.app.AppScope
import com.clma.common.http.await
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

internal enum class PlanProblem { CANCELLED, TIMED_OUT, DENIED, NOT_GRANTED, RECONNECT, RATE_LIMITED, NETWORK, STORAGE, INVALID, REVOKE_UNCONFIRMED }
internal class PlanFailure(val reason: PlanProblem) : IllegalStateException(
    when (reason) {
        PlanProblem.CANCELLED -> "ChatGPT sign-in was cancelled."
        PlanProblem.TIMED_OUT -> "ChatGPT sign-in timed out. Start again."
        PlanProblem.DENIED, PlanProblem.NOT_GRANTED -> "This account did not grant permission to use its ChatGPT plan."
        PlanProblem.RECONNECT -> "Reconnect this ChatGPT account."
        PlanProblem.RATE_LIMITED -> "ChatGPT plan limit reached. Try again later or check ChatGPT Settings → Usage."
        PlanProblem.NETWORK -> "Could not reach ChatGPT. Check your connection and try again."
        PlanProblem.STORAGE -> "The device could not read or save the ChatGPT connection."
        PlanProblem.INVALID -> "The ChatGPT authorization or response could not be verified."
        PlanProblem.REVOKE_UNCONFIRMED -> "Signed out locally. Open ChatGPT Settings to disconnect this app."
    },
)

internal data class PlanAccountView(val id: String, val label: String, val connected: Boolean)
internal data class PlanSessionView(
    val accounts: List<PlanAccountView> = emptyList(),
    val activeId: String? = null,
    val signingIn: Boolean = false,
    val disconnecting: Boolean = false,
    val revision: Long = 0,
    val problem: PlanProblem? = null,
)

internal class ChatGptPlanSession(
    private val context: Context,
    private val scope: AppScope,
    private val authClient: OkHttpClient,
    private val inferenceClient: OkHttpClient,
    private val store: PlanStore = PlanStore(context),
) {
    private val mutex = Mutex()
    private val mutableStatus = MutableStateFlow(PlanSessionView())
    val status = mutableStatus.asStateFlow()
    private var signIn: Job? = null

    fun load() {
        scope.launch(Dispatchers.IO) {
            mutex.withLock { read().let(::publish) }
        }.invokeOnCompletion {
            if (it is PlanFailure) report(it.reason)
        }
    }

    @Synchronized
    fun connect(clientId: String? = null) {
        if (signIn?.isActive == true || mutableStatus.value.disconnecting) return
        mutableStatus.update { it.copy(signingIn = true, problem = null) }
        signIn = scope.launch(Dispatchers.Main.immediate) {
            try {
                val (host, original) = withContext(Dispatchers.IO) {
                    mutex.withLock {
                        val state = read()
                        val old = clientId?.let { id ->
                            state.accounts.firstOrNull { it.clientId == id } ?: throw PlanFailure(PlanProblem.RECONNECT)
                        }
                        write(state) // Persist a new host ID before opening the browser.
                        state.hostId to old
                    }
                }
                var issued = original?.clientId
                val account = withTimeout(5 * 60 * 1000L) {
                    authorize(host, issued, original) { newClient -> issued = newClient }
                        ?: authorize(host, issued, original) {} // Never replay a spent authorization code.
                        ?: throw PlanFailure(PlanProblem.RECONNECT)
                }
                withContext(Dispatchers.IO) {
                    mutex.withLock {
                        ensureActive()
                        val state = read()
                        val previous = state.accounts.firstOrNull { it.clientId == account.clientId }
                        if (previous != null && previous.subject != account.subject) throw PlanFailure(PlanProblem.INVALID)
                        val updated = state.copy(
                            accounts = if (previous == null) state.accounts + account else state.accounts.map {
                                if (it.clientId == account.clientId) account else it
                            },
                            activeId = account.clientId,
                        )
                        inferenceClient.dispatcher.cancelAll()
                        write(updated)
                        publish(updated, changed = true)
                    }
                }
            } catch (_: TimeoutCancellationException) {
                report(PlanProblem.TIMED_OUT)
            } catch (e: CancellationException) {
                report(PlanProblem.CANCELLED)
                throw e
            } catch (e: PlanFailure) {
                report(e.reason)
            } catch (_: java.io.IOException) {
                report(PlanProblem.NETWORK)
            } catch (_: Exception) {
                report(PlanProblem.INVALID)
            } finally {
                mutableStatus.update { it.copy(signingIn = false) }
            }
        }
    }

    fun cancel() {
        signIn?.cancel()
    }

    @Synchronized
    fun disconnect(clientId: String) {
        if (signIn?.isActive == true || mutableStatus.value.disconnecting) return
        mutableStatus.update { it.copy(disconnecting = true, problem = null) }
        scope.launch(Dispatchers.IO) {
            try {
                mutex.withLock {
                    val state = read()
                    val account = state.accounts.firstOrNull { it.clientId == clientId } ?: return@withLock
                    val previous = account.credentials ?: return@withLock
                    if (state.activeId == clientId) inferenceClient.dispatcher.cancelAll()
                    val revoked = revoke(account, previous)
                    val updated = state.copy(
                        accounts = state.accounts.map {
                            if (it.clientId == clientId) PlanAccount(it.clientId, it.subject, it.email) else it
                        },
                        activeId = state.activeId.takeUnless { it == clientId },
                    )
                    write(updated)
                    publish(updated)
                    report(if (revoked) null else PlanProblem.REVOKE_UNCONFIRMED)
                }
            } catch (e: PlanFailure) {
                report(e.reason)
            } finally {
                mutableStatus.update { it.copy(disconnecting = false) }
            }
        }
    }

    suspend fun <T> withAccess(start: suspend (String) -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            val state = read()
            val account = state.accounts.firstOrNull { it.clientId == state.activeId }
                ?: throw PlanFailure(PlanProblem.RECONNECT)
            val old = account.credentials ?: throw PlanFailure(PlanProblem.RECONNECT)
            if (PLAN_SCOPE !in old.scopes) throw PlanFailure(PlanProblem.NOT_GRANTED)
            val access = if (System.currentTimeMillis() / 1000 < old.expiresAtSeconds - 60) old.accessToken
                else refresh(state, account, old).accessToken
            start(access)
        }
    }

    private suspend fun authorize(
        host: String,
        issued: String?,
        previous: PlanAccount?,
        onIssued: (String) -> Unit,
    ): PlanAccount? {
        val loopback = withContext(Dispatchers.IO) { PlanLoopback() }
        val attempt = PlanAttempt(loopback.port, host, issued, previous?.credentials?.idToken, previous?.email)
        val callback = loopback.use {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(attempt.url().toString()))
                    .addCategory(Intent.CATEGORY_BROWSABLE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            it.waitFor(attempt)
        }
        if (callback == PlanCallback.Denied) throw PlanFailure(PlanProblem.DENIED)
        if (callback !is PlanCallback.Code) throw PlanFailure(PlanProblem.INVALID)
        onIssued(callback.clientId)
        return withContext(Dispatchers.IO) {
            val payload = tokenForm(
                "grant_type" to "authorization_code",
                "client_id" to callback.clientId,
                "code" to callback.code,
                "code_verifier" to attempt.verifier,
                "redirect_uri" to attempt.redirect,
            ) ?: return@withContext null
            val idToken = payload.string("id_token") ?: throw PlanFailure(PlanProblem.INVALID)
            val jwks = readJson(Request.Builder().url("$PLAN_ISSUER/.well-known/jwks.json").build())
                ?: throw PlanFailure(PlanProblem.INVALID)
            val identity = try {
                validatePlanIdToken(idToken, jwks, callback.clientId, attempt.nonce, System.currentTimeMillis() / 1000)
            } catch (_: Exception) {
                throw PlanFailure(PlanProblem.INVALID)
            }
            if (previous != null && previous.subject != identity.subject) throw PlanFailure(PlanProblem.INVALID)
            val credentials = readCredentials(payload, idToken)
            PlanAccount(callback.clientId, identity.subject, identity.email ?: previous?.email, credentials)
        }
    }

    private suspend fun refresh(state: PlanDiskState, account: PlanAccount, previous: PlanCredentials): PlanCredentials {
        val payload = tokenForm(
            "grant_type" to "refresh_token",
            "client_id" to account.clientId,
            "refresh_token" to previous.refreshToken,
        )
        val credentials = try {
            payload?.let { readCredentials(it, previous.idToken, previous) }
        } catch (e: PlanFailure) {
            if (e.reason == PlanProblem.NOT_GRANTED) invalidate(state, account)
            throw e
        }
        if (credentials == null) {
            invalidate(state, account)
            throw PlanFailure(PlanProblem.RECONNECT)
        }
        write(state.copy(accounts = state.accounts.map {
            if (it.clientId == account.clientId) PlanAccount(it.clientId, it.subject, it.email, credentials) else it
        }))
        return credentials
    }

    private fun invalidate(state: PlanDiskState, account: PlanAccount) {
        val updated = state.copy(
            accounts = state.accounts.map {
                if (it.clientId == account.clientId) PlanAccount(it.clientId, it.subject, it.email) else it
            },
            activeId = null,
        )
        inferenceClient.dispatcher.cancelAll()
        write(updated)
        publish(updated)
    }

    private fun readCredentials(body: JsonObject, idToken: String, previous: PlanCredentials? = null): PlanCredentials {
        val scopes = body.string("scope")?.split(' ')?.filter(String::isNotBlank)?.toSet() ?: previous?.scopes.orEmpty()
        if (PLAN_SCOPE !in scopes) throw PlanFailure(PlanProblem.NOT_GRANTED)
        if (!body.string("token_type").equals("Bearer", ignoreCase = true)) throw PlanFailure(PlanProblem.INVALID)
        val access = body.string("access_token")?.takeIf(::validCredential) ?: throw PlanFailure(PlanProblem.INVALID)
        val refresh = (body.string("refresh_token") ?: previous?.refreshToken)?.takeIf(::validCredential)
            ?: throw PlanFailure(PlanProblem.INVALID)
        val lifetime = (body["expires_in"] as? JsonPrimitive)?.longOrNull?.takeIf { it in 1..31_536_000 }
            ?: throw PlanFailure(PlanProblem.INVALID)
        return PlanCredentials(idToken, access, refresh, scopes, System.currentTimeMillis() / 1000 + lifetime)
    }

    private fun validCredential(value: String) = value.isNotEmpty() && value.length <= 65_536 && value.all { it.code in 33..126 }

    private suspend fun tokenForm(vararg params: Pair<String, String>): JsonObject? {
        val request = Request.Builder().url(PLAN_TOKEN).post(FormBody.Builder().apply {
            params.forEach { (key, value) -> add(key, value) }
            add("resource", PLAN_RESOURCE)
        }.build()).build()
        return readJson(request, grantType = params.firstOrNull { it.first == "grant_type" }?.second)
    }

    private suspend fun readJson(request: Request, grantType: String? = null): JsonObject? {
        try {
            return authClient.newCall(request).await().use { response ->
                if (response.isSuccessful) return@use parsePlanJson(response)
                if (grantType != null && response.code in setOf(400, 401)) {
                    val code = runCatching {
                        val error = parsePlanJson(response)["error"]
                        (error as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                            ?: (error as? JsonObject)?.string("code")
                    }.getOrNull()
                    if (terminalPlanGrantError(grantType, response.code, code)) return@use null
                }
                throw PlanFailure(
                    when (response.code) {
                        401 -> PlanProblem.RECONNECT
                        403 -> PlanProblem.NOT_GRANTED
                        429 -> PlanProblem.RATE_LIMITED
                        in 500..599 -> PlanProblem.NETWORK
                        else -> PlanProblem.INVALID
                    },
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: PlanFailure) {
            throw e
        } catch (_: java.io.IOException) {
            throw PlanFailure(PlanProblem.NETWORK)
        } catch (_: Exception) {
            throw PlanFailure(PlanProblem.INVALID)
        }
    }

    private suspend fun revoke(account: PlanAccount, creds: PlanCredentials): Boolean {
        val request = Request.Builder().url("$PLAN_ISSUER/.well-known/openid-configuration").build()
        for (attempt in 0..1) {
            try {
                val meta = readJson(request) ?: return false
                val url = meta.string("revocation_endpoint")?.toHttpUrlOrNull()
                if (meta.string("issuer") != PLAN_ISSUER || url == null || !url.isHttps ||
                    url.host != "auth.openai.com" || url.port != 443 || url.username.isNotEmpty() ||
                    url.password.isNotEmpty() || url.query != null || url.fragment != null
                ) return false
                val body = FormBody.Builder().add("token", creds.refreshToken)
                    .add("token_type_hint", "refresh_token").add("client_id", account.clientId).build()
                val status = authClient.newCall(Request.Builder().url(url).post(body).build()).await().use { it.code }
                if (status == 200) return true
                if (status < 500) return false
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Never log a credential or an OAuth URL on logout failure.
            }
            if (attempt == 0) delay(250)
        }
        return false
    }

    private fun read(): PlanDiskState = try { store.read() } catch (_: Exception) { throw PlanFailure(PlanProblem.STORAGE) }
    private fun write(value: PlanDiskState) {
        try { store.write(value) } catch (_: Exception) { throw PlanFailure(PlanProblem.STORAGE) }
    }

    private fun publish(state: PlanDiskState, changed: Boolean = false) {
        mutableStatus.update { view -> view.copy(
            revision = if (changed) view.revision + 1 else view.revision,
            accounts = state.accounts.mapIndexed { index, account ->
                PlanAccountView(account.clientId, "ChatGPT ${index + 1}" + (account.email?.let { " · $it" } ?: ""),
                    account.credentials?.scopes?.contains(PLAN_SCOPE) == true)
            },
            activeId = state.activeId,
        ) }
    }

    private fun report(problem: PlanProblem?) {
        mutableStatus.update { it.copy(problem = problem) }
    }
}

internal fun parsePlanJson(response: okhttp3.Response): JsonObject {
    // Bound the buffered body; caller owns the response and must close it.
    val source = response.body.source()
    require(!source.request(1_048_577L))
    return Json.parseToJsonElement(source.readUtf8()).jsonObject
}
