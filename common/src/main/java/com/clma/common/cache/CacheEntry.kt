package com.clma.common.cache

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.descriptors.element
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** A cached [value] together with the moment it stops being valid ([expiresAt], epoch millis; null = never). */
@Serializable
data class CacheEntry<V>(
    val value: V,
    val expiresAt: Long? = null,
) {
    fun isExpired(nowMillis: Long): Boolean = expiresAt != null && nowMillis >= expiresAt
}

/**
 * Serializer for [CacheEntry] used by the file-backed stores.
 * On-disk shape: {"value": <V>} when there is no expiry, otherwise {"value": <V>, "expiresAt": <Long>}.
 * Unknown fields are skipped; a missing "value" is an error.
 */
@OptIn(ExperimentalSerializationApi::class)
internal fun <V> cacheEntrySerializer(valueSerializer: KSerializer<V>): KSerializer<CacheEntry<V>> =
    CacheEntrySerializer(valueSerializer)

@OptIn(ExperimentalSerializationApi::class)
private class CacheEntrySerializer<V>(
    private val values: KSerializer<V>,
) : KSerializer<CacheEntry<V>> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("CacheEntry") {
        element("value", values.descriptor)
        element("expiresAt", Long.serializer().nullable.descriptor, isOptional = true)
    }

    override fun serialize(encoder: Encoder, value: CacheEntry<V>) {
        val out = encoder.beginStructure(descriptor)
        out.encodeSerializableElement(descriptor, VALUE, values, value.value)
        value.expiresAt?.let { out.encodeNullableSerializableElement(descriptor, EXPIRY, Long.serializer(), it) }
        out.endStructure(descriptor)
    }

    override fun deserialize(decoder: Decoder): CacheEntry<V> {
        val input = decoder.beginStructure(descriptor)
        var stored: Any? = MISSING
        var expires: Long? = null
        while (true) {
            when (input.decodeElementIndex(descriptor)) {
                CompositeDecoder.DECODE_DONE -> break
                VALUE -> stored = input.decodeSerializableElement(descriptor, VALUE, values)
                EXPIRY -> expires = input.decodeNullableSerializableElement(descriptor, EXPIRY, Long.serializer())
                else -> Unit
            }
        }
        input.endStructure(descriptor)
        if (stored === MISSING) throw IllegalStateException("CacheEntry.value is missing")
        @Suppress("UNCHECKED_CAST")
        return CacheEntry(stored as V, expires)
    }

    private companion object {
        const val VALUE = 0
        const val EXPIRY = 1
        val MISSING = Any()
    }
}
