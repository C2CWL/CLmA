package com.clma.oauth

import android.content.Context
import androidx.annotation.StringRes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration

/** What the browser delivered to the redirect URI. Exactly one of [code] / [error] is meaningful. */
data class OAuthCallback(
    val code: String?,
    val state: String,
    val error: String?,
    val errorDescription: String?,
)

/**
 * A short-lived HTTP listener on 127.0.0.1 that receives OAuth redirects.
 *
 * - The listener starts with the first open session and stops when the last one closes.
 * - Several sessions can be open at once; the `state` query parameter picks the session.
 * - The advertised redirect URI uses the host name `localhost` (not the IP literal), because
 *   some authorization servers sit behind firewalls that reject IP-literal URLs during dynamic
 *   client registration. Its exact form is `http://localhost:<port><callbackPath>`.
 */
class OAuthLoopbackCallbackServer(
    private val port: Int = 0,
    callbackPath: String = "/oauth/callback",
) {
    private val path: String = callbackPath

    init {
        require(port in 0..65535) { "非法的 OAuth 回调端口: $port" }
        require(path.startsWith("/") && !path.startsWith("//")) {
            "OAuth callbackPath 必须是以单个 / 开头的绝对路径"
        }
        require(path.none { it == '?' || it == '#' }) {
            "OAuth callbackPath 不能包含 query 或 fragment"
        }
    }

    private class Pending {
        val outcome = CompletableDeferred<OAuthCallback>()
        val answered = AtomicBoolean(false)
    }

    private val guard = Mutex()
    private val pending = ConcurrentHashMap<String, Pending>()
    private var engine: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null
    private var activeUri: String? = null

    @Volatile
    private var uiContext: Context? = null

    /** Opens a session without a foreground service (the caller keeps the process alive). */
    suspend fun openSession(expectedState: String): OAuthLoopbackCallbackSession =
        open(expectedState, null)

    /**
     * Opens a session backed by [OAuthCallbackForegroundService]. Call while the app is visible;
     * when this returns the service is already in the foreground and the browser can be opened.
     * The context is also used to localize the pages shown in the browser.
     */
    suspend fun openSession(context: Context, expectedState: String): OAuthLoopbackCallbackSession =
        open(expectedState, context.applicationContext)

    private suspend fun open(state: String, appContext: Context?): OAuthLoopbackCallbackSession {
        require(state.isNotBlank()) { "OAuth state 不能为空" }
        val entry = Pending()
        return guard.withLock {
            if (appContext != null) uiContext = appContext
            check(pending.putIfAbsent(state, entry) == null) { "OAuth state 已存在待处理的授权会话" }
            try {
                val uri = startIfNeeded()
                if (appContext != null) {
                    check(OAuthCallbackForegroundService.acquire(appContext, state)) {
                        "无法启动 OAuth 回调前台服务"
                    }
                }
                OAuthLoopbackCallbackSession(uri, state, entry.outcome, appContext, this)
            } catch (e: Exception) {
                pending.remove(state, entry)
                if (appContext != null) OAuthCallbackForegroundService.release(appContext, state)
                shutdownWhenEmpty()
                throw e
            }
        }
    }

    private suspend fun startIfNeeded(): String {
        activeUri?.let { return it }
        val created = embeddedServer(CIO, host = BIND_ADDRESS, port = port) {
            routing { get(path) { onRedirect(call) } }
        }
        try {
            created.startSuspend(wait = false)
            val boundPort = created.engine.resolvedConnectors().single().port
            val uri = "http://$ADVERTISED_HOST:$boundPort$path"
            engine = created
            activeUri = uri
            return uri
        } catch (e: Exception) {
            runCatching { created.stop(gracePeriodMillis = 0, timeoutMillis = 1_000) }
            throw e
        }
    }

    private suspend fun onRedirect(call: ApplicationCall) {
        call.response.header(HttpHeaders.CacheControl, "no-store")
        val query = call.request.queryParameters
        val state = query["state"]
        val entry = if (state.isNullOrBlank()) null else pending[state]
        val code = query["code"]
        val error = query["error"]

        if (entry == null || state == null || (code.isNullOrBlank() && error.isNullOrBlank())) {
            respond(call, HttpStatusCode.BadRequest, Page.INVALID)
            return
        }
        if (!entry.answered.compareAndSet(false, true)) {
            respond(call, HttpStatusCode.Conflict, Page.ALREADY_HANDLED)
            return
        }
        val delivered = OAuthCallback(
            code = code,
            state = state,
            error = error,
            errorDescription = query["error_description"],
        )
        try {
            respond(call, HttpStatusCode.OK, if (error != null) Page.DENIED else Page.SUCCESS)
        } finally {
            entry.outcome.complete(delivered)
        }
    }

    private suspend fun respond(call: ApplicationCall, status: HttpStatusCode, page: Page) {
        call.respondText(render(page), ContentType.Text.Html, status)
    }

    internal suspend fun finish(
        state: String,
        outcome: CompletableDeferred<OAuthCallback>,
        appContext: Context?,
    ) {
        guard.withLock {
            val entry = pending[state]
            if (entry != null && entry.outcome === outcome) pending.remove(state, entry)
            outcome.cancel()
            if (appContext != null) OAuthCallbackForegroundService.release(appContext, state)
            shutdownWhenEmpty()
        }
    }

    private suspend fun shutdownWhenEmpty() {
        if (pending.isNotEmpty()) return
        engine?.stopSuspend(gracePeriodMillis = 0, timeoutMillis = 1_000)
        engine = null
        activeUri = null
        uiContext = null
    }

    // ---- browser pages ----

    private enum class Page(
        val css: String,
        val glyph: String,
        @StringRes val title: Int,
        val titleEn: String,
        @StringRes val body: Int,
        val bodyEn: String,
        @StringRes val hint: Int,
        val hintEn: String,
    ) {
        SUCCESS(
            "ok", "&#10003;",
            R.string.oauth_callback_success_title, "Authorization complete",
            R.string.oauth_callback_success_message, "The account has been connected successfully.",
            R.string.oauth_callback_success_hint, "You can close this tab and return to CLmA.",
        ),
        DENIED(
            "bad", "&#10005;",
            R.string.oauth_callback_error_title, "Authorization failed",
            R.string.oauth_callback_error_message, "The authorization provider did not approve this request.",
            R.string.oauth_callback_error_hint, "Close this tab and try again from CLmA.",
        ),
        INVALID(
            "warn", "!",
            R.string.oauth_callback_invalid_title, "Invalid authorization callback",
            R.string.oauth_callback_invalid_message, "The authorization callback is missing information or has expired.",
            R.string.oauth_callback_invalid_hint, "Return to CLmA and start the authorization again.",
        ),
        ALREADY_HANDLED(
            "info", "i",
            R.string.oauth_callback_handled_title, "Authorization already handled",
            R.string.oauth_callback_handled_message, "This authorization callback has already been handled.",
            R.string.oauth_callback_handled_hint, "You can safely close this tab and return to CLmA.",
        ),
    }

    private fun text(@StringRes id: Int, fallback: String): String =
        uiContext?.getString(id) ?: fallback

    private fun render(page: Page): String {
        val title = text(page.title, page.titleEn).html()
        val body = text(page.body, page.bodyEn).html()
        val hint = text(page.hint, page.hintEn).html()
        val lang = uiContext?.resources?.configuration?.locales?.get(0)?.toLanguageTag()?.html() ?: "en"
        return buildString {
            append("<!doctype html>\n<html lang=\"").append(lang).append("\">\n<head>\n")
            append("<meta charset=\"utf-8\">\n")
            append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, viewport-fit=cover\">\n")
            append("<meta name=\"color-scheme\" content=\"light dark\">\n")
            append("<title>").append(title).append(" · CLmA</title>\n")
            append("<style>").append(PAGE_CSS).append("</style>\n</head>\n")
            append("<body class=\"").append(page.css).append("\">\n")
            append("<main role=\"status\" aria-live=\"polite\">\n")
            append("<p class=\"app\">CLmA</p>\n")
            append("<div class=\"head\"><span class=\"badge\" aria-hidden=\"true\">")
                .append(page.glyph).append("</span><h1>").append(title).append("</h1></div>\n")
            append("<p class=\"msg\">").append(body).append("</p>\n")
            append("<p class=\"tip\">").append(hint).append("</p>\n")
            append("</main>\n</body>\n</html>")
        }
    }

    private fun String.html(): String = buildString(length) {
        for (c in this@html) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(c)
            }
        }
    }

    private companion object {
        const val BIND_ADDRESS = "127.0.0.1"
        const val ADVERTISED_HOST = "localhost"

        val PAGE_CSS = """
            :root{color-scheme:light dark;font-family:system-ui,-apple-system,Roboto,"Segoe UI",sans-serif;
              --bg:#fafafa;--fg:#1f1f1f;--sub:#616161;--line:#e0e0e0;--tint:#1e66d0}
            @media (prefers-color-scheme:dark){:root{--bg:#1b1b1d;--fg:#ececec;--sub:#b4b4b4;--line:#38383c}}
            body{margin:0;min-height:100svh;display:flex;align-items:center;justify-content:center;
              background:var(--bg);color:var(--fg);padding:max(28px,env(safe-area-inset-top)) 22px max(28px,env(safe-area-inset-bottom))}
            body.ok{--tint:#1f8a43}body.bad{--tint:#cf3a2e}body.warn{--tint:#a85d00}
            main{width:100%;max-width:500px}
            .app{margin:0 0 40px;font-weight:600;font-size:19px}
            .head{display:flex;align-items:center;gap:16px}
            .badge{flex:none;width:44px;height:44px;border-radius:999px;border:2px solid var(--tint);color:var(--tint);
              display:flex;align-items:center;justify-content:center;font-weight:700;font-size:22px}
            h1{margin:0;font-size:clamp(26px,7vw,32px);font-weight:600;line-height:1.25}
            .msg{margin:24px 0 0;color:var(--sub);font-size:clamp(17px,4.5vw,19px);line-height:1.6}
            .tip{margin:30px 0 0;padding-top:22px;border-top:1px solid var(--line);color:var(--sub);
              font-size:clamp(16px,4.2vw,17px);line-height:1.55}
        """.trimIndent()
    }
}

/** One pending authorization. Always [close] it, whether or not a callback arrived. */
class OAuthLoopbackCallbackSession internal constructor(
    val redirectUri: String,
    private val state: String,
    private val outcome: CompletableDeferred<OAuthCallback>,
    private val appContext: Context?,
    private val server: OAuthLoopbackCallbackServer,
) {
    private val done = AtomicBoolean(false)

    /** The callback for this session, or null if none arrived within [timeout]. */
    suspend fun awaitCallback(timeout: Duration): OAuthCallback? =
        withTimeoutOrNull(timeout) { outcome.await() }

    /** Idempotent; releases the state, the foreground hold and (if idle) the listener. */
    suspend fun close() {
        if (done.compareAndSet(false, true)) server.finish(state, outcome, appContext)
    }
}
