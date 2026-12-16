package com.clma.common.cache

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LruCacheCharacterizationTest {
    private class MemStore<K : Any, V : Any> : CacheStore<K, V> {
        val data = LinkedHashMap<K, CacheEntry<V>>()
        val removed = mutableListOf<K>()
        override fun loadEntry(key: K) = data[key]
        override fun saveEntry(key: K, entry: CacheEntry<V>) { data[key] = entry }
        override fun remove(key: K) { removed += key; data.remove(key) }
        override fun clear() { data.clear() }
        override fun loadAllEntries(): Map<K, CacheEntry<V>> = LinkedHashMap(data)
        override fun keys(): Set<K> = data.keys
    }

    @Test
    fun putGetRemoveClear() {
        val st = MemStore<String, String>()
        val c = LruCache<String, String>(10, st)
        c.put("a", "1")
        assertEquals("1", c.get("a"))
        assertEquals(CacheEntry("1", null), st.data["a"])
        assertTrue(c.containsKey("a"))
        c.remove("a")
        assertNull(c.get("a"))
        assertFalse(st.data.containsKey("a"))
        c.put("b", "2"); c.clear()
        assertEquals(0, c.size())
        assertTrue(st.data.isEmpty())
    }

    @Test
    fun loadsFromStoreOnMissAndCaches() {
        val st = MemStore<String, String>()
        st.data["s"] = CacheEntry("stored", null)
        val c = LruCache<String, String>(10, st)
        assertEquals(0, c.size())
        assertEquals("stored", c.get("s"))
        assertEquals(1, c.size())
        assertTrue(c.containsKey("s"))
    }

    @Test
    fun evictsLeastRecentlyUsedAndOptionallyDeletesFromStore() {
        val st = MemStore<String, String>()
        val c = LruCache<String, String>(2, st, deleteOnEvict = true)
        c.put("a", "1"); c.put("b", "2")
        c.get("a")
        c.put("c", "3")
        assertEquals(setOf("a", "c"), c.keysInMemory())
        assertEquals(listOf("b"), st.removed)
        assertFalse(st.data.containsKey("b"))

        val st2 = MemStore<String, String>()
        val c2 = LruCache<String, String>(2, st2)
        c2.put("a", "1"); c2.put("b", "2"); c2.put("c", "3")
        assertEquals(setOf("b", "c"), c2.keysInMemory())
        assertTrue(st2.data.containsKey("a"))
    }

    @Test
    fun expiredEntriesAreTreatedAsMissingAndRemovedFromStore() {
        val st = MemStore<String, String>()
        val c = LruCache<String, String>(10, st)
        c.put("e", "v", -1000L)
        assertNull(c.get("e"))
        assertTrue(st.removed.contains("e"))
        st.data["f"] = CacheEntry("v", 1L)
        assertNull(c.get("f"))
        assertFalse(c.containsKey("f"))
        assertFalse(st.data.containsKey("f"))
    }

    @Test
    fun ttlSetsExpiresAtInTheFuture() {
        val st = MemStore<String, String>()
        val c = LruCache<String, String>(10, st, expireAfterWriteMillis = 60_000L)
        val before = System.currentTimeMillis()
        c.put("k", "v")
        val exp = st.data["k"]!!.expiresAt!!
        assertTrue(exp >= before + 60_000L && exp <= System.currentTimeMillis() + 60_000L)
        c.put("k2", "v", null)
        assertNull(st.data["k2"]!!.expiresAt)
        assertEquals("v", c.get("k"))
    }

    @Test
    fun preloadSkipsExpiredAndStopsAtCapacity() {
        val st = MemStore<String, String>()
        st.data["x1"] = CacheEntry("1", 1L)
        st.data["x2"] = CacheEntry("2", null)
        st.data["x3"] = CacheEntry("3", null)
        st.data["x4"] = CacheEntry("4", null)
        val c = LruCache<String, String>(2, st, preloadFromStore = true)
        assertEquals(2, c.size())
        assertEquals(setOf("x2", "x3"), c.keysInMemory())
        assertFalse(st.data.containsKey("x1"))
    }

    @Test
    fun expiredInMemoryEntryIsNotCountedInKeys() {
        val st = MemStore<String, String>()
        val c = LruCache<String, String>(10, st)
        c.put("live", "1")
        c.put("dead", "2", -5L)
        assertEquals(setOf("live"), c.keysInMemory())
        assertEquals(2, c.size())
        assertFalse(c.containsKey("dead"))
    }

    @Test
    fun cacheEntryExpiryBoundary() {
        assertFalse(CacheEntry("v").isExpired(Long.MAX_VALUE))
        assertTrue(CacheEntry("v", 100L).isExpired(100L))
        assertFalse(CacheEntry("v", 100L).isExpired(99L))
    }
}
