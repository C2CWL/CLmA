package com.clma.app.data.sync

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class PendingRestoreTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun restore() = PendingRestore(
        File(temporary.root, "restore"), database(), File(temporary.root, "files")
    )

    private fun database() = File(temporary.root, "databases/rikka_hub")

    private fun write(file: File, contents: String): File {
        file.parentFile!!.mkdirs()
        file.writeText(contents)
        return file
    }

    private fun stage(restore: PendingRestore): File = restore.createStagingDirectory().also {
        write(File(it, "payload/database/rikka_hub"), "new database")
        write(File(it, "payload/files/upload/photo"), "new photo")
        write(File(it, "settings.json"), "new settings")
        restore.publish(it)
    }

    @Test fun publishingDoesNotTouchLiveFiles() {
        write(database(), "old database")
        write(File(database().path + "-wal"), "old wal")
        stage(restore())
        assertEquals("old database", database().readText())
        assertEquals("old wal", File(database().path + "-wal").readText())
        assertFalse(File(temporary.root, "files/upload/photo").exists())
    }

    @Test fun installsStandaloneDatabaseAndDoesNotReplayOnLaterLaunches() = runBlocking {
        write(database(), "old database")
        listOf("-wal", "-shm", "-journal").forEach { write(File(database().path + it), "old") }
        stage(restore())
        val restored = restore().installRestore(restoreSettings = {
            assertEquals("new settings", it)
            assertEquals("new database", database().readText())
            assertEquals("new photo", File(temporary.root, "files/upload/photo").readText())
            listOf("-wal", "-shm", "-journal").forEach { suffix ->
                assertFalse(File(database().path + suffix).exists())
            }
        })
        assertTrue(restored)
        database().writeText("subsequent user changes")
        assertFalse(restore().installRestore(restoreSettings = { error("Settings must not be applied again") }))
        assertEquals("subsequent user changes", database().readText())
    }

    @Test fun failedSettingsWriteRestoresOriginalDatabaseAndSidecarsAndCanRetry() = runBlocking {
        write(database(), "old database")
        write(File(database().path + "-wal"), "old wal")
        write(File(temporary.root, "files/upload/photo"), "old photo")
        stage(restore())
        try {
            restore().installRestore(restoreSettings = { throw IOException("Disk full") })
            error("Expected failure")
        } catch (_: RestoreFailedException) {
            assertEquals("old database", database().readText())
            assertEquals("old wal", File(database().path + "-wal").readText())
            assertEquals("old photo", File(temporary.root, "files/upload/photo").readText())
        }
        stage(restore())
        restore().installRestore(restoreSettings = { })
        assertEquals("new database", database().readText())
        assertFalse(File(database().path + "-wal").exists())
    }

    @Test fun failedInitialJournalWriteKeepsOriginalDataAndDoesNotBlockLaterLaunches() = runBlocking {
        write(database(), "old database")
        write(File(database().path + "-wal"), "old wal")
        write(File(temporary.root, "files/upload/photo"), "old photo")
        stage(restore())
        // Force a real I/O failure without relying on disk capacity or filesystem permissions.
        assertTrue(File(temporary.root, "restore/pending/journal.json.tmp").mkdir())

        try {
            restore().installRestore(restoreSettings = { error("Settings must not be applied without a journal") })
            error("Expected failure")
        } catch (e: RestoreFailedException) {
            assertTrue(e.cause is IOException)
        }

        assertEquals("old database", database().readText())
        assertEquals("old wal", File(database().path + "-wal").readText())
        assertEquals("old photo", File(temporary.root, "files/upload/photo").readText())
        assertFalse(File(temporary.root, "restore/pending").exists())
        val failed = File(temporary.root, "restore").listFiles()!!.single { it.name.startsWith("failed-") }
        assertEquals("new database", File(failed, "payload/database/rikka_hub").readText())
        assertFalse(restore().installRestore(restoreSettings = { error("Failed restore must not be replayed") }))

        stage(restore())
        assertTrue(restore().installRestore(restoreSettings = { }))
        assertEquals("new database", database().readText())
    }

    @Test fun invalidJournalAfterInterruptionKeepsOriginalsForRecovery() = runBlocking {
        write(database(), "old database")
        stage(restore())
        try {
            restore().installRestore(restoreSettings = { throw SimulatedProcessDeath() })
        } catch (_: SimulatedProcessDeath) {
            // The live database has been replaced, but the original is still needed for recovery.
        }
        val pending = File(temporary.root, "restore/pending")
        File(pending, "journal.json").writeText("invalid journal")

        try {
            restore().installRestore(restoreSettings = { error("Settings must not be applied with an invalid journal") })
            error("Expected failure")
        } catch (_: SerializationException) {
            // Startup must stop because the live files may already have been replaced.
        }

        assertTrue(pending.isDirectory)
        assertEquals("old database", File(pending, "originals/database/rikka_hub").readText())
        assertEquals("new database", database().readText())
    }

    @Test fun restartResumesInstallationInterruptedBeforeCommit() = runBlocking {
        write(database(), "old database")
        write(File(database().path + "-wal"), "old wal")
        stage(restore())
        try {
            // Error bypasses ordinary exception rollback, simulating process loss after file moves.
            restore().installRestore(restoreSettings = { throw SimulatedProcessDeath() })
        } catch (_: SimulatedProcessDeath) {
            assertTrue(File(temporary.root, "restore/pending").exists())
        }
        restore().installRestore(restoreSettings = { assertEquals("new settings", it) })
        assertEquals("new database", database().readText())
        assertFalse(File(database().path + "-wal").exists())
        assertFalse(File(temporary.root, "restore/pending").exists())
    }

    @Test fun installsUsageLedgerBesideChatDatabaseAndRemovesItsOldSidecars() = runBlocking {
        write(database(), "old database")
        val usage = File(database().parentFile, "usage_ledger.db")
        write(usage, "old usage")
        write(File(usage.path + "-wal"), "old usage wal")
        val restore = PendingRestore(
            File(temporary.root, "restore"), database(), File(temporary.root, "files"),
            extraDatabaseFiles = listOf(usage),
        )
        val staging = restore.createStagingDirectory()
        write(File(staging, "payload/database/rikka_hub"), "new database")
        write(File(staging, "payload/database/usage_ledger.db"), "new usage")
        restore.publish(staging)

        assertTrue(restore.installRestore(restoreSettings = {}))
        assertEquals("new database", database().readText())
        assertEquals("new usage", usage.readText())
        assertFalse(File(usage.path + "-wal").exists())
    }

    @Test fun legacyChatBackupKeepsExistingUsageLedgerAndItsSidecars() = runBlocking {
        write(database(), "current chat")
        val usage = File(database().parentFile, "usage_ledger.db")
        write(usage, "current usage")
        val wal = write(File(usage.path + "-wal"), "current usage wal")
        val restore = PendingRestore(
            File(temporary.root, "restore"), database(), File(temporary.root, "files"),
            extraDatabaseFiles = listOf(usage),
        )
        stage(restore)

        assertTrue(restore.installRestore(restoreSettings = {}))
        assertEquals("new database", database().readText())
        assertEquals("current usage", usage.readText())
        assertEquals("current usage wal", wal.readText())
    }

    @Test fun filesOnlyRestoreLeavesDatabaseAndWalUntouched() = runBlocking {
        write(database(), "old database")
        write(File(database().path + "-wal"), "old wal")
        val restore = restore()
        val staging = restore.createStagingDirectory()
        write(File(staging, "payload/files/fonts/custom.ttf"), "font")
        restore.publish(staging)
        restore.installRestore(restoreSettings = { error("No settings in backup") })
        assertEquals("old database", database().readText())
        assertEquals("old wal", File(database().path + "-wal").readText())
        assertEquals("font", File(temporary.root, "files/fonts/custom.ttf").readText())
    }

    @Test fun restoresAssistantMemoryAndPreferencesToTheirRealLocations() = runBlocking {
        val restore = restore()
        val staging = restore.createStagingDirectory()
        write(File(staging, "payload/files/assistant_memory/id/memory/INDEX.md"), "index")
        write(File(staging, "payload/files/shared_prefs/chat_drafts.xml"), "drafts")
        restore.publish(staging)
        assertTrue(restore.installRestore(restoreSettings = {}))
        assertEquals("index", File(temporary.root, "files/assistant_memory/id/memory/INDEX.md").readText())
        assertEquals("drafts", File(temporary.root, "shared_prefs/chat_drafts.xml").readText())
        assertFalse(File(temporary.root, "files/shared_prefs/chat_drafts.xml").exists())
    }

    @Test fun preferenceRestoreRollsBackOnSettingsFailure() = runBlocking {
        write(File(temporary.root, "shared_prefs/chat_drafts.xml"), "old drafts")
        val restore = restore()
        val staging = restore.createStagingDirectory()
        write(File(staging, "payload/files/shared_prefs/chat_drafts.xml"), "new drafts")
        write(File(staging, "settings.json"), "settings")
        restore.publish(staging)
        try {
            restore.installRestore(restoreSettings = { error("settings failure") })
            throw AssertionError("Expected restore failure")
        } catch (_: RestoreFailedException) { }
        assertEquals("old drafts", File(temporary.root, "shared_prefs/chat_drafts.xml").readText())
    }

    @Test fun cannotReplaceAlreadyPendingRestore() {
        stage(restore())
        assertThrows(IllegalStateException::class.java) { restore().createStagingDirectory() }
    }

    @Test fun rejectsArchiveTraversalPaths() {
        for (path in listOf("../database", "/absolute", "skills/../../database", "skills/..\\database")) {
            assertThrows(IllegalArgumentException::class.java) {
                PendingRestore.resolveInside(temporary.root, path)
            }
        }
    }

    private class SimulatedProcessDeath : Error()

    private fun protectedRestore() = PendingRestore(
        File(temporary.root, "restore"),
        database(),
        File(temporary.root, "files"),
        metadataCodec = RestoreMetadataCipher { javax.crypto.spec.SecretKeySpec(ByteArray(32), "AES") },
    )

    @Test fun protectedSettingsAndSecretsAreReadableAfterReopen() = runBlocking {
        val restore = protectedRestore()
        val staging = restore.createStagingDirectory()
        restore.stageProtectedMetadata(staging, "settings.json", "saved credential setting")
        restore.stageProtectedMetadata(staging, "staged_secrets.json", "saved secret")
        assertFalse(File(staging, "settings.json").exists())
        assertFalse(File(staging, "staged_secrets.json").exists())
        assertFalse(File(staging, "settings.json.enc").readBytes().decodeToString().contains("saved credential"))
        restore.publish(staging)
        val seen = mutableListOf<String>()
        assertTrue(protectedRestore().installRestore({ seen.add(it) }, { seen.add(it) }))
        assertEquals(listOf("saved credential setting", "saved secret"), seen)
    }

    @Test fun tamperedProtectedSecretsDoNotApplySettingsOrFallbackToPlaintext() = runBlocking {
        write(database(), "original DB")
        val restore = protectedRestore()
        val staging = restore.createStagingDirectory()
        write(File(staging, "payload/database/rikka_hub"), "restored DB")
        restore.stageProtectedMetadata(staging, "settings.json", "new settings")
        restore.stageProtectedMetadata(staging, "staged_secrets.json", "new secret")
        write(File(staging, "staged_secrets.json"), "legacy fallback")
        val sealedSecrets = File(staging, "staged_secrets.json.enc")
        val bytes = sealedSecrets.readBytes()
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        sealedSecrets.writeBytes(bytes)
        restore.publish(staging)
        assertThrows(RestoreFailedException::class.java) {
            runBlocking {
                protectedRestore().installRestore({ error("should not apply settings") },
                    { error("should not apply secrets") })
            }
        }
        assertEquals("original DB", database().readText())
    }

    @Test fun appliesStagedSecretsWhenPresent() = runBlocking {
        val restore = restore()
        val staging = restore.createStagingDirectory()
        write(File(staging, "staged_secrets.json"), "secret payload")
        restore.publish(staging)

        var invokedSecrets: String? = null
        val restored = restore.installRestore(
            restoreSettings = { },
            restoreSecrets = { secrets -> invokedSecrets = secrets }
        )

        assertTrue(restored)
        assertEquals("secret payload", invokedSecrets)
    }
}
