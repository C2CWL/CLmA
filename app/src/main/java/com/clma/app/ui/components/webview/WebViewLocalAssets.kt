package com.clma.app.ui.components.webview

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse

/**
 * Virtual origin used by in-app WebViews (loadDataWithBaseURL). The host name is kept as is so
 * pages and stored content that reference it keep working.
 */
const val WEB_VIEW_BASE_URL = "https://rikkahub.local"

/** Prefix under [WEB_VIEW_BASE_URL] that is served from the app's assets folder. */
const val WEB_VIEW_ASSET_URL = "$WEB_VIEW_BASE_URL/assets"

private const val LOCAL_HOST = "rikkahub.local"
private const val ASSETS_PREFIX = "/assets/"

/**
 * Serves https://rikkahub.local/assets/<path> from assets/<path>, so bundled libraries such as
 * mermaid or KaTeX load locally instead of from a CDN.
 */
internal object WebViewLocalAssets {
    private val mimeTypes = mapOf(
        "js" to "text/javascript",
        "mjs" to "text/javascript",
        "css" to "text/css",
        "html" to "text/html",
        "htm" to "text/html",
        "json" to "application/json",
        "svg" to "image/svg+xml",
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "webp" to "image/webp",
        "woff2" to "font/woff2",
        "woff" to "font/woff",
        "ttf" to "font/ttf",
    )

    fun intercept(context: Context, uri: Uri): WebResourceResponse? {
        val assetPath = assetPathOf(uri.host, uri.path) ?: return null
        val mime = mimeTypeFor(assetPath)
        return runCatching {
            WebResourceResponse(mime, charsetFor(mime), context.assets.open(assetPath))
        }.getOrNull()
    }

    /** Asset path for a request, or null when the request is not a safe local asset request. */
    internal fun assetPathOf(host: String?, path: String?): String? {
        if (host == null || !host.equals(LOCAL_HOST, ignoreCase = true)) return null
        if (path == null || !path.startsWith(ASSETS_PREFIX)) return null
        val relative = path.substring(ASSETS_PREFIX.length)
        if (relative.isEmpty() || relative.contains("..")) return null
        return relative
    }

    internal fun mimeTypeFor(path: String): String {
        val dot = path.lastIndexOf('.')
        val extension = if (dot >= 0) path.substring(dot + 1).lowercase() else ""
        return mimeTypes[extension] ?: "application/octet-stream"
    }

    /** Text-like responses are decoded as UTF-8; binary ones have no charset. */
    internal fun charsetFor(mime: String): String? =
        if (mime.startsWith("text/") || mime.endsWith("json") || mime.endsWith("xml")) "UTF-8" else null
}
