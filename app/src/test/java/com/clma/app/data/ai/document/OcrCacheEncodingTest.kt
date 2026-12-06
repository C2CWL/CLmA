package com.clma.app.data.ai.document

import com.clma.common.cache.CacheEntry
import com.clma.common.cache.CacheFileEncoding
import com.clma.common.cache.LruCache
import com.clma.common.cache.SingleFileCacheStore
import kotlinx.serialization.builtins.serializer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.crypto.spec.SecretKeySpec

class OcrCacheEncodingTest {
    @get:Rule val temp = TemporaryFolder()

    private val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
    private val codec = OcrCacheEncoding { key }
    private val oldFile get() = File(temp.root, "ocr_cache.json")
    private val newFile get() = File(temp.root, "ocr_cache.enc")
    private fun store(encoding: CacheFileEncoding = codec) = SingleFileCacheStore(
        newFile, String.serializer(), String.serializer(),
        encoding = encoding, legacyPlaintextFile = oldFile,
    )

    @Test fun upgradePreservesLegacyTextExactlyAndRemovesPlaintextAfterPublication() {
        val text = "候选文本\r\nmetadata  😀"
        oldFile.writeText("""{"entry":"候选文本\r\nmetadata  😀"}""")
        val legacyStaleTemp = File(oldFile.parentFile, "${oldFile.name}.tmp")
        legacyStaleTemp.writeText("obsolete raw text")
        val lru = LruCache(capacity = 256, store = store(), preloadFromStore = true)
        assertArrayEquals(text.encodeToByteArray(), requireNotNull(lru.get("entry")).encodeToByteArray())
        assertTrue(newFile.isFile)
        assertFalse(oldFile.exists())
        assertFalse(legacyStaleTemp.exists())
        assertFalse(newFile.readBytes().decodeToString().contains("候选文本"))
        assertEquals(text, store().loadEntry("entry")?.value)
    }

    @Test fun currentStructuredCacheKeepsItsExpiry() {
        oldFile.writeText("""{"entry":{"value":"cached","expiresAt":9999999999999}}""")
        assertEquals(CacheEntry("cached", 9999999999999), store().loadEntry("entry"))
        assertEquals(CacheEntry("cached", 9999999999999), store().loadEntry("entry"))
        assertFalse(oldFile.exists())
    }

    @Test fun unreadableKeyKeepsLegacyDataAndDoesNotWritePlaintext() {
        oldFile.writeText("""{"entry":"existing"}""")
        val fallback = LruCache(capacity = 256, store = store(OcrCacheEncoding { error("no keystore") }))
        assertEquals("existing", fallback.get("entry"))
        fallback.put("latest", "new")
        assertEquals("new", fallback.get("latest"))
        assertFalse(newFile.exists())
        assertEquals("""{"entry":"existing"}""", oldFile.readText())
    }

    @Test fun tamperedOrPlainReplacementDoesNotFallBackToLegacyFile() {
        store().saveEntry("entry", CacheEntry("stored", null))
        oldFile.writeText("""{"entry":"legacy"}""")
        val encrypted = newFile.readBytes()
        newFile.writeBytes(encrypted.also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() })
        assertNull(store().loadEntry("entry"))
        newFile.writeText("""{"entry":"replacement"}""")
        assertNull(store().loadEntry("entry"))
    }

    @Test fun writesAndEvictsWithoutPlainShadow() {
        val lru = LruCache(capacity = 1, store = store(), deleteOnEvict = true)
        lru.put("first", "old")
        lru.put("second", "new")
        assertEquals(setOf("second"), store().keys())
        assertEquals("new", store().loadEntry("second")?.value)
        store().clear()
        assertFalse(newFile.exists())
        assertFalse(oldFile.exists())
    }
}
