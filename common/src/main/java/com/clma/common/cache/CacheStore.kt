package com.clma.common.cache

/** Persistent backing store used by [LruCache]. Implementations decide how entries are kept on disk. */
interface CacheStore<K, V> {
    fun loadEntry(key: K): CacheEntry<V>?

    fun saveEntry(key: K, entry: CacheEntry<V>)

    fun remove(key: K)

    fun clear()

    fun loadAllEntries(): Map<K, CacheEntry<V>>

    fun keys(): Set<K>
}
