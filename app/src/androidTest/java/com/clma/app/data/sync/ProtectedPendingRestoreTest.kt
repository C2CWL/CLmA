package com.clma.app.data.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files

@RunWith(AndroidJUnit4::class)
class ProtectedPendingRestoreTest {
    @Test fun keystoreProtectedMetadataCanBeRestoredAfterReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "protected-restore-test").toFile()
        try {
            fun pending() = PendingRestore(
                root = File(directory, "restore"),
                databaseFile = File(directory, "databases/test-db"),
                filesDir = File(directory, "files"),
                metadataCodec = RestoreMetadataCipher.androidKeyStore(),
            )
            val writer = pending()
            val staging = writer.createStagingDirectory()
            writer.stageProtectedMetadata(staging, "settings.json", "test setting")
            writer.stageProtectedMetadata(staging, "staged_secrets.json", "test secret")
            assertFalse(File(staging, "settings.json").exists())
            assertFalse(File(staging, "staged_secrets.json").exists())
            writer.publish(staging)
            val restored = mutableListOf<String>()
            assertTrue(pending().installRestore({ restored += it }, { restored += it }))
            assertEquals(listOf("test setting", "test secret"), restored)
        } finally {
            directory.deleteRecursively()
        }
        Unit
    }
}
