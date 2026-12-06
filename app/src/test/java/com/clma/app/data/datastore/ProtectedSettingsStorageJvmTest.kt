package com.clma.app.data.datastore

import androidx.datastore.preferences.core.PreferencesFileSerializer
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import javax.crypto.spec.SecretKeySpec

class ProtectedSettingsStorageJvmTest {
    @get:Rule val temporary = TemporaryFolder()

    private val key = stringPreferencesKey("unknown_future_setting")
    private val good = ProtectedSettingsSerializer { SecretKeySpec(ByteArray(32), "AES") }
    private val unavailable = ProtectedSettingsSerializer { error("unavailable in test") }

    @Test fun rejectsFailedEncryptionThenImportsExactBytesOnRetry() = runBlocking {
        val original = File(temporary.root, "legacy")
        val protected = File(temporary.root, "secured")
        val contents = "synthetic provider key\r\n秘密😀"
        original.outputStream().use { PreferencesFileSerializer.writeTo(preferencesOf(key to contents), it) }
        val before = original.readBytes()
        var scope = newScope()
        try {
            assertTrue(
                runCatching {
                    protectedSettingsDataStore(protected, original, serializer = unavailable, scope = scope).data.first()
                }.exceptionOrNull() is IOException,
            )
            assertFalse(protected.exists())
            assertArrayEquals(before, original.readBytes())
            scope.coroutineContext[Job]!!.cancelAndJoin()
            scope = newScope()
            val migrated = protectedSettingsDataStore(protected, original, serializer = good, scope = scope).data.first()
            assertEquals(contents, migrated[key])
            assertFalse(original.exists())
            assertFalse(protected.readBytes().decodeToString().contains(contents))
        } finally {
            scope.coroutineContext[Job]!!.cancelAndJoin()
        }
    }

    @Test fun tamperedEncryptedFileNeverFallsBackToLegacyCopy() = runBlocking {
        val original = File(temporary.root, "legacy")
        val protected = File(temporary.root, "secured")
        original.outputStream().use { PreferencesFileSerializer.writeTo(preferencesOf(key to "legacy"), it) }
        val originalBytes = original.readBytes()
        var scope = newScope()
        try {
            protectedSettingsDataStore(protected, original, serializer = good, scope = scope).data.first()
            scope.coroutineContext[Job]!!.cancelAndJoin()
            scope = newScope()
            original.writeBytes(originalBytes)
            val ciphertext = protected.readBytes().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
            protected.writeBytes(ciphertext)
            assertTrue(
                runCatching {
                    protectedSettingsDataStore(protected, original, serializer = good, scope = scope).data.first()
                }.exceptionOrNull() is IOException,
            )
            assertArrayEquals(ciphertext, protected.readBytes())
            assertArrayEquals(originalBytes, original.readBytes())
        } finally {
            scope.coroutineContext[Job]!!.cancelAndJoin()
        }
    }

    private fun newScope() = CoroutineScope(Dispatchers.IO + SupervisorJob())
}
