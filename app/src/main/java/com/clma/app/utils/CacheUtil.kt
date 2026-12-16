package com.clma.app.utils

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class SimpleCache<K, V>(private val expireAfterWriteMillis: Long) {
    private class Entry<V>(val value: V) {
        val writtenAt = System.currentTimeMillis()
    }

    private val entries = ConcurrentHashMap<K, Entry<V>>()

    fun getIfPresent(key: K): V? {
        val entry = entries[key] ?: return null
        if (System.currentTimeMillis() - entry.writtenAt <= expireAfterWriteMillis) {
            return entry.value
        }
        entries.remove(key)
        return null
    }

    fun put(key: K, value: V) {
        entries[key] = Entry(value)
    }

    fun invalidate(key: K) {
        entries.remove(key)
    }

    fun invalidateAll() = entries.clear()

    fun cleanUp() {
        val now = System.currentTimeMillis()
        for ((key, entry) in entries) {
            if (now - entry.writtenAt > expireAfterWriteMillis) entries.remove(key)
        }
    }

    fun size(): Int = entries.size

    companion object {
        fun <K, V> builder(): Builder<K, V> = Builder()
    }

    class Builder<K, V> {
        private var expiryMillis = Long.MAX_VALUE

        fun expireAfterWrite(duration: Long, unit: TimeUnit): Builder<K, V> = apply {
            expiryMillis = unit.toMillis(duration)
        }

        fun build(): SimpleCache<K, V> = SimpleCache(expiryMillis)
    }
}
