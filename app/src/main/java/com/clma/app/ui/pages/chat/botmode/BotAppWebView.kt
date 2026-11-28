// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/published-apps/LocalAppView.tsx, server/chat-apps-mcp.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.chat.botmode

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.clma.app.data.datastore.ChatFontFamily
import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.ui.theme.resolveFilesDirFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.ByteArrayInputStream

private const val APP_ORIGIN = "https://bot-app.invalid"
private const val FONT_URL = "$APP_ORIGIN/chat-font"

internal data class AppCallbacks(
    val input: JsonObject,
    val result: JsonObject,
    val onCall: suspend (String, JsonObject) -> JsonObject,
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun BotAppWebView(
    html: String,
    display: DisplaySetting,
    callbackError: String,
    callbacks: AppCallbacks? = null,
) {
    val context = LocalContext.current
    val fontScale = LocalDensity.current.fontScale
    val scope = rememberCoroutineScope()
    val currentCallbacks by rememberUpdatedState(callbacks)
    val currentError by rememberUpdatedState(callbackError)
    val fontPath = display.chatCustomFontPath.takeIf { display.chatFontFamily == ChatFontFamily.CUSTOM }
    val font by produceState<ByteArray?>(null, fontPath) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                fontPath?.let { resolveFilesDirFile(context, it) }
                    ?.takeIf { it.isFile && it.length() in 1..4_194_304L }
                    ?.let { it.readBytes() }
            }.getOrNull()
        }
    }
    val hasBridge = callbacks != null && WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
    val document = remember(html, display.chatFontFamily, font != null, hasBridge, callbacks?.input, callbacks?.result) {
        val family = when (display.chatFontFamily) {
            ChatFontFamily.SERIF -> "serif"
            ChatFontFamily.MONOSPACE -> "monospace"
            else -> if (font == null) "sans-serif" else "CLmAChat, sans-serif"
        }
        val face = if (font == null) "" else "@font-face{font-family:CLmAChat;src:url($FONT_URL)}"
        sandboxDocument(html, "$face body{font-family:$family}", callbacks.takeIf { hasBridge })
    }
    key(document, fontScale, font) {
        var activeCall by remember { mutableStateOf<Job?>(null) }
        AndroidView(
            modifier = Modifier.fillMaxWidth().height(360.dp),
            factory = { webContext ->
                WebView(webContext).apply {
                    settings.javaScriptEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.blockNetworkLoads = true
                    settings.domStorageEnabled = false
                    settings.textZoom = (fontScale * 100).toInt().coerceIn(50, 300)
                    val fontBytes = font
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                            if (!request.isForMainFrame && request.url.toString() == FONT_URL && fontBytes != null) {
                                return WebResourceResponse(
                                    "font/ttf", null, 200, "OK",
                                    mapOf("Access-Control-Allow-Origin" to "null", "X-Content-Type-Options" to "nosniff"),
                                    ByteArrayInputStream(fontBytes),
                                )
                            }
                            return WebResourceResponse("text/plain", "UTF-8", null)
                        }
                    }
                    if (hasBridge) {
                        var busy = false
                        var lastCall = -1_000L
                        WebViewCompat.addWebMessageListener(this, "ClmaHost", setOf(APP_ORIGIN)) {
                            _, message, _, isMainFrame, reply ->
                            val raw = message.data
                            if (!isMainFrame || raw == null || raw.length > 36_000) return@addWebMessageListener
                            val request = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull()
                                ?: return@addWebMessageListener
                            val id = request["id"] as? JsonPrimitive ?: return@addWebMessageListener
                            val name = (request["name"] as? JsonPrimitive)?.content
                            val args = request["arguments"] as? JsonObject
                            val now = android.os.SystemClock.elapsedRealtime()
                            if (busy || now - lastCall < 1_000 || name.isNullOrBlank() || args == null) {
                                reply.postMessage(rpcReply(id, null, currentError))
                                return@addWebMessageListener
                            }
                            lastCall = now
                            busy = true
                            activeCall = scope.launch {
                                val result = try {
                                    currentCallbacks?.onCall?.invoke(name, args)
                                } catch (_: TimeoutCancellationException) {
                                    null
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    null
                                } finally {
                                    busy = false
                                }
                                reply.postMessage(rpcReply(id, result, currentError))
                            }
                        }
                    }
                    loadDataWithBaseURL(APP_ORIGIN, document, "text/html", "UTF-8", null)
                }
            },
            onReset = null,
            onRelease = { view ->
                activeCall?.cancel()
                if (hasBridge) WebViewCompat.removeWebMessageListener(view, "ClmaHost")
                view.stopLoading()
                view.destroy()
            },
        )
    }
}

private fun rpcReply(id: JsonPrimitive, result: JsonObject?, error: String): String = buildJsonObject {
    put("jsonrpc", "2.0")
    put("id", id)
    if (result != null) put("result", result) else put("error", buildJsonObject {
        put("code", -32000)
        put("message", error)
    })
}.toString()

private fun scriptLiteral(json: String) = json.replace("<", "\\u003c")

private fun sandboxDocument(html: String, style: String, callbacks: AppCallbacks?): String {
    val isolated = """
        <!doctype html><meta charset="utf-8">
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data: blob:; media-src data: blob:; font-src data: $FONT_URL; base-uri 'none'; form-action 'none'">
        <meta name="viewport" content="width=device-width,initial-scale=1">
        <style>$style</style>
    """.trimIndent() + html
    val bridge = if (callbacks == null) "" else """
        const send = message => frame.contentWindow.postMessage(message, "*");
        const notify = (method, params) => send({jsonrpc:"2.0", method, params});
        ClmaHost.onmessage = event => send(JSON.parse(event.data));
        addEventListener("message", event => {
            if (event.source !== frame.contentWindow || event.origin !== "null") return;
            const request = event.data;
            if (!request || request.jsonrpc !== "2.0") return;
            const id = request.id;
            const hasId = typeof id === "string" || Number.isSafeInteger(id);
            const respond = result => send({jsonrpc:"2.0", id, result});
            switch (request.method) {
                case "ui/initialize":
                    if (hasId) respond({
                        protocolVersion:"2026-01-26",
                        hostInfo:{name:"CLmA",version:"1.0"},
                        hostCapabilities:{serverTools:{}},
                        hostContext:{displayMode:"inline",availableDisplayModes:["inline"]}
                    });
                    break;
                case "ui/notifications/initialized":
                    notify("ui/notifications/tool-input", {arguments:${scriptLiteral(callbacks.input.toString())}});
                    notify("ui/notifications/tool-result", ${scriptLiteral(callbacks.result.toString())});
                    break;
                case "ping":
                    if (hasId) respond({});
                    break;
                case "tools/call":
                    if (hasId && typeof request.params?.name === "string") {
                        const args = request.params.arguments ?? {};
                        const body = JSON.stringify({id,name:request.params.name,arguments:args});
                        if (body.length <= 36000) {
                            ClmaHost.postMessage(body);
                            break;
                        }
                    }
                    // fall through
                default:
                    if (hasId) send({jsonrpc:"2.0",id,error:{code:-32601,message:"Method unavailable"}});
            }
        });
    """.trimIndent()
    return """
        <!doctype html><meta charset="utf-8">
        <meta name="viewport" content="width=device-width,initial-scale=1">
        <style>html,body,iframe{height:100%;width:100%;margin:0;border:0;display:block}</style>
        <iframe sandbox="allow-scripts" id="app"></iframe>
        <script>
        const frame = document.getElementById("app");
        $bridge
        frame.srcdoc = ${scriptLiteral(JsonPrimitive(isolated).toString())};
        </script>
    """.trimIndent()
}
