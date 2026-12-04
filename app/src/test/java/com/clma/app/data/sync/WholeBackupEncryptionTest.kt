package com.clma.app.data.sync

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WholeBackupEncryptionTest {
    private val password = "strong-passphrase for tests"

    private fun encrypt(payload: ByteArray): ByteArray = runBlocking {
        val bytes = ByteArrayOutputStream()
        WholeBackupEncryption.write(bytes, password.toCharArray(), {}) { it.write(payload) }
        bytes.toByteArray()
    }

    private fun decode(encoded: ByteArray, pass: String = password): ByteArray =
        ByteArrayOutputStream().also {
            WholeBackupEncryption.read(ByteArrayInputStream(encoded), it, pass.toCharArray(), {}, { Long.MAX_VALUE })
        }.toByteArray()

    @Test fun zipRoundTripsOverManyChunks() {
        val payload = ByteArray(800_000).also { java.util.Random(5).nextBytes(it) }
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use {
                it.putNextEntry(ZipEntry("settings.json"))
                it.write(payload)
                it.closeEntry()
            }
        }.toByteArray()
        val sealed = encrypt(zip)
        assertFalse(zip.contentEquals(sealed))
        assertFalse(sealed.contentEquals(encrypt(zip)))
        ZipInputStream(decode(sealed).inputStream()).use {
            assertEquals("settings.json", it.nextEntry.name)
            assertArrayEquals(payload, it.readBytes())
        }
    }

    @Test fun rejectsWrongPasswordTamperingTruncationAndAppendedData() {
        val sealed = encrypt(ByteArray(700_000) { it.toByte() })
        assertThrows(WholeBackupEncryption.InvalidArchive::class.java) { decode(sealed, "wrong-password") }
        assertThrows(WholeBackupEncryption.InvalidArchive::class.java) {
            decode(sealed.copyOf().also { it[91] = (it[91].toInt() xor 1).toByte() })
        }
        assertThrows(WholeBackupEncryption.InvalidArchive::class.java) {
            decode(sealed.copyOf().also { it[9] = (it[9].toInt() xor 1).toByte() })
        }
        assertThrows(WholeBackupEncryption.InvalidArchive::class.java) { decode(sealed.copyOf(sealed.size - 20)) }
        assertThrows(WholeBackupEncryption.InvalidArchive::class.java) { decode(sealed + byteArrayOf(1)) }
        assertThrows(WholeBackupEncryption.InvalidArchive::class.java) {
            decode(sealed.copyOf().also { it[8] = 2 })
        }
    }

    @Test fun boundedDiskCancellationAndLegacySniffing() {
        val sealed = encrypt(byteArrayOf(18, 29, 35))
        assertThrows(IllegalArgumentException::class.java) {
            WholeBackupEncryption.read(sealed.inputStream(), ByteArrayOutputStream(), password.toCharArray(), {}, { 2 })
        }
        assertThrows(InterruptedException::class.java) {
            WholeBackupEncryption.read(sealed.inputStream(), ByteArrayOutputStream(), password.toCharArray(),
                { throw InterruptedException() }, { Long.MAX_VALUE })
        }
        val file = kotlin.io.path.createTempFile().toFile()
        try {
            ZipOutputStream(file.outputStream()).use {
                it.putNextEntry(ZipEntry("settings.json"))
                it.write("{}".encodeToByteArray())
                it.closeEntry()
            }
            assertFalse(WholeBackupEncryption.isEncrypted(file))
            file.writeBytes(sealed)
            assertTrue(WholeBackupEncryption.isEncrypted(file))
        } finally { file.delete() }
    }
}
