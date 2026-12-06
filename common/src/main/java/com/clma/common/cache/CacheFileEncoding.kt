package com.clma.common.cache

/** An optional at-rest encoding for a cache file. It does not change cache keys or values. */
interface CacheFileEncoding {
    fun encode(plaintext: ByteArray): ByteArray
    fun decode(stored: ByteArray): ByteArray
}
