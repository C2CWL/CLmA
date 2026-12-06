package com.clma.app.data.sync

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * CLMABAK v1: magic/version, 16-byte salt, 8-byte nonce prefix, then records.
 * Each record has a big-endian length and AES-256-GCM ciphertext/tag. Header, sequence and
 * length are AAD; nonce is prefix || sequence. An authenticated empty record ends the stream.
 */
internal object WholeBackupEncryption {
    private val magic = "CLMABAK!".encodeToByteArray()
    private const val version = 1
    private const val headerSize = 33
    private const val iterations = 600_000
    private const val chunk = 256 * 1024
    private const val tag = 16
    const val maxIncomingBackupBytes = 9L * 1024 * 1024 * 1024
    const val maxZipBytes = 8L * 1024 * 1024 * 1024
    const val maxArchiveBytes = maxZipBytes + (maxZipBytes / chunk + 1) * (4 + tag) + headerSize
    private val random = SecureRandom()

    internal class InvalidArchive(cause: Throwable? = null) :
        IOException("Incorrect backup password or damaged encrypted backup", cause)

    fun acceptsPassword(password: String) = password.length in 12..256 && password.isNotBlank()

    fun isEncrypted(file: File): Boolean = DataInputStream(file.inputStream()).use { input ->
        try {
            ByteArray(magic.size).also(input::readFully).contentEquals(magic)
        } catch (_: EOFException) { false }
    }

    suspend fun write(destination: OutputStream, password: CharArray, checkActive: () -> Unit,
        zip: suspend (OutputStream) -> Unit,
    ) {
        require(password.size in 12..256 && password.any { !it.isWhitespace() })
        val header = ByteArray(headerSize).also(random::nextBytes)
        magic.copyInto(header)
        header[magic.size] = version.toByte()
        val key = key(password, header)
        val out = DataOutputStream(destination)
        val buffer = ByteArray(chunk)
        var count = 0
        var index = 0
        var size = 0L
        fun record(length: Int) {
            checkActive()
            val cipher = cipher(Cipher.ENCRYPT_MODE, key, header, index++, length)
            out.writeInt(length)
            out.write(cipher.doFinal(buffer, 0, length))
            count = 0
        }
        val plaintext = object : OutputStream() {
            override fun write(value: Int) = write(byteArrayOf(value.toByte()), 0, 1)
            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                require(length >= 0 && offset >= 0 && offset <= bytes.size - length)
                require(size + length <= maxZipBytes) { "Backup exceeds size limit" }
                size += length
                var remaining = length
                var start = offset
                while (remaining > 0) {
                    val copy = minOf(remaining, buffer.size - count)
                    bytes.copyInto(buffer, count, start, start + copy)
                    start += copy
                    count += copy
                    remaining -= copy
                    if (count == buffer.size) record(count)
                }
            }
        }
        try {
            out.write(header)
            zip(plaintext)
            if (count > 0) record(count)
            record(0)
            out.flush()
        } finally {
            buffer.fill(0)
        }
    }

    /** Writes only to an unpublished private temporary file until authentication fully succeeds. */
    fun read(source: InputStream, destination: OutputStream, password: CharArray, checkActive: () -> Unit,
        availableBytes: () -> Long,
    ) {
        require(password.size in 1..256 && password.any { !it.isWhitespace() })
        val input = DataInputStream(source)
        try {
            val header = ByteArray(headerSize).also(input::readFully)
            if (!header.copyOf(magic.size).contentEquals(magic) || header[magic.size] != version.toByte()) {
                throw InvalidArchive()
            }
            val key = key(password, header)
            var index = 0
            var size = 0L
            var lastWasPartial = false
            while (true) {
                checkActive()
                val length = input.readInt()
                if (length !in 0..chunk || (length != 0 && lastWasPartial) || length.toLong() > maxZipBytes - size) {
                    throw InvalidArchive()
                }
                val stored = ByteArray(length + tag).also(input::readFully)
                val bytes = cipher(Cipher.DECRYPT_MODE, key, header, index++, length).doFinal(stored)
                try {
                    if (length == 0) {
                        if (input.read() != -1) throw InvalidArchive()
                        return
                    }
                    require(length.toLong() <= availableBytes()) { "Not enough space to unlock backup" }
                    destination.write(bytes)
                } finally {
                    bytes.fill(0)
                }
                size += length
                lastWasPartial = length < chunk
            }
        } catch (e: AEADBadTagException) {
            throw InvalidArchive(e)
        } catch (e: EOFException) {
            throw InvalidArchive(e)
        }
    }

    /** Authenticate every record without an intermediate plaintext file. */
    fun verify(file: File, password: CharArray, checkActive: () -> Unit) {
        val sink = object : OutputStream() {
            override fun write(b: Int) = Unit
            override fun write(b: ByteArray, off: Int, len: Int) = Unit
        }
        file.inputStream().buffered().use { read(it, sink, password, checkActive) { Long.MAX_VALUE } }
    }

    private fun key(password: CharArray, header: ByteArray): SecretKey {
        val spec = PBEKeySpec(password, header.copyOfRange(9, 25), iterations, 256)
        return try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            try { SecretKeySpec(bytes, "AES") } finally { bytes.fill(0) }
        } finally {
            spec.clearPassword()
        }
    }

    private fun cipher(mode: Int, key: SecretKey, header: ByteArray, index: Int, size: Int): Cipher {
        val nonce = ByteBuffer.allocate(12).put(header, 25, 8).putInt(index).array()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(tag * 8, nonce))
            updateAAD(header)
            updateAAD(ByteBuffer.allocate(8).putInt(index).putInt(size).array())
        }
    }
}
