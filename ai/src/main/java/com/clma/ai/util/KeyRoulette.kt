package com.clma.ai.util

import android.content.Context
import android.util.Log
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.Executors

/** Picks one API key out of a string that may contain several keys. */
interface KeyRoulette {
    fun next(keys: String, providerId: String = ""): String

    companion object {
        /** Random choice. */
        fun default(): KeyRoulette = RandomKeyRoulette()

        /** Least-recently-used choice, remembered per provider in cacheDir/lru_key_roulette.json. */
        fun lru(context: Context): KeyRoulette = LeastRecentlyUsedKeyRoulette(context)
    }
}

private val KEY_SEPARATORS = Regex("[\\s,]+")

/** Splits on whitespace and commas, trims, drops blanks and removes duplicates while keeping order. */
private fun splitKeys(keys: String): List<String> =
    keys.split(KEY_SEPARATORS).map(String::trim).filter(String::isNotBlank).distinct()

private class RandomKeyRoulette : KeyRoulette {
    override fun next(keys: String, providerId: String): String {
        val list = splitKeys(keys)
        return if (list.isEmpty()) keys else list.random()
    }
}

private const val STORE_FILE = "lru_key_roulette.json"
private const val DAY_MS = 24 * 60 * 60 * 1000L
private const val LOG_TAG = "KeyRoulette"

/** providerId -> (apiKey -> time it was last returned) */
private typealias UsageTable = Map<String, Map<String, Long>>

private val storeLock = Any()

/** Last state written, shared by all LRU instances because they share one file. Guarded by [storeLock]. */
private var lastKnown: UsageTable? = null

/** Writes happen in call order on one background thread, so next() does not wait for disk I/O. */
private val diskWriter = Executors.newSingleThreadExecutor { task ->
    Thread(task, "LruKeyRoulette-writer").apply { isDaemon = true }
}

/**
 * Chooses, for the given provider, the first key never used (or whose use is older than a day);
 * if every key was used recently, the one used longest ago. The choice is recorded with the current time.
 * Records of keys no longer in the list are dropped, and other providers whose records are all older than a day are dropped.
 * File format: JSON object {"<providerId>": {"<apiKey>": <epochMillis>, ...}, ...}.
 */
private class LeastRecentlyUsedKeyRoulette(context: Context) : KeyRoulette {
    private val appContext = context

    override fun next(keys: String, providerId: String): String {
        val list = splitKeys(keys)
        if (list.isEmpty()) return keys

        synchronized(storeLock) {
            val now = System.currentTimeMillis()
            val table = (lastKnown ?: readStore()).mapValuesTo(LinkedHashMap()) { it.value.toMutableMap() }

            val recent = (table[providerId] ?: emptyMap())
                .filterTo(LinkedHashMap()) { (key, usedAt) -> key in list && now - usedAt < DAY_MS }

            val chosen = list.firstOrNull { it !in recent } ?: recent.minBy { it.value }.key
            recent[chosen] = now
            table[providerId] = recent

            table.entries.removeAll { (id, usage) -> id != providerId && usage.values.all { now - it >= DAY_MS } }

            val snapshot: UsageTable = table.mapValues { it.value.toMap() }
            lastKnown = snapshot
            diskWriter.execute { writeStore(snapshot) }
            return chosen
        }
    }

    private fun storeFile() = File(appContext.cacheDir, STORE_FILE)

    private fun readStore(): UsageTable = try {
        val file = storeFile()
        if (file.exists()) Json.decodeFromString<UsageTable>(file.readText()) else emptyMap()
    } catch (e: Exception) {
        Log.w(LOG_TAG, "loadCache: failed to read LRU key cache, starting empty", e)
        emptyMap()
    }

    private fun writeStore(table: UsageTable) {
        try {
            storeFile().writeText(Json.encodeToString(table))
        } catch (e: Exception) {
            Log.w(LOG_TAG, "saveCache: failed to persist LRU key cache", e)
        }
    }
}
