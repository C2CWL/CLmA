package com.clma.common.cache

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * In-memory LRU cache in front of a [CacheStore].
 *
 * - Access order decides eviction: when more than [capacity] entries are held, the least recently used one is dropped
 *   from memory, and also from [store] if [deleteOnEvict] is set.
 * - A miss in memory is looked up in [store]; valid entries found there are copied into memory.
 * - Expired entries are treated as absent. An expired entry found in the store is deleted from the store.
 * - Store failures are swallowed: the memory cache keeps working.
 */
class LruCache<K : Any, V>(
    private val capacity: Int,
    private val store: CacheStore<K, V>,
    private val deleteOnEvict: Boolean = false,
    preloadFromStore: Boolean = false,
    private val expireAfterWriteMillis: Long? = null,
) {
    private val guard = ReentrantLock()

    private val memory = object : LinkedHashMap<K, CacheEntry<V>>(capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, CacheEntry<V>>): Boolean {
            if (size <= capacity) return false
            if (deleteOnEvict) runCatching { store.remove(eldest.key) }
            return true
        }
    }

    init {
        if (preloadFromStore) {
            runCatching {
                val stored = store.loadAllEntries()
                guard.withLock {
                    val now = clock()
                    for ((key, entry) in stored) {
                        if (entry.isExpired(now)) runCatching { store.remove(key) } else memory[key] = entry
                        if (memory.size >= capacity) break
                    }
                }
            }
        }
    }

    fun get(key: K): V? {
        guard.withLock {
            val cached = memory[key]
            if (cached != null) {
                if (!cached.isExpired(clock())) return cached.value
                memory.remove(key)
            }
        }
        val stored = store.loadEntry(key) ?: return null
        if (stored.isExpired(clock())) {
            runCatching { store.remove(key) }
            return null
        }
        guard.withLock { memory[key] = stored }
        return stored.value
    }

    fun put(key: K, value: V) = put(key, value, expireAfterWriteMillis)

    fun put(key: K, value: V, ttlMillis: Long?) {
        val entry = CacheEntry(value, ttlMillis?.let { clock() + it })
        guard.withLock { memory[key] = entry }
        runCatching { store.saveEntry(key, entry) }
    }

    fun remove(key: K) {
        guard.withLock { memory.remove(key) }
        runCatching { store.remove(key) }
    }

    fun clear() {
        guard.withLock { memory.clear() }
        runCatching { store.clear() }
    }

    /** True when a non-expired entry exists in memory or in the store. Does not change recency and does not load into memory. */
    fun containsKey(key: K): Boolean {
        val live = guard.withLock { memory[key]?.let { !it.isExpired(clock()) } ?: false }
        if (live) return true
        val stored = store.loadEntry(key) ?: return false
        if (!stored.isExpired(clock())) return true
        runCatching { store.remove(key) }
        return false
    }

    fun size(): Int = guard.withLock { memory.size }

    fun keysInMemory(): Set<K> = guard.withLock {
        val now = clock()
        memory.entries.filterNot { it.value.isExpired(now) }.mapTo(HashSet()) { it.key }
    }
}

private fun clock(): Long = System.currentTimeMillis()
