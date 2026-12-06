package com.clma.app.data.ai.document

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.clma.common.cache.CacheFileEncoding
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class OcrCacheEncoding(
    private val key: (create: Boolean) -> SecretKey,
) : CacheFileEncoding {
    override fun encode(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(true))
        check(cipher.iv.size == NONCE_BYTES)
        cipher.updateAAD(HEADER)
        return HEADER + cipher.iv + cipher.doFinal(plaintext)
    }

    override fun decode(stored: ByteArray): ByteArray {
        require(stored.startsWithHeader()) { "Invalid OCR cache format" }
        require(stored.size >= HEADER.size + NONCE_BYTES + TAG_BYTES) { "Truncated OCR cache" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            key(false),
            GCMParameterSpec(TAG_BYTES * 8, stored, HEADER.size, NONCE_BYTES),
        )
        cipher.updateAAD(HEADER)
        val offset = HEADER.size + NONCE_BYTES
        return cipher.doFinal(stored, offset, stored.size - offset)
    }

    private fun ByteArray.startsWithHeader() =
        size >= HEADER.size && HEADER.indices.all { this[it] == HEADER[it] }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val NONCE_BYTES = 12
        private const val TAG_BYTES = 16
        private const val KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "clma_ocr_cache_v1"
        private val HEADER = "CLMA-OCR-1\u0000".encodeToByteArray()
        private val keyLock = Any()

        fun androidKeyStore() = OcrCacheEncoding { create ->
            synchronized(keyLock) {
                val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
                (store.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
                    check(create) { "OCR cache key is unavailable" }
                    KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
                        init(
                            KeyGenParameterSpec.Builder(
                                KEY_ALIAS,
                                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                            )
                                .setKeySize(256)
                                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                                .build(),
                        )
                    }.generateKey()
                }
            }
        }
    }
}
