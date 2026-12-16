package com.clma.app.ui.components.webview

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.util.Log
import android.view.ViewGroup.LayoutParams
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

private const val TAG = "WebView"

sealed class WebContent {
    data class Url(
        val url: String,
        val additionalHttpHeaders: Map<String, String> = emptyMap(),
        val clearHistory: Boolean = false
    ) : WebContent()

    data class Data(
        val data: String,
        val baseUrl: String? = null,
        val encoding: String = "utf-8",
        val mimeType: String? = null,
        val historyUrl: String? = null
    ) : WebContent()

    data object NavigatorOnly : WebContent()
}

@Stable
class WebViewState(
    initialContent: WebContent = WebContent.NavigatorOnly,
    val interfaces: Map<String, Any> = emptyMap(),
    val settings: WebSettings.() -> Unit = {}
) {

    var content: WebContent by mutableStateOf(initialContent)
    internal var forceReload: Boolean by mutableStateOf(false)
    internal var lastLoadedData: WebContent.Data? = null

    var isLoading: Boolean by mutableStateOf(false)
        internal set
    var loadingProgress: Float by mutableFloatStateOf(0f)
        internal set

    var pageTitle: String? by mutableStateOf(null)
        internal set
    var currentUrl: String? by mutableStateOf(null)
        internal set

    var canGoBack: Boolean by mutableStateOf(false)
        internal set
    var canGoForward: Boolean by mutableStateOf(false)
        internal set

    var consoleMessages: List<ConsoleMessage> by mutableStateOf(emptyList())
        internal set

    var javaScriptEnabled: Boolean by mutableStateOf(true)

    internal var webView: WebView? by mutableStateOf(null)

    fun loadUrl(
        url: String,
        additionalHttpHeaders: Map<String, String> = emptyMap()
    ) {
        val current = content as? WebContent.Url
        forceReload = current?.url == url || forceReload
        content = WebContent.Url(url, additionalHttpHeaders)
    }

    fun loadData(
        data: String,
        baseUrl: String? = null,
        encoding: String = "utf-8",
        mimeType: String? = null,
        historyUrl: String? = null
    ) {
        content = WebContent.Data(data, baseUrl, encoding, mimeType, historyUrl)
    }

    fun reload() {
        forceReload = true
        webView?.reload()
        (content as? WebContent.Data)?.let { content = it.copy() }
    }

    fun goBack() {
        webView?.goBack()
    }

    fun goForward() {
        webView?.goForward()
    }

    fun stopLoading() {
        webView?.stopLoading()
    }

    fun clearHistory() {
        webView?.clearHistory()
    }

    fun pushConsoleMessage(message: ConsoleMessage) {
        consoleMessages += message
        if (consoleMessages.size <= 64) return
        consoleMessages = consoleMessages.takeLast(64)
    }
}

@Composable
fun rememberWebViewState(
    url: String = "about:blank",
    additionalHttpHeaders: Map<String, String> = emptyMap(),
    interfaces: Map<String, Any> = emptyMap(),
    settings: WebSettings.() -> Unit = {},
) = remember(url, additionalHttpHeaders) {
    WebViewState(WebContent.Url(url, additionalHttpHeaders), interfaces, settings)
}

@Composable
fun rememberWebViewState(
    data: String,
    baseUrl: String? = null,
    encoding: String = "utf-8",
    mimeType: String? = null,
    historyUrl: String? = null,
    interfaces: Map<String, Any> = emptyMap(),
    settings: WebSettings.() -> Unit = {},
) = remember(data, baseUrl, encoding, mimeType, historyUrl) {
    WebViewState(WebContent.Data(data, baseUrl, encoding, mimeType, historyUrl), interfaces, settings)
}

internal class MyWebChromeClient(private val state: WebViewState) : WebChromeClient() {
    override fun onReceivedTitle(view: WebView?, title: String?) {
        super.onReceivedTitle(view, title)
        state.pageTitle = title
    }

    override fun onProgressChanged(view: WebView?, newProgress: Int) {
        state.loadingProgress = newProgress / 100f
    }

    override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
        state.pushConsoleMessage(consoleMessage)
        with(consoleMessage) {
            when (messageLevel()) {
                ConsoleMessage.MessageLevel.ERROR, ConsoleMessage.MessageLevel.WARNING ->
                    Log.e(TAG, "onConsoleMessage:  ${message()}  ${lineNumber()}  ${sourceId()}")
                else -> Unit
            }
        }
        return super.onConsoleMessage(consoleMessage)
    }
}

internal class MyWebViewClient(private val state: WebViewState) : WebViewClient() {
    override fun shouldInterceptRequest(
        view: WebView,
        request: WebResourceRequest
    ): WebResourceResponse? {
        val local = WebViewLocalAssets.intercept(view.context.applicationContext, request.url)
        return local ?: super.shouldInterceptRequest(view, request)
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        state.isLoading = true
        state.currentUrl = url
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        with(state) {
            isLoading = false
            loadingProgress = 0f
            pageTitle = view?.title
            canGoBack = view?.canGoBack() == true
            canGoForward = view?.canGoForward() == true
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebView(
    state: WebViewState,
    modifier: Modifier = Modifier,
    onCreated: (WebView) -> Unit = {},
    onUpdated: (WebView) -> Unit = {},
) {
    val chrome = remember { MyWebChromeClient(state) }
    val pages = remember { MyWebViewClient(state) }
    Box(modifier) {
        AndroidView(
            modifier = Modifier.fillMaxWidth(),
            factory = { context ->
                WebView(context).also { view ->
                    view.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
                    state.webView = view
                    onCreated(view)
                    view.settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        allowContentAccess = true
                    }.apply(state.settings)
                    view.webChromeClient = chrome
                    view.webViewClient = pages
                    view.installBridges(state.interfaces)
                }
            },
            onReset = { view ->
                view.detachBridges(state.interfaces)
                Log.d(TAG, "AndroidView: Resetting WebView")
            },
            onRelease = { view -> view.disposeBrowser(state) },
            update = { view ->
                state.webView = view
                view.installBridges(state.interfaces)
                Log.d(TAG, "AndroidView: Updating WebView")
                view.settings.javaScriptEnabled = state.javaScriptEnabled
                view.renderRequest(state)
                onUpdated(view)
            },
        )
        if (state.isLoading) {
            LinearProgressIndicator(progress = { state.loadingProgress }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@SuppressLint("JavascriptInterface")
private fun WebView.installBridges(bridges: Map<String, Any>) {
    for ((name, instance) in bridges) addJavascriptInterface(instance, name)
}

private fun WebView.detachBridges(bridges: Map<String, Any>) {
    stopLoading()
    for (name in bridges.keys) removeJavascriptInterface(name)
}

private fun WebView.disposeBrowser(state: WebViewState) {
    if (state.webView === this) state.webView = null
    detachBridges(state.interfaces)
    webChromeClient = null
    webViewClient = WebViewClient()
    loadUrl("about:blank")
    clearHistory()
    removeAllViews()
    destroy()
    Log.d(TAG, "AndroidView: Releasing WebView")
}

internal inline fun needsUrlLoad(target: String, current: String?, force: () -> Boolean): Boolean =
    target.isNotEmpty() && (current.isNullOrBlank() || current != target || force())

private fun WebView.renderRequest(state: WebViewState) {
    when (val request = state.content) {
        WebContent.NavigatorOnly -> return
        is WebContent.Url -> {
            if (!needsUrlLoad(request.url, url) { state.forceReload }) return
            loadUrl(request.url, request.additionalHttpHeaders)
        }
        is WebContent.Data -> {
            if (request == state.lastLoadedData && !state.forceReload) return
            with(request) { loadDataWithBaseURL(baseUrl, data, mimeType, encoding, historyUrl) }
            state.lastLoadedData = request
        }
    }
    state.forceReload = false
}
