package com.clma.app.data.sync

import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.datastore.Settings
import com.clma.app.data.db.AppDatabase
import com.clma.app.data.db.AppDatabaseFactory
import com.clma.ai.core.TokenUsage
import com.clma.ai.provider.ProviderSetting
import com.clma.app.data.usage.LifetimeUsage
import com.clma.app.data.usage.UsageLedger
import com.clma.app.data.usage.UsageLedgerDatabase
import com.clma.app.data.usage.UsageLedgerDatabaseFactory
import com.clma.app.data.usage.UsagePurpose
import com.clma.app.utils.JsonInstant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.io.File
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.uuid.Uuid

@RunWith(AndroidJUnit4::class)
class BackupManagerTest {
    private lateinit var directory: File
    private lateinit var context: Context
    private lateinit var liveDatabase: AppDatabase
    private lateinit var manager: BackupManager
    private lateinit var usageDatabase: UsageLedgerDatabase
    private lateinit var ledger: UsageLedger

    @Before fun setUp() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        directory = Files.createTempDirectory(app.cacheDir.toPath(), "backup-manager-test-").toFile()
        context = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir() = File(directory, "files").apply { mkdirs() }
            override fun getCacheDir() = File(directory, "cache").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(directory, "no-backup").apply { mkdirs() }
            override fun getDatabasePath(name: String): File = if (File(name).isAbsolute) File(name)
                else File(directory, "databases/$name").also { it.parentFile!!.mkdirs() }
        }
        liveDatabase = AppDatabaseFactory.createLive(context)
        liveDatabase.openHelper.writableDatabase.execSQL("CREATE TABLE backup_probe (text TEXT)")
        liveDatabase.openHelper.writableDatabase.execSQL("INSERT INTO backup_probe VALUES ('live')")
        usageDatabase = UsageLedgerDatabaseFactory.create(context)
        ledger = UsageLedger(usageDatabase.usageRecordDao())
        manager = BackupManager(
            context, liveDatabase, GlobalContext.get().get<SettingsStore>(), JsonInstant, usageDatabase, ledger,
        )
    }

    @After fun tearDown() {
        liveDatabase.close()
        usageDatabase.close()
        directory.deleteRecursively()
    }

    @Test fun localPlainZipSkipsSecretsAndRestoresWithoutAPassword() = runBlocking {
        val local = manager.localBackups
        val items = listOf(BackupItem.SECRETS)
        assertFalse(local.hasPassword())
        val archive = local.export(items, encryptedTarget = false)
        ZipFile(archive).use { zip ->
            assertTrue(zip.getEntry("settings.json") != null)
            assertNull(zip.getEntry(BackupLayout.SECRETS_FILE))
        }
        assertEquals(LocalRestoreResult.STAGED, local.restore(archive, items))
    }

    @Test fun localPasswordSurvivesReopenAndOlderArchivesAllowManualUnlock() = runBlocking {
        val password = "local-only fixture 456!"
        manager.localBackups.setPassword(password)
        val local = LocalBackups(context, manager)
        assertTrue(local.hasPassword())
        val stored = File(context.noBackupFilesDir, "local-backup-password.enc")
        assertFalse(stored.readBytes().decodeToString().contains(password))
        val items = listOf(BackupItem.CONFIG, BackupItem.SECRETS)
        val archive = local.export(items, encryptedTarget = true)
        assertTrue(WholeBackupEncryption.isEncrypted(archive))
        val decoded = File(directory, "decoded.zip")
        archive.inputStream().use { source ->
            decoded.outputStream().use { out ->
                WholeBackupEncryption.read(source, out, password.toCharArray(), {}, { Long.MAX_VALUE })
            }
        }
        ZipFile(decoded).use { zip ->
            assertTrue(zip.getEntry("settings.json") != null)
            assertTrue(zip.getEntry(BackupLayout.SECRETS_FILE) != null)
            for (entry in zip.entries()) {
                assertFalse(entry.name.contains(stored.name))
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                assertFalse(bytes.decodeToString().contains(password))
                assertFalse(bytes.contentEquals(stored.readBytes()))
            }
        }
        local.setPassword("new fixture password")
        assertEquals(LocalRestoreResult.ASK_ARCHIVE_PASSWORD, local.restore(archive, items))
        assertEquals(LocalRestoreResult.ASK_SECRETS_PASSWORD, local.restore(decoded, items))
        assertFalse(File(context.noBackupFilesDir, "backup-restore/pending").exists())
        local.setPassword(null)
        assertFalse(local.hasPassword())
        assertTrue(runCatching { local.export(items, encryptedTarget = true) }.isFailure)
        assertEquals(LocalRestoreResult.ASK_ARCHIVE_PASSWORD, local.restore(archive, items))
        assertEquals(LocalRestoreResult.STAGED, local.restore(decoded, items, password))
        assertFalse(local.hasPassword())
    }

    @Test fun savedPasswordAutomaticallyOpensLegacySecretsZip() = runBlocking {
        val password = "legacy secrets fixture"
        val items = listOf(BackupItem.SECRETS)
        val archive = manager.createBackup(items, password, encryptEntireArchive = false)
        manager.localBackups.setPassword(password)
        assertEquals(LocalRestoreResult.STAGED, manager.localBackups.restore(archive, items))
    }

    @Test fun localSafetySnapshotIsEncryptedAndRestoresAfterManagerReopen() = runBlocking {
        val settingsStore = GlobalContext.get().get<SettingsStore>()
        val writer = LocalSnapshotManager(context, manager, settingsStore)
        writer.beforeRestore(listOf(BackupItem.DATABASE))
        val snapshot = writer.list().single()
        val archive = LocalSnapshotStore(File(context.noBackupFilesDir, "local-snapshots"))
            .archive(snapshot)
        assertTrue(WholeBackupEncryption.isEncrypted(archive))
        assertFalse(archive.readBytes().toString(Charsets.ISO_8859_1).contains("backup_probe"))
        liveDatabase.openHelper.writableDatabase.execSQL("UPDATE backup_probe SET text = 'changed'")
        val reopened = LocalSnapshotManager(context, manager, settingsStore)
        reopened.restoreDatabase(snapshot)
        assertEquals("changed", probe(liveDatabase))
        liveDatabase.close()
        usageDatabase.close()
        assertTrue(BackupManager.applyPendingRestore(context, JsonInstant))
        liveDatabase = AppDatabaseFactory.createLive(context)
        usageDatabase = UsageLedgerDatabaseFactory.create(context)
        assertEquals("live", probe(liveDatabase))
    }

    @Test fun oldArchiveIgnoresShmAndLeavesLiveDatabaseUntouchedUntilStartup() = runBlocking {
        val source = File(directory, "source")
        val archive = File(directory, "legacy.zip")
        withRoom(source) { room ->
            val db = room.openHelper.writableDatabase
            db.execSQL("CREATE TABLE backup_probe (text TEXT)")
            DatabaseBackup.checkpoint(db)
            db.query("PRAGMA wal_autocheckpoint=0").use { assertTrue(it.moveToFirst()) }
            db.execSQL("INSERT INTO backup_probe VALUES ('archived')")
            ZipOutputStream(archive.outputStream()).use { zip ->
                addFile(zip, DatabaseBackup.ARCHIVE_DATABASE, source)
                addFile(zip, DatabaseBackup.WAL, File(source.path + "-wal"))
                zip.putNextEntry(ZipEntry(DatabaseBackup.SHM))
                zip.write("deliberately invalid SHM".toByteArray())
                zip.closeEntry()
            }
        }
        manager.stageRestore(archive, listOf(BackupItem.DATABASE))
        assertEquals("live", probe(liveDatabase))
        val staged = File(context.noBackupFilesDir, "backup-restore/pending/payload/database/rikka_hub")
        assertTrue(staged.isFile)
        assertFalse(com.clma.app.data.db.ChatCipherDatabase.legacyPlaintext(staged))
        assertFalse(File(staged.path + "-wal").exists())
        assertFalse(File(staged.path + "-shm").exists())
        liveDatabase.close()
        BackupManager.applyPendingRestore(context, JsonInstant)
        liveDatabase = AppDatabaseFactory.createLive(context)
        assertEquals("archived", probe(liveDatabase))
        ZipFile(archive).use { assertTrue(it.getEntry(DatabaseBackup.SHM) != null) }
    }

    @Test fun newArchiveContainsStandaloneDatabaseAndNoWalOrShm() = runBlocking {
        val archive = manager.createBackup(listOf(BackupItem.DATABASE))
        ZipFile(archive).use { zip ->
            assertTrue(zip.getEntry("settings.json") != null)
            assertTrue(zip.getEntry(DatabaseBackup.ARCHIVE_DATABASE) != null)
            assertEquals(null, zip.getEntry(DatabaseBackup.WAL))
            assertEquals(null, zip.getEntry(DatabaseBackup.SHM))
            assertTrue(zip.getEntry(DatabaseBackup.ARCHIVE_USAGE_LEDGER) != null)
            assertEquals(null, zip.getEntry(DatabaseBackup.USAGE_WAL))
            assertEquals(null, zip.getEntry(DatabaseBackup.USAGE_SHM))
        }
        manager.stageRestore(archive, listOf(BackupItem.DATABASE))
        assertEquals("live", probe(liveDatabase))
    }

    @Test fun portableBackupReadsProtectedSettingsWithoutCopyingTheirStorageFile() = runBlocking {
        // This test deliberately writes the primary settings through the app singleton.
        // The branch CI uses a fresh offline guest; don't do this on someone's debug install.
        assumeTrue(InstrumentationRegistry.getArguments().getString("clmaDisposableSettingsFixture") == "true")
        val password = "Only-a-fixture settings backup 891!"
        val providerKey = "mock-provider-credential-settings-fixture"
        val provider = ProviderSetting.OpenAI(
            id = Uuid.parse("54f1037a-73a9-4411-b661-d0134c8cecf0"),
            name = "Synthetic settings backup provider",
            apiKey = providerKey,
            baseUrl = "https://never-requested.invalid/v1",
        )
        val settingsStore = GlobalContext.get().get<SettingsStore>()
        val original = settingsStore.settingsFlowRaw.first()
        try {
            // Empty preferences compute new media/OCR IDs on every collection. Use a real
            // committed settings snapshot rather than comparing two transient default reads.
            settingsStore.update { current ->
                current.copy(
                    providers = current.providers + provider,
                    imageGenerationModelId = Uuid.parse("0fc759c7-ff98-4728-8477-1284547b5a60"),
                    videoGenerationModelId = Uuid.parse("3c787d4c-83fc-4bb1-aeef-8e4b1071fcd8"),
                    ocrModelId = Uuid.parse("24f76910-858d-42f3-84e0-e9190eb1696d"),
                    webDavConfig = current.webDavConfig.copy(encryptionPassword = "fixture-webdav-secret"),
                    s3Config = current.s3Config.copy(encryptionPassword = "fixture-s3-secret"),
                )
            }
            val settings = settingsStore.settingsFlowRaw.first()
            assertFixtureProvider(settings, provider.id, providerKey)
            assertEquals("fixture-webdav-secret", settings.webDavConfig.encryptionPassword)
            assertEquals("fixture-s3-secret", settings.s3Config.encryptionPassword)
            val protected = InstrumentationRegistry.getInstrumentation().targetContext
                .preferencesDataStoreFile("settings.secure")
            assertTrue(protected.isFile)
            assertFalse(protected.readBytes().decodeToString().contains(providerKey))

            manager.localBackups.setPassword(password)
            val archive = manager.localBackups.export(emptyList(), encryptedTarget = true)
            assertTrue(WholeBackupEncryption.isEncrypted(archive))
            val decodedZip = ByteArrayOutputStream()
            archive.inputStream().use {
                WholeBackupEncryption.read(it, decodedZip, password.toCharArray(), {}, { Long.MAX_VALUE })
            }
            ZipInputStream(decodedZip.toByteArray().inputStream()).use { zip ->
                assertEquals("settings.json", zip.nextEntry?.name)
                val exported = zip.readBytes().decodeToString()
                val expected = JsonInstant.encodeToString(settings.copy(
                    webDavConfig = settings.webDavConfig.copy(encryptionPassword = ""),
                    s3Config = settings.s3Config.copy(encryptionPassword = ""),
                ))
                assertEquals(JsonInstant.parseToJsonElement(expected), JsonInstant.parseToJsonElement(exported))
                assertEquals(null, zip.nextEntry)
            }

            assertEquals(LocalRestoreResult.STAGED, manager.localBackups.restore(archive, emptyList()))
            val root = File(context.noBackupFilesDir, "backup-restore")
            val staged = File(root, "pending/settings.json")
            val protectedStage = File(root, "pending/settings.json.enc")
            assertFalse(staged.exists())
            assertTrue(protectedStage.isFile)
            assertFalse(protectedStage.readBytes().decodeToString().contains(providerKey))
            val pending = PendingRestore(
                root = root,
                databaseFile = context.getDatabasePath("test-settings-only.db"),
                filesDir = context.filesDir,
                metadataCodec = RestoreMetadataCipher.androidKeyStore(),
            )
            var restoredJson: String? = null
            assertTrue(pending.installRestore(restoreSettings = { restoredJson = it }))
            val restorable = JsonInstant.decodeFromString<Settings>(checkNotNull(restoredJson))
            assertFixtureProvider(restorable, provider.id, providerKey)
            assertEquals(settings.imageGenerationModelId, restorable.imageGenerationModelId)
            assertEquals(settings.videoGenerationModelId, restorable.videoGenerationModelId)
            assertEquals(settings.ocrModelId, restorable.ocrModelId)
            assertEquals("", restorable.webDavConfig.encryptionPassword)
            assertEquals("", restorable.s3Config.encryptionPassword)
        } finally {
            settingsStore.update(original)
        }
        Unit
    }

    private fun assertFixtureProvider(settings: Settings, id: Uuid, key: String) {
        val provider = settings.providers.single { it.id == id } as ProviderSetting.OpenAI
        assertEquals(key, provider.apiKey)
        assertEquals("https://never-requested.invalid/v1", provider.baseUrl)
    }

    @Test fun restoresLifetimeTotalsEvenAfterDetailPruning() = runBlocking {
        ledger.record(UsagePurpose.MAIN, TokenUsage(promptTokens = 40, completionTokens = 5, totalTokens = 45))
        assertEquals(1, ledger.prune(at = Long.MAX_VALUE))
        val archive = manager.createBackup(listOf(BackupItem.DATABASE))

        ledger.record(UsagePurpose.MAIN, TokenUsage(promptTokens = 10, totalTokens = 10))
        manager.stageRestore(archive, listOf(BackupItem.DATABASE))
        assertEquals(50L, ledger.lifetimeUsage().inputTokens)

        liveDatabase.close()
        usageDatabase.close()
        assertTrue(BackupManager.applyPendingRestore(context, JsonInstant))
        usageDatabase = UsageLedgerDatabaseFactory.create(context)
        val restored = UsageLedger(
            dao = usageDatabase.usageRecordDao(),
            legacyUsage = { error("Already baselined") },
        )
        assertEquals(40L, restored.lifetimeUsage().inputTokens)
        assertEquals(5L, restored.lifetimeUsage().outputTokens)
        assertEquals(0, usageDatabase.usageRecordDao().count())
    }

    @Test fun migratesVersionOneDetailsAndBaselinesOnlyOnce() = runBlocking {
        val path = File(directory, "legacy-usage.db").absolutePath
        val original = UsageLedgerDatabaseFactory.create(context, path)
        try {
            val ledger = UsageLedger(original.usageRecordDao())
            ledger.record(UsagePurpose.MAIN, TokenUsage(promptTokens = 40, completionTokens = 5, totalTokens = 45))
            original.openHelper.writableDatabase.apply {
                execSQL("DROP TABLE lifetime_usage")
                // Build a true pre-timing table even on Android SQLite versions without DROP COLUMN.
                val tableSql = query("SELECT sql FROM sqlite_master WHERE name = 'usage_records'").use { cursor ->
                    check(cursor.moveToFirst())
                    cursor.getString(0)
                }
                val indexes = query("SELECT sql FROM sqlite_master WHERE tbl_name = 'usage_records' AND type = 'index' AND sql IS NOT NULL").use { cursor ->
                    buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
                }
                val timings = Regex(", *`first_output(?:_start)?_ms` INTEGER")
                check(timings.findAll(tableSql).count() == 2)
                val oldColumns = query("PRAGMA table_info(usage_records)").use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) {
                            val name = cursor.getString(1)
                            if (name != "first_output_ms" && name != "first_output_start_ms") add(name)
                        }
                    }.joinToString(",") { "`$it`" }
                }
                execSQL("ALTER TABLE usage_records RENAME TO usage_records_v3")
                execSQL(tableSql.replace(timings, ""))
                execSQL("INSERT INTO usage_records ($oldColumns) SELECT $oldColumns FROM usage_records_v3")
                execSQL("DROP TABLE usage_records_v3")
                indexes.forEach { execSQL(it) }
                version = 1
            }
        } finally {
            original.close()
        }

        val migrated = UsageLedgerDatabaseFactory.create(context, path)
        try {
            val dao = migrated.usageRecordDao()
            assertEquals(1, dao.count())
            assertNull(dao.latest(1).single().firstOutputMs)
            assertNull(dao.latest(1).single().firstOutputStartMs)
            val ledger = UsageLedger(dao, legacyUsage = { LifetimeUsage(inputTokens = 60, outputTokens = 3) })
            assertEquals(LifetimeUsage(inputTokens = 60, outputTokens = 5, legacyBaselined = true), ledger.lifetimeUsage())
            assertEquals(ledger.lifetimeUsage(), UsageLedger(dao, legacyUsage = { error("Already baselined") }).lifetimeUsage())
        } finally {
            migrated.close()
        }
    }

    @Test fun unsupportedSchemaIsRejectedBeforePublishing() = runBlocking {
        val future = File(directory, "future")
        withRoom(future) {
            it.openHelper.writableDatabase.version = 9999
        }
        val archive = File(directory, "future.zip")
        ZipOutputStream(archive.outputStream()).use { addFile(it, DatabaseBackup.ARCHIVE_DATABASE, future) }
        var failed = false
        try {
            manager.stageRestore(archive, listOf(BackupItem.DATABASE))
        } catch (_: Exception) {
            failed = true
        }
        assertTrue(failed)
        assertFalse(File(context.noBackupFilesDir, "backup-restore/pending").exists())
        assertEquals("live", probe(liveDatabase))
    }

    private fun probe(database: AppDatabase): String = database.openHelper.readableDatabase
        .query("SELECT text FROM backup_probe").use { check(it.moveToFirst()); it.getString(0) }

    private fun addFile(zip: ZipOutputStream, name: String, file: File) {
        zip.putNextEntry(ZipEntry(name))
        file.inputStream().use { it.copyTo(zip) }
        zip.closeEntry()
    }

    private fun <T> withRoom(file: File, block: (AppDatabase) -> T): T {
        val room = AppDatabaseFactory.create(context, file.path)
        return try {
            block(room)
        } finally {
            room.close()
        }
    }
}
