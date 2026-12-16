package com.clma.app.data.sync

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Keeps staged recovery credentials on this device; does not change the portable archive. */
internal interface RestoreMetadataCodec {
    fun seal(name: String, plaintext: ByteArray): ByteArray
    fun open(name: String, ciphertext: ByteArray): ByteArray
}

internal class RestoreMetadataCipher(private val key: (create: Boolean) -> SecretKey) : RestoreMetadataCodec {
    override fun seal(name: String, plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(true))
        check(cipher.iv.size == IV_BYTES)
        cipher.updateAAD(name.encodeToByteArray())
        return byteArrayOf(VERSION) + cipher.iv + cipher.doFinal(plaintext)
    }

    override fun open(name: String, ciphertext: ByteArray): ByteArray {
        require(ciphertext.size >= 1 + IV_BYTES + TAG_BYTES && ciphertext[0] == VERSION) {
            "Invalid protected restore metadata"
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(TAG_BYTES * 8, ciphertext, 1, IV_BYTES))
        cipher.updateAAD(name.encodeToByteArray())
        return cipher.doFinal(ciphertext, 1 + IV_BYTES, ciphertext.size - 1 - IV_BYTES)
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val VERSION: Byte = 1
        private const val IV_BYTES = 12
        private const val TAG_BYTES = 16
        private const val STORE = "AndroidKeyStore"
        private const val ALIAS = "clma_pending_restore_metadata"
        private val keyLock = Any()

        fun androidKeyStore(alias: String = ALIAS) = RestoreMetadataCipher { create ->
            synchronized(keyLock) {
                val store = KeyStore.getInstance(STORE).apply { load(null) }
                (store.getKey(alias, null) as? SecretKey) ?: run {
                    check(create) { "Protected restore key unavailable" }
                    KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply {
                        init(KeyGenParameterSpec.Builder(alias,
                            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                            .setKeySize(256)
                            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                            .build())
                    }.generateKey()
                }
            }
        }
    }
}
