package com.clma.app.utils

import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SimpleCacheSpecTest {
    @Test
    fun expiredEntriesRemainCountedUntilReadOrCleaned() {
        val cache = SimpleCache<String, String>(expireAfterWriteMillis = 0)
        cache.put("a", "one")
        cache.put("b", "two")
        Thread.sleep(10)
        assertEquals(2, cache.size())
        assertNull(cache.getIfPresent("a"))
        assertEquals(1, cache.size())
        cache.cleanUp()
        assertEquals(0, cache.size())
    }

    @Test
    fun longExpiryPreservesReplacementsThroughCleanup() {
        val cache = SimpleCache.builder<String, String>().expireAfterWrite(1, TimeUnit.DAYS).build()
        cache.put("key", "old")
        cache.put("key", "new")
        Thread.sleep(10)
        cache.cleanUp()
        assertEquals(1, cache.size())
        assertEquals("new", cache.getIfPresent("key"))
    }

    @Test
    fun invalidationCanTargetOneOrAllKeys() {
        val cache = SimpleCache.builder<String, String>().build()
        cache.put("a", "one")
        cache.put("b", "two")
        cache.invalidate("a")
        assertNull(cache.getIfPresent("a"))
        assertEquals("two", cache.getIfPresent("b"))
        cache.invalidateAll()
        assertEquals(0, cache.size())
    }
}
