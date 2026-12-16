package com.clma.common.cache

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * [CacheStore] that keeps one JSON file per key inside [dir].
 * File name: keyCodec.toFileName(key) + ".json".
 * File content: the [CacheEntry] object, e.g. {"value":...,"expiresAt":...}; "expiresAt" is left out when null.
 * Older files that contain only the bare value are still readable and are treated as never expiring.
 */
class PerKeyFileCacheStore<K : Any, V : Any>(
    private val dir: File,
    private val keyCodec: KeyCodec<K>,
    private val valueSerializer: KSerializer<V>,
    private val json: Json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
    },
) : CacheStore<K, V> {
    private val guard = ReentrantLock()
    private val entries = cacheEntrySerializer(valueSerializer)

    private fun fileOf(key: K) = File(dir, keyCodec.toFileName(key) + SUFFIX)

    private fun jsonFiles(): List<File> {
        if (!dir.exists()) return emptyList()
        return dir.listFiles { f -> f.isFile && f.name.endsWith(SUFFIX) }?.toList().orEmpty()
    }

    private fun read(file: File): CacheEntry<V>? {
        val text = file.readText()
        runCatching { json.decodeFromString(entries, text) }.getOrNull()?.let { return it }
        return runCatching { CacheEntry<V>(json.decodeFromString(valueSerializer, text)) }.getOrNull()
    }

    override fun loadEntry(key: K): CacheEntry<V>? = guard.withLock {
        val file = fileOf(key)
        if (file.exists()) read(file) else null
    }

    override fun saveEntry(key: K, entry: CacheEntry<V>) = guard.withLock {
        val file = fileOf(key)
        ensureParentDir(file)
        atomicWrite(file, json.encodeToString(entries, entry))
    }

    override fun remove(key: K) = guard.withLock {
        val file = fileOf(key)
        if (file.exists()) runCatching { file.delete() }
        Unit
    }

    override fun clear() = guard.withLock {
        jsonFiles().forEach { runCatching { it.delete() } }
    }

    override fun loadAllEntries(): Map<K, CacheEntry<V>> = guard.withLock {
        val out = LinkedHashMap<K, CacheEntry<V>>()
        for (file in jsonFiles()) {
            val key = keyCodec.fromFileName(file.name.removeSuffix(SUFFIX)) ?: continue
            val entry = read(file) ?: continue
            out[key] = entry
        }
        out
    }

    override fun keys(): Set<K> = guard.withLock {
        jsonFiles().mapNotNullTo(LinkedHashSet()) { keyCodec.fromFileName(it.name.removeSuffix(SUFFIX)) }
    }

    private companion object {
        const val SUFFIX = ".json"
    }
}
