package com.clma.app.data.sync

import android.content.Context
import com.clma.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipFile

internal enum class LocalRestoreResult { STAGED, ASK_ARCHIVE_PASSWORD, ASK_SECRETS_PASSWORD }

internal class LocalBackups(private val context: Context, private val manager: BackupManager) {
    // Outside Settings, shared_prefs, datastore and every archived files/ subtree.
    private val file = File(context.noBackupFilesDir, "local-backup-password.enc")
    private val cipher = RestoreMetadataCipher.androidKeyStore("clma_local_backup_password")

    suspend fun hasPassword() = withContext(Dispatchers.IO) { file.exists() }

    suspend fun setPassword(password: String?) = withContext(Dispatchers.IO) {
        if (password == null) {
            Files.deleteIfExists(file.toPath())
        } else {
            require(WholeBackupEncryption.acceptsPassword(password))
            val temp = File.createTempFile("password-", ".tmp", file.parentFile)
            val bytes = password.encodeToByteArray(throwOnInvalidSequence = true)
            try {
                temp.writeBytes(cipher.seal(file.name, bytes))
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally {
                bytes.fill(0)
                temp.delete()
            }
        }
        Unit
    }

    // Only resolve an explicitly selected device preset for this operation, never into Settings.
    suspend fun requirePreset(): String = withContext(Dispatchers.IO) {
        check(file.exists()) { context.getString(R.string.backup_missing_local) }
        readPassword()
    }

    private fun readPassword(): String {
        val bytes = cipher.open(file.name, file.readBytes())
        return try { bytes.decodeToString() } finally { bytes.fill(0) }
    }

    suspend fun export(items: Collection<BackupItem>, encryptedTarget: Boolean): File = withContext(Dispatchers.IO) {
        // The launcher fixes the requested format. Never silently downgrade after a picker round trip.
        check(file.exists() == encryptedTarget) { context.getString(R.string.backup_local_changed) }
        if (encryptedTarget) {
            manager.createBackup(items, readPassword(), encryptEntireArchive = true)
        } else {
            manager.createBackup(BackupItem.normalize(items) - BackupItem.SECRETS)
        }
    }

    suspend fun restore(archive: File, items: Collection<BackupItem>, manual: String? = null): LocalRestoreResult =
        withContext(Dispatchers.IO) {
            val prompt = when {
                WholeBackupEncryption.isEncrypted(archive) -> LocalRestoreResult.ASK_ARCHIVE_PASSWORD
                BackupItem.SECRETS in items && ZipFile(archive).use { it.getEntry(BackupLayout.SECRETS_FILE) != null } ->
                    LocalRestoreResult.ASK_SECRETS_PASSWORD
                else -> null
            }
            // A lost Keystore key must still allow manual restore. Export always fails closed.
            stageLocalBackup(prompt, manual, savedPassword = {
                if (!file.exists()) null else try {
                    readPassword()
                } catch (_: Exception) {
                    null
                }
            }) { password ->
                manager.stageRestore(archive, items, password)
            }
        }
}

// Only authentication failures before publication may trigger a second attempt.
internal suspend fun stageLocalBackup(
    prompt: LocalRestoreResult?,
    manual: String?,
    savedPassword: () -> String?,
    stage: suspend (String) -> Unit,
): LocalRestoreResult {
    if (prompt == null || manual != null) {
        stage(manual.orEmpty())
        return LocalRestoreResult.STAGED
    }
    val password = savedPassword() ?: return prompt
    return try {
        stage(password)
        LocalRestoreResult.STAGED
    } catch (_: ArchiveAuthenticationException) {
        prompt
    } catch (_: BadPasswordOrCorruptedSecretException) {
        prompt
    }
}
