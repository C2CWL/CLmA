package com.clma.app.data.sync

import com.clma.app.R
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import com.clma.app.data.secrets.AgentSecretsStore
import com.clma.app.workflow.secrets.WorkflowSecretsStore
import com.clma.app.skills.js.SkillSecretsStore
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.datastore.settingsPreferencesStorageBytes
import com.clma.app.data.datastore.migration.SettingsJsonMigrator
import com.clma.app.data.db.AppDatabaseFactory
import com.clma.app.data.db.ChatDatabaseProtection
import com.clma.app.data.db.AppDatabase
import com.clma.app.data.db.ImportedDatabaseReconciler
import com.clma.app.data.db.SQLiteConfiguration
import com.clma.app.data.usage.UsageLedger
import com.clma.app.data.usage.UsageLedgerDatabase
import com.clma.app.data.usage.UsageLedgerDatabaseFactory
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

internal class ArchiveAuthenticationException(message: String, cause: Throwable) : java.io.IOException(message, cause)

/** Shared archive format and restore lifecycle for local, WebDAV and S3 backups. */
class BackupManager(
    private val context: Context,
    private val database: AppDatabase,
    private val settingsStore: SettingsStore,
    private val json: Json,
    private val usageDatabase: UsageLedgerDatabase,
    private val usageLedger: UsageLedger,
) {
    private val restoreMutex = Mutex()
    internal val localBackups by lazy { LocalBackups(context, this) }
    val localSnapshots by lazy { LocalSnapshotManager(context, this, settingsStore) }

    /** Estimated (pre-compression) size of each selectable [BackupItem]. Runs on the IO dispatcher. */
    suspend fun estimateItemSizes(): Map<BackupItem, Long> = withContext(Dispatchers.IO) {
        val db = context.getDatabasePath(SQLiteConfiguration.DATABASE_NAME)
        val usage = context.getDatabasePath(UsageLedgerDatabaseFactory.DATABASE_NAME)
        BackupSizeEstimator.estimate(
            filesDir = context.filesDir,
            databaseFiles = listOf(db, File(db.path + "-wal"), usage, File(usage.path + "-wal")),
        )
    }

    /** Read-only, scoped disk usage; intentionally excludes workspace runtimes and SDKs. */
    internal suspend fun estimateStorageUsage(): StorageUsage = withContext(Dispatchers.IO) {
        StorageUsage(
            items = estimateItemSizes(),
            settingsBytes = settingsPreferencesStorageBytes(context),
            cacheBytes = BackupSizeEstimator.directorySize(context.cacheDir),
            snapshotBytes = BackupSizeEstimator.directorySize(File(context.noBackupFilesDir, "local-snapshots")),
        )
    }

    suspend fun createBackup(items: Collection<BackupItem>, encryptionPassword: String = "",
        encryptEntireArchive: Boolean = false,
    ): File = withContext(Dispatchers.IO) {
        val selected = BackupItem.normalize(items).toSet()
        when (backupPasswordIssue(encryptEntireArchive, selected, encryptionPassword)) {
            BackupPasswordIssue.INVALID_ARCHIVE_PASSWORD ->
                throw IllegalArgumentException(context.getString(R.string.backup_archive_strong_password))
            BackupPasswordIssue.MISSING_SECRETS_PASSWORD ->
                throw IllegalArgumentException(context.getString(R.string.backup_secrets_password_required))
            null -> Unit
        }
        val timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
        val archive = File.createTempFile("backup_${timestamp}_", ".zip", context.cacheDir)
        val staging = Files.createTempDirectory(context.cacheDir.toPath(), "backup-").toFile()
        try {
            val settings = settingsStore.settingsFlowRaw.first()
            suspend fun writeZip(destination: java.io.OutputStream) = ZipOutputStream(destination).use { zip ->
                zip.putNextEntry(ZipEntry("settings.json"))
                // A whole-archive password is never included in another backup's settings.
                val safeSettings = settings.copy(
                    webDavConfig = settings.webDavConfig.copy(encryptionPassword = ""),
                    s3Config = settings.s3Config.copy(encryptionPassword = ""),
                )
                zip.write(json.encodeToString(safeSettings).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                if (BackupItem.DATABASE in selected) {
                    usageLedger.initializeLifetimeUsage()
                    val snapshot = File(staging, SQLiteConfiguration.DATABASE_NAME)
                    // Opening Room first finishes any pending upgrade of the live schema.
                    database.openHelper.writableDatabase
                    ChatDatabaseProtection.exportPortable(context, snapshot)
                    addFile(zip, snapshot, DatabaseBackup.ARCHIVE_DATABASE)
                    // The usage ledger is a separate file, but it belongs to the chat-records item:
                    // lifetime totals must survive the same backup and restore as the conversations.
                    val usageSnapshot = File(staging, UsageLedgerDatabaseFactory.DATABASE_NAME)
                    DatabaseBackup.createSnapshot(usageDatabase.openHelper.writableDatabase, usageSnapshot)
                    addFile(zip, usageSnapshot, DatabaseBackup.ARCHIVE_USAGE_LEDGER)
                }
                if (BackupItem.CONFIG in selected) {
                    for (name in BackupLayout.sharedPreferenceFiles) {
                        // commit waits for pending apply writes before the XML snapshot is read.
                        check(context.getSharedPreferences(name.removeSuffix(".xml"), Context.MODE_PRIVATE)
                            .edit().commit()) { "Cannot flush backup preferences: $name" }
                        val file = File(context.filesDir.parentFile, "shared_prefs/$name")
                        if (file.isFile) addFile(zip, file, "shared_prefs/$name")
                    }
                    val knownHosts = File(context.filesDir, "known_hosts")
                    if (knownHosts.isFile) addFile(zip, knownHosts, "known_hosts")
                    for (name in BackupLayout.configStoreFiles) {
                        val file = File(context.filesDir, "${BackupLayout.DATASTORE_DIR}/$name")
                        if (!file.isFile) continue
                        currentCoroutineContext().ensureActive()
                        addFile(zip, file, "${BackupLayout.DATASTORE_DIR}/$name")
                    }
                }
                for ((item, folder) in BackupLayout.subtreeFolders) {
                    if (item !in selected) continue
                    val directory = File(context.filesDir, folder)
                    addTree(zip, directory, folder)
                }
                if (BackupItem.WORKSPACES in selected) {
                    addWorkspaces(zip)
                }
                if (BackupItem.SECRETS in selected) {
                    val agentSecrets = AgentSecretsStore(context).exportAll()
                    val workflowSecrets = WorkflowSecretsStore(context).exportAll()
                    val skillSecrets = SkillSecretsStore(context).exportAll()
                    val payload = SecretsBackupPayload(
                        agentSecrets = agentSecrets,
                        workflowSecrets = workflowSecrets,
                        skillSecrets = skillSecrets,
                    )
                    val encryptedBytes = SecretsBackupCrypto.encrypt(payload, encryptionPassword.toCharArray(), json)
                    val secretsFile = File(staging, BackupLayout.SECRETS_FILE)
                    secretsFile.writeBytes(encryptedBytes)
                    addFile(zip, secretsFile, BackupLayout.SECRETS_FILE)
                }
            }
            if (encryptEntireArchive) {
                val password = encryptionPassword.toCharArray()
                val job = currentCoroutineContext()
                try {
                    FileOutputStream(archive).buffered().use { encrypted ->
                        WholeBackupEncryption.write(encrypted, password, { job.ensureActive() }, ::writeZip)
                    }
                } finally { password.fill('\u0000') }
            } else FileOutputStream(archive).use { writeZip(it) }
            archive
        } catch (e: Throwable) {
            archive.delete()
            throw e
        } finally {
            staging.deleteRecursively()
        }
    }

    /** Archives every file under [directory] as `<prefix>/<relative path>`. */
    private suspend fun addTree(zip: ZipOutputStream, directory: File, prefix: String) {
        for (file in directory.walkTopDown()) {
            if (!file.isFile) continue
            currentCoroutineContext().ensureActive()
            val relative = file.relativeTo(directory).invariantSeparatorsPath
            PendingRestore.resolveInside(directory, relative)
            addFile(zip, file, "$prefix/$relative")
        }
    }

    /**
     * Workspace data, deliberately excluding the proot rootfs (`workspaces/<root>/linux`, often
     * hundreds of MB and reproducible by reinstalling) and scratch dirs (`tmp`). Two areas are
     * captured: the per-workspace `files/` tree, and the on-device agent's `~`.
     */
    private suspend fun addWorkspaces(zip: ZipOutputStream) {
        val roots = File(context.filesDir, BackupLayout.WORKSPACES_ROOT)
        for (root in roots.listFiles().orEmpty()) {
            if (!root.isDirectory) continue
            val filesDir = File(root, BackupLayout.WORKSPACE_FILES_DIR)
            addTree(
                zip = zip,
                directory = filesDir,
                prefix = "${BackupLayout.WORKSPACES_ROOT}/${root.name}/${BackupLayout.WORKSPACE_FILES_DIR}",
            )
        }
        addTree(
            zip = zip,
            directory = File(context.filesDir, BackupLayout.AGENT_WORKSPACE_DIR),
            prefix = BackupLayout.AGENT_WORKSPACE_DIR,
        )
    }

    suspend fun stageRestore(
        archive: File,
        items: Collection<BackupItem>,
        encryptionPassword: String = "",
        restoreSettings: Boolean = true,
    ) =
        withContext(Dispatchers.IO) {
            val selected = BackupItem.normalize(items).toSet()
            restoreMutex.withLock {
                val restore = pendingRestore(context)
                val staging = restore.createStagingDirectory()
                var unlockedZip: File? = null
                try {
                    val payload = File(staging, "payload")
                    val stagedDatabase = File(payload, "database/${SQLiteConfiguration.DATABASE_NAME}")
                    val stagedWal = File(stagedDatabase.path + "-wal")
                    val stagedUsage = File(payload, "database/${UsageLedgerDatabaseFactory.DATABASE_NAME}")
                    val stagedUsageWal = File(stagedUsage.path + "-wal")
                    val seen = mutableSetOf<String>()
                    var restoredEntries = 0
                    val quota = RestoreQuota(availableBytes = { staging.usableSpace })
                    val restoreContext = currentCoroutineContext()
                    val zipSource = if (WholeBackupEncryption.isEncrypted(archive)) {
                        require(encryptionPassword.isNotBlank()) {
                            context.getString(R.string.backup_secrets_enter_password)
                        }
                        require(archive.length() <= WholeBackupEncryption.maxArchiveBytes)
                        val decrypted = File.createTempFile("backup-unlocked-", ".zip", staging)
                        unlockedZip = decrypted
                        val password = encryptionPassword.toCharArray()
                        try {
                            archive.inputStream().buffered().use { source ->
                                decrypted.outputStream().buffered().use { destination ->
                                    WholeBackupEncryption.read(source, destination, password,
                                        { restoreContext.ensureActive() }, { decrypted.usableSpace })
                                }
                            }
                        } catch (error: WholeBackupEncryption.InvalidArchive) {
                            val message = context.getString(R.string.backup_archive_unlock_failed)
                            if (error.cause is javax.crypto.AEADBadTagException) {
                                throw ArchiveAuthenticationException(message, error)
                            }
                            throw java.io.IOException(message, error)
                        } finally { password.fill('\u0000') }
                        decrypted
                    } else archive
                    ZipFile(zipSource).use { zip ->
                        for (entry in zip.entries()) {
                            currentCoroutineContext().ensureActive()
                            quota.countEntry()
                            if (entry.isDirectory) continue
                            if (entry.name == "settings.json") {
                                if (restoreSettings) {
                                    require(seen.add(entry.name)) { "Duplicate backup entry: ${entry.name}" }
                                    val settingsJson = zip.getInputStream(entry).use { input ->
                                        readRestoreSettings(input, quota) { restoreContext.ensureActive() }
                                    }
                                    val settings = json.decodeFromString<Settings>(SettingsJsonMigrator.migrate(settingsJson))
                                    require(!settings.init) { "Backup contains uninitialized settings" }
                                    restore.stageProtectedMetadata(staging, entry.name, json.encodeToString(settings))
                                    restoredEntries++
                                }
                                continue
                            }
                            val target = when (entry.name) {
                                DatabaseBackup.ARCHIVE_DATABASE ->
                                    if (BackupItem.DATABASE in selected) stagedDatabase else null

                                DatabaseBackup.WAL ->
                                    if (BackupItem.DATABASE in selected) stagedWal else null

                                DatabaseBackup.SHM -> null // Rebuilt by SQLite; never restore shared-memory state.
                                DatabaseBackup.ARCHIVE_USAGE_LEDGER ->
                                    if (BackupItem.DATABASE in selected) stagedUsage else null
                                DatabaseBackup.USAGE_WAL ->
                                    if (BackupItem.DATABASE in selected) stagedUsageWal else null
                                DatabaseBackup.USAGE_SHM -> null
                                BackupLayout.SECRETS_FILE ->
                                    if (BackupItem.SECRETS in selected) File(staging, BackupLayout.SECRETS_FILE) else null
                                else -> {
                                    val item = BackupLayout.itemForEntry(entry.name)
                                    if (item != null && BackupLayout.acceptsRestoreEntry(item, selected)) {
                                        PendingRestore.resolveInside(File(payload, "files"), entry.name)
                                    } else null
                                }
                            } ?: continue
                            require(seen.add(entry.name)) { "Duplicate backup entry: ${entry.name}" }
                            check(target.parentFile!!.isDirectory || target.parentFile!!.mkdirs()) {
                                "Cannot create backup staging directory"
                            }
                            zip.getInputStream(entry).use { input ->
                                FileOutputStream(target).use { output ->
                                    quota.copy(input, output) { restoreContext.ensureActive() }
                                    output.fd.sync()
                                }
                            }
                            restoredEntries++
                        }
                    }
                    require(restoredEntries > 0) { "No selected data found in the backup" }
                    if (!restoreSettings && BackupItem.DATABASE in selected) {
                        require(stagedDatabase.isFile) { "Snapshot has no app database" }
                    }
                    require(!stagedWal.exists() || stagedDatabase.exists()) { "Backup WAL has no matching database" }
                    require(!stagedUsageWal.exists() || stagedUsage.exists()) { "Usage WAL has no matching database" }
                    if (stagedDatabase.exists()) {
                        DatabaseBackup.normalize(context, stagedDatabase)
                        // A backup exported from upstream RikkaHub lacks the fork-only tables and
                        // carries upstream's schema version; reconcile the staged copy before Room
                        // opens it so the import neither fails validation nor crashes on first launch.
                        ImportedDatabaseReconciler.reconcileDatabaseFile(stagedDatabase)
                        // Reject unsupported schemas before publishing; run supported old migrations on the copy.
                        val room = AppDatabaseFactory.create(context, stagedDatabase.absolutePath)
                        try {
                            DatabaseBackup.checkpoint(room.openHelper.writableDatabase)
                        } finally {
                            room.close()
                        }
                        DatabaseBackup.removeSidecars(stagedDatabase)
                        ChatDatabaseProtection.protectPreparedRestore(context, stagedDatabase)
                    }
                    if (stagedUsage.exists()) {
                        DatabaseBackup.normalize(context, stagedUsage)
                        val usageRoom = UsageLedgerDatabaseFactory.create(context, stagedUsage.absolutePath)
                        try {
                            DatabaseBackup.checkpoint(usageRoom.openHelper.writableDatabase)
                        } finally {
                            usageRoom.close()
                        }
                        DatabaseBackup.removeSidecars(stagedUsage)
                    }

                    val secretsEncFile = File(staging, BackupLayout.SECRETS_FILE)
                    if (secretsEncFile.exists() && BackupItem.SECRETS in selected) {
                        require(encryptionPassword.isNotBlank()) {
                            context.getString(R.string.backup_secrets_enter_password)
                        }
                        val payload = SecretsBackupCrypto.decrypt(secretsEncFile.readBytes(), encryptionPassword.toCharArray(), json)
                        restore.stageProtectedMetadata(
                            staging, "staged_secrets.json", json.encodeToString(SecretsBackupPayload.serializer(), payload),
                        )
                        secretsEncFile.delete()
                    }

                    currentCoroutineContext().ensureActive()
                    unlockedZip?.let { check(it.delete() || !it.exists()) { "Could not remove temporary ZIP" } }
                    localSnapshots.beforeRestore(selected)
                    currentCoroutineContext().ensureActive()
                    restore.publish(staging)
                } finally {
                    unlockedZip?.delete()
                    staging.deleteRecursively()
                }
            }
        }

    private fun readRestoreSettings(
        input: java.io.InputStream, quota: RestoreQuota, checkActive: () -> Unit,
    ): String {
        // These settings must be decoded into memory either way. Bound the allocation
        // before encrypted publication instead of expanding an arbitrary ZIP entry.
        val buffer = java.io.ByteArrayOutputStream()
        val maximum = 32 * 1024 * 1024
        val bounded = object : java.io.OutputStream() {
            override fun write(value: Int) {
                require(buffer.size() < maximum) { "Backup settings are too large" }
                buffer.write(value)
            }

            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                require(length <= maximum - buffer.size()) { "Backup settings are too large" }
                buffer.write(bytes, offset, length)
            }
        }
        quota.copy(input, bounded, checkActive)
        return buffer.toString(Charsets.UTF_8.name())
    }

    private fun addFile(zip: ZipOutputStream, file: File, name: String) {
        zip.putNextEntry(ZipEntry(name))
        file.inputStream().use { it.copyTo(zip) }
        zip.closeEntry()
    }

    companion object {
        private fun pendingRestore(context: Context) = PendingRestore(
            root = File(context.noBackupFilesDir, "backup-restore"),
            databaseFile = context.getDatabasePath(SQLiteConfiguration.DATABASE_NAME),
            filesDir = context.filesDir,
            extraDatabaseFiles = listOf(context.getDatabasePath(UsageLedgerDatabaseFactory.DATABASE_NAME)),
            metadataCodec = RestoreMetadataCipher.androidKeyStore(),
        )

        /** Must finish before Koin, Room, SettingsStore or any background consumers are initialized. */
        suspend fun applyPendingRestore(context: Context, json: Json): Boolean = withContext(Dispatchers.IO) {
            pendingRestore(context).installRestore(
                restoreSettings = { settingsJson ->
                    val settings = json.decodeFromString<Settings>(settingsJson)
                    SettingsStore.restoreBeforeInitialization(
                        context = context,
                        settings = LocalUriRemap.apply(settings, context.filesDir),
                    )
                },
                restoreSecrets = { secretsJson ->
                    val payload = json.decodeFromString(SecretsBackupPayload.serializer(), secretsJson)
                    if (payload.agentSecrets.isNotEmpty()) {
                        AgentSecretsStore(context).importAll(payload.agentSecrets)
                    }
                    if (payload.workflowSecrets.isNotEmpty()) {
                        WorkflowSecretsStore(context).importAll(payload.workflowSecrets)
                    }
                    if (payload.skillSecrets.isNotEmpty()) {
                        SkillSecretsStore(context).importAll(payload.skillSecrets)
                    }
                }
            )
        }
    }
}