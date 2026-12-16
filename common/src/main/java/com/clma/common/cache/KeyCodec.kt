package com.clma.common.cache

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.util.Base64

/** Maps cache keys to file names and back. */
interface KeyCodec<K : Any> {
    fun toFileName(key: K): String
    fun fromFileName(name: String): K?
}

/**
 * File name = URL-safe Base64 (no padding) of the UTF-8 JSON encoding of the key.
 * Names that cannot be decoded yield null.
 */
class Base64JsonKeyCodec<K : Any>(
    private val keySerializer: KSerializer<K>,
    private val json: Json = Json { allowStructuredMapKeys = true },
) : KeyCodec<K> {
    override fun toFileName(key: K): String {
        val encoded = json.encodeToString(keySerializer, key).encodeToByteArray()
        return Base64.getUrlEncoder().withoutPadding().encodeToString(encoded)
    }

    override fun fromFileName(name: String): K? = runCatching {
        val decoded = Base64.getUrlDecoder().decode(name)
        json.decodeFromString(keySerializer, decoded.decodeToString())
    }.getOrNull()
}
