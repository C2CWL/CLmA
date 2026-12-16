package com.clma.app.ui.components.webview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

class WebViewContentCacheSpecTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val helloSha = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"

    @Test
    fun idIsTheLowercaseSha256OfTheContent() {
        assertEquals(helloSha, WebViewContentCache.sha256Hex("hello"))
        assertEquals(helloSha, WebViewContentCache.store(tmp.root, "hello"))
        assertTrue(File(tmp.root, "webview_content/$helloSha").isFile)
    }

    @Test
    fun only64CharLowercaseHexIdsAreAccepted() {
        assertTrue(WebViewContentCache.isValidId(helloSha))
        assertFalse(WebViewContentCache.isValidId(helloSha.uppercase()))
        assertFalse(WebViewContentCache.isValidId(helloSha.dropLast(1)))
        assertFalse(WebViewContentCache.isValidId("../" + helloSha.drop(3)))
        assertNull(WebViewContentCache.load(tmp.root, helloSha.uppercase()))
        assertNull(WebViewContentCache.load(tmp.root, helloSha))
    }

    @Test
    fun storingAgainKeepsExistingFileContent() {
        val id = WebViewContentCache.store(tmp.root, "hello")
        val f = File(tmp.root, "webview_content/$id")
        f.writeText("changed")
        WebViewContentCache.store(tmp.root, "hello")
        assertEquals("changed", WebViewContentCache.load(tmp.root, id))
    }

    @Test
    fun entriesOlderThanSevenDaysAreRemovedOnStore() {
        val oldId = WebViewContentCache.store(tmp.root, "old")
        val recentId = WebViewContentCache.store(tmp.root, "recent")
        val old = File(tmp.root, "webview_content/$oldId")
        val recent = File(tmp.root, "webview_content/$recentId")
        val now = System.currentTimeMillis()
        old.setLastModified(now - TimeUnit.DAYS.toMillis(8))
        recent.setLastModified(now - TimeUnit.DAYS.toMillis(6))
        WebViewContentCache.store(tmp.root, "new")
        assertFalse(old.exists())
        assertTrue(recent.exists())
    }
}
