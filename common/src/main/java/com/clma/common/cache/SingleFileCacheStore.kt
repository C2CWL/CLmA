package com.clma.common.cache

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

class SingleFileCacheStore<K : Any, V : Any>(
    private val file: File,
    private val keySerializer: KSerializer<K>,
    private val valueSerializer: KSerializer<V>,
    private val json: Json = Json { prettyPrint = false; ignoreUnknownKeys = true; allowStructuredMapKeys = true },
    private val encoding: CacheFileEncoding? = null,
    private val legacyPlaintextFile: File? = null,
) : CacheStore<K, V> {
    init {
        require(legacyPlaintextFile == null || (encoding != null && legacyPlaintextFile != file))
    }

    private val lock = ReentrantLock()
    private val entrySerializer = cacheEntrySerializer(valueSerializer)
    private val mapEntrySerializer = MapSerializer(keySerializer, entrySerializer)

    override fun loadEntry(key: K): CacheEntry<V>? = lock.withLock {
        val all = safeReadMap()
        all[key]
    }

    override fun saveEntry(key: K, entry: CacheEntry<V>) = lock.withLock {
        val all = safeReadMap().toMutableMap()
        all[key] = entry
        safeWriteMap(all)
    }

    override fun remove(key: K) = lock.withLock {
        val all = safeReadMap().toMutableMap()
        if (all.remove(key) != null) {
            safeWriteMap(all)
        }
    }

    override fun clear() = lock.withLock {
        removeLegacyFiles()
        if (file.exists()) {
            if (!file.delete()) {
                safeWriteMap(emptyMap())
            }
        }
    }

    override fun loadAllEntries(): Map<K, CacheEntry<V>> = lock.withLock { safeReadMap() }

    override fun keys(): Set<K> = lock.withLock { safeReadMap().keys }

    private fun safeReadMap(): Map<K, CacheEntry<V>> = try {
        val protectedExists = file.exists()
        val source = if (protectedExists) file else legacyPlaintextFile
        if (source == null || !source.exists()) {
            emptyMap()
        } else {
            val stored = source.readBytes()
            val codec = encoding?.takeIf { protectedExists }
            val text = try {
                if (codec == null) stored.decodeToString() else {
                    val decoded = codec.decode(stored)
                    try { decoded.decodeToString() } finally { decoded.fill(0) }
                }
            } finally {
                stored.fill(0)
            }
            if (text.isBlank()) {
                emptyMap()
            } else {
                val parsed = try {
                    json.decodeFromString(mapEntrySerializer, text)
                } catch (_: Exception) {
                    val legacy = json.decodeFromString(MapSerializer(keySerializer, valueSerializer), text)
                    legacy.mapValues { CacheEntry(value = it.value, expiresAt = null) }
                }
                if (protectedExists) {
                    // Possible interruption just after publishing the protected version.
                    removeLegacyFiles()
                } else {
                    // If the key or file move fails, preserve the old readable cache and
                    // allow this request to reuse exactly the stored OCR text.
                    runCatching { safeWriteMap(parsed) }
                }
                parsed
            }
        }
    } catch (_: Exception) {
        // An unreadable protected cache is a miss, never a reason to use legacy plaintext.
        emptyMap()
    }

    private fun removeLegacyFiles() {
        legacyPlaintextFile?.let { legacy ->
            legacy.delete()
            File(legacy.parentFile, "${legacy.name}.tmp").delete()
        }
    }

    private fun safeWriteMap(map: Map<K, CacheEntry<V>>) {
        ensureParentDir(file)
        val text = json.encodeToString(mapEntrySerializer, map)
        val codec = encoding
        if (codec == null) {
            atomicWrite(file, text)
        } else {
            val plaintext = text.encodeToByteArray()
            val protected = try { codec.encode(plaintext) } finally { plaintext.fill(0) }
            val temp = Files.createTempFile(file.parentFile!!.toPath(), "protected-cache-", ".tmp")
            try {
                FileOutputStream(temp.toFile()).use {
                    it.write(protected)
                    it.fd.sync()
                }
                // Do not delete the old cache first. If this move fails, use the old file.
                Files.move(temp, file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
                removeLegacyFiles()
            } finally {
                Files.deleteIfExists(temp)
            }
        }
    }
}
