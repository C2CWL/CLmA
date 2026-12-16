package com.clma.common.cache

import kotlinx.serialization.builtins.serializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Locks the on-disk format of PerKeyFileCacheStore: file names are unpadded URL-safe Base64 of the
 * JSON form of the key, contents are {"value":...,"expiresAt":...} (expiresAt omitted when null),
 * and legacy files holding a bare value still load. The fixtures under cache-fixtures describe the
 * format as written by the implementation that existed before the rewrite.
 */
class PerKeyFileCacheStoreFormatCompatTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val fixtureNames = listOf("ImFiYyI.json", "Ingi.json", "ImEvYitjPWQi.json", "IuS4reaWhyBrZXki.json", "ImJhZCI.json")

    private fun fixtureDir(): File {
        val dir = tmp.newFolder("cache")
        for (n in fixtureNames) {
            val stream = javaClass.classLoader!!.getResourceAsStream("cache-fixtures/$n")!!
            File(dir, n).writeBytes(stream.use { it.readBytes() })
        }
        return dir
    }

    private fun store(dir: File) = PerKeyFileCacheStore(
        dir = dir,
        keyCodec = Base64JsonKeyCodec(String.serializer()),
        valueSerializer = String.serializer(),
    )

    @Test
    fun keyFileNamesAreUnpaddedUrlSafeBase64OfJsonKey() {
        val codec = Base64JsonKeyCodec(String.serializer())
        assertEquals("ImFiYyI", codec.toFileName("abc"))
        assertEquals("ImEvYitjPWQi", codec.toFileName("a/b+c=d"))
        assertEquals("IuS4reaWhyBrZXki", codec.toFileName("中文 key"))
        assertEquals("abc", codec.fromFileName("ImFiYyI"))
        assertEquals("中文 key", codec.fromFileName("IuS4reaWhyBrZXki"))
        assertNull(codec.fromFileName("!!!not base64 or json"))
    }

    @Test
    fun readsFixtures() {
        val s = store(fixtureDir())
        assertEquals(CacheEntry("hello world", 4102444800000L), s.loadEntry("abc"))
        assertEquals(CacheEntry("legacy plain", null), s.loadEntry("a/b+c=d"))
        assertEquals(CacheEntry("expired", 1000L), s.loadEntry("中文 key"))
        assertNull(s.loadEntry("bad"))
        assertEquals(setOf("abc", "x", "a/b+c=d", "中文 key", "bad"), s.keys())
        val all = s.loadAllEntries()
        assertEquals(CacheEntry("hello world", 4102444800000L), all["abc"])
        assertEquals(CacheEntry("legacy plain", null), all["a/b+c=d"])
        assertTrue(!all.containsKey("bad"))
    }

    @Test
    fun writesByteIdenticalFiles() {
        val dir = tmp.newFolder("write")
        val s = store(dir)
        s.saveEntry("abc", CacheEntry("hello world", 4102444800000L))
        s.saveEntry("a/b+c=d", CacheEntry("v2", null))
        assertEquals("{\"value\":\"hello world\",\"expiresAt\":4102444800000}", File(dir, "ImFiYyI.json").readText())
        assertEquals("{\"value\":\"v2\"}", File(dir, "ImEvYitjPWQi.json").readText())
        assertEquals(setOf("ImFiYyI.json", "ImEvYitjPWQi.json"), dir.list()!!.toSet())
    }

    @Test
    fun overwritingLegacyFileKeepsNameAndNewFormat() {
        val dir = fixtureDir()
        val s = store(dir)
        s.saveEntry("a/b+c=d", CacheEntry("legacy plain", null))
        assertEquals("{\"value\":\"legacy plain\"}", File(dir, "ImEvYitjPWQi.json").readText())
    }

    @Test
    fun removeAndClearOnlyTouchJsonFiles() {
        val dir = fixtureDir()
        File(dir, "keep.txt").writeText("k")
        val s = store(dir)
        s.remove("abc")
        assertTrue(!File(dir, "ImFiYyI.json").exists())
        s.clear()
        assertEquals(setOf("keep.txt"), dir.list()!!.toSet())
    }
}
