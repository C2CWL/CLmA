package com.clma.app.ui.components.webview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebViewLocalAssetsSpecTest {
    @Test
    fun virtualOriginConstantsStayTheSame() {
        assertEquals("https://rikkahub.local", WEB_VIEW_BASE_URL)
        assertEquals("https://rikkahub.local/assets", WEB_VIEW_ASSET_URL)
    }

    @Test
    fun assetPathsAreExtractedOnlyForLocalHostAndAssetsPrefix() {
        assertEquals("html/mermaid.min.js", WebViewLocalAssets.assetPathOf("rikkahub.local", "/assets/html/mermaid.min.js"))
        assertEquals("html/a.js", WebViewLocalAssets.assetPathOf("RIKKAHUB.LOCAL", "/assets/html/a.js"))
        assertNull(WebViewLocalAssets.assetPathOf("example.com", "/assets/html/a.js"))
        assertNull(WebViewLocalAssets.assetPathOf(null, "/assets/html/a.js"))
        assertNull(WebViewLocalAssets.assetPathOf("rikkahub.local", "/other/a.js"))
        assertNull(WebViewLocalAssets.assetPathOf("rikkahub.local", null))
        assertNull(WebViewLocalAssets.assetPathOf("rikkahub.local", "/assets/"))
        assertNull(WebViewLocalAssets.assetPathOf("rikkahub.local", "/assets/../secret"))
    }

    @Test
    fun mimeTypesFollowTheExtension() {
        assertEquals("text/javascript", WebViewLocalAssets.mimeTypeFor("a/b.JS"))
        assertEquals("text/javascript", WebViewLocalAssets.mimeTypeFor("b.mjs"))
        assertEquals("text/css", WebViewLocalAssets.mimeTypeFor("b.css"))
        assertEquals("text/html", WebViewLocalAssets.mimeTypeFor("b.htm"))
        assertEquals("application/json", WebViewLocalAssets.mimeTypeFor("b.json"))
        assertEquals("image/svg+xml", WebViewLocalAssets.mimeTypeFor("b.svg"))
        assertEquals("image/jpeg", WebViewLocalAssets.mimeTypeFor("b.jpeg"))
        assertEquals("font/woff2", WebViewLocalAssets.mimeTypeFor("b.woff2"))
        assertEquals("application/octet-stream", WebViewLocalAssets.mimeTypeFor("noext"))
        assertEquals("application/octet-stream", WebViewLocalAssets.mimeTypeFor("b.unknown"))
    }

    @Test
    fun textLikeResponsesUseUtf8() {
        assertEquals("UTF-8", WebViewLocalAssets.charsetFor("text/css"))
        assertEquals("UTF-8", WebViewLocalAssets.charsetFor("application/json"))
        assertEquals("UTF-8", WebViewLocalAssets.charsetFor("image/svg+xml"))
        assertNull(WebViewLocalAssets.charsetFor("image/png"))
        assertNull(WebViewLocalAssets.charsetFor("font/woff2"))
    }
}
