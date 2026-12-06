package com.clma.app.data.datastore

import androidx.datastore.preferences.core.PreferencesFileSerializer
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.nio.file.Files

@RunWith(AndroidJUnit4::class)
class ProtectedSettingsStorageTest {
    private val providers = stringPreferencesKey("providers")
    private val count = intPreferencesKey("opaque_future_counter")

    @Test fun migratesExistingSettingsAndKeepsTheirExactValuesAcrossReopen() = runBlocking {
        val directory = temp()
        val old = File(directory, "settings.preferences_pb")
        val protected = File(directory, "settings.secure.preferences_pb")
        val content = "{\"mock-api-key\":\"秘密 synthetic-fixture\"}\r\n"
        var scope = storeScope()
        try {
            old.outputStream().use { PreferencesFileSerializer.writeTo(preferencesOf(providers to content, count to 29), it) }
            val store = protectedSettingsDataStore(protected, old, scope = scope)
            val afterUpgrade = store.data.first()
            assertArrayEquals(content.encodeToByteArray(), requireNotNull(afterUpgrade[providers]).encodeToByteArray())
            assertEquals(29, afterUpgrade[count])
            assertFalse(old.exists())
            assertTrue(protected.isFile)
            assertFalse(protected.readBytes().decodeToString().contains("synthetic-fixture"))
            store.edit { it[count] = 30 }
            scope.coroutineContext[Job]!!.cancelAndJoin()
            scope = storeScope()
            val restored = protectedSettingsDataStore(protected, old, scope = scope).data.first()
            assertArrayEquals(content.encodeToByteArray(), requireNotNull(restored[providers]).encodeToByteArray())
            assertEquals(30, restored[count])
        } finally {
            scope.coroutineContext[Job]!!.cancelAndJoin()
            directory.deleteRecursively()
        }
        Unit
    }

    @Test fun failedEncryptionKeepsOldBytesAndFailingToUnlockNeverUsesLegacyData() = runBlocking {
        val directory = temp()
        val old = File(directory, "settings.preferences_pb")
        val protected = File(directory, "settings.secure.preferences_pb")
        val unavailable = ProtectedSettingsSerializer { error("simulated missing key") }
        var scope = storeScope()
        try {
            old.outputStream().use {
                PreferencesFileSerializer.writeTo(preferencesOf(providers to "provider bytes"), it)
            }
            val original = old.readBytes()
            val failWrite = protectedSettingsDataStore(protected, old, serializer = unavailable, scope = scope)
            assertTrue(runCatching { failWrite.data.first() }.exceptionOrNull() is IOException)
            assertArrayEquals(original, old.readBytes())
            assertFalse(protected.exists())
            scope.coroutineContext[Job]!!.cancelAndJoin()
            scope = storeScope()
            protectedSettingsDataStore(protected, old, scope = scope).data.first()
            val ciphertext = protected.readBytes()
            scope.coroutineContext[Job]!!.cancelAndJoin()
            scope = storeScope()
            // Simulate a leftover legacy copy after a completed encrypted migration.
            old.writeBytes(original)
            val failRead = protectedSettingsDataStore(protected, old, serializer = unavailable, scope = scope)
            assertTrue(runCatching { failRead.data.first() }.exceptionOrNull() is IOException)
            assertArrayEquals(ciphertext, protected.readBytes())
            assertArrayEquals(original, old.readBytes())
        } finally {
            scope.coroutineContext[Job]!!.cancelAndJoin()
            directory.deleteRecursively()
        }
        Unit
    }

    private fun temp(): File = Files.createTempDirectory(
        InstrumentationRegistry.getInstrumentation().targetContext.cacheDir.toPath(), "settings-privacy-test-",
    ).toFile()

    private fun storeScope() = CoroutineScope(Dispatchers.IO + SupervisorJob())
}
