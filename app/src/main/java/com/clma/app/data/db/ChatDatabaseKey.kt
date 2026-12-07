package com.clma.app.data.db

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.RandomAccessFile
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The database passphrase can be recovered only with this installation's wrapping key. */
internal object ChatDatabaseKey {
    private const val STORE = "AndroidKeyStore"
    private const val ALIAS = "clma-chat-database-envelope-v1"
    private const val KEY_BYTES = 32
    private const val IV_BYTES = 12
    private const val TAG_BYTES = 16
    private const val HEADER = 0x434C4B31 // CLK1
    private val aad = "com.clma.app:chat-db:key-envelope:v1".encodeToByteArray()
    private val hex = "0123456789abcdef".encodeToByteArray()

    @Synchronized
    fun load(context: Context, allowCreate: Boolean): ByteArray {
        val directory = context.noBackupFilesDir
        val persisted = AtomicFile(File(directory, "clma-chat-db-key.v1"))
        return RandomAccessFile(File(directory, "clma-chat-db-key.lock"), "rw").use { lockFile ->
            lockFile.channel.lock().use {
                val store = KeyStore.getInstance(STORE).apply { load(null) }
                val existing = try {
                    persisted.openRead().use { readBounded(it, 4 + IV_BYTES + KEY_BYTES + TAG_BYTES + 1) }
                } catch (e: FileNotFoundException) {
                    check(!persisted.baseFile.exists()) { "Could not read the chat database key" }
                    check(allowCreate) { "Encrypted chats have no device key; restore from a backup" }
                    null
                }
                val rawKey = if (existing != null) {
                    val wrappingKey = store.getKey(ALIAS, null) as? SecretKey
                        ?: error("Could not access the chat database wrapping key")
                    decrypt(existing, wrappingKey)
                } else {
                    val wrappingKey = (store.getKey(ALIAS, null) as? SecretKey) ?: generate()
                    ByteArray(KEY_BYTES).also { key ->
                        SecureRandom().nextBytes(key)
                        try {
                            persist(persisted, wrappingKey, key)
                        } catch (failure: Throwable) {
                            key.fill(0)
                            throw failure
                        }
                    }
                }
                try {
                    // Bind ASCII bytes/string rather than interpolating a key into SQL.
                    ByteArray(KEY_BYTES * 2) { index ->
                        val value = rawKey[index / 2].toInt() and 0xff
                        hex[if (index % 2 == 0) value ushr 4 else value and 15]
                    }
                } finally {
                    rawKey.fill(0)
                }
            }
        }
    }

    private fun readBounded(input: java.io.InputStream, limit: Int): ByteArray {
        val buffer = ByteArray(limit)
        var size = 0
        while (size < limit) {
            val count = input.read(buffer, size, limit - size)
            if (count < 0) break
            size += count
        }
        return buffer.copyOf(size)
    }

    private fun generate() =
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).run {
            init(KeyGenParameterSpec.Builder(
                ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setKeySize(256)
                .build())
            generateKey()
        }

    private fun decrypt(envelope: ByteArray, wrappingKey: SecretKey): ByteArray {
        require(envelope.size == 4 + IV_BYTES + KEY_BYTES + TAG_BYTES) { "Invalid chat key envelope" }
        val bytes = java.nio.ByteBuffer.wrap(envelope)
        require(bytes.int == HEADER) { "Unknown chat key envelope version" }
        val iv = ByteArray(IV_BYTES).also { bytes.get(it) }
        return Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, wrappingKey, GCMParameterSpec(TAG_BYTES * 8, iv))
            updateAAD(aad)
            doFinal(envelope, 4 + IV_BYTES, KEY_BYTES + TAG_BYTES)
        }
    }

    private fun persist(file: AtomicFile, wrappingKey: SecretKey, raw: ByteArray) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, wrappingKey)
            updateAAD(aad)
        }
        require(cipher.iv.size == IV_BYTES) { "Unexpected chat encryption nonce format" }
        val sealed = cipher.doFinal(raw)
        val encoded = java.nio.ByteBuffer.allocate(4 + IV_BYTES + sealed.size)
            .putInt(HEADER).put(cipher.iv).put(sealed).array()
        val output = file.startWrite()
        try {
            output.write(encoded)
            output.fd.sync()
            file.finishWrite(output)
        } catch (failure: Throwable) {
            file.failWrite(output)
            throw failure
        }
        // AtomicFile.finishWrite can log, rather than throw, a failed rename on Android.
        check(file.openRead().use { readBounded(it, encoded.size + 1) }.contentEquals(encoded)) {
            "Could not verify the stored chat database key"
        }
    }
}
