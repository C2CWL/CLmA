package com.clma.app.data.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.UUID

/**
 * Staged restores live outside cache and are installed before any database/settings consumers start.
 * The journal and atomic moves allow an interrupted installation to resume on the next launch.
 */
internal class PendingRestore(
    private val root: File,
    private val databaseFile: File,
    private val filesDir: File,
    private val extraDatabaseFiles: List<File> = emptyList(),
    private val metadataCodec: RestoreMetadataCodec? = null,
) {
    private val pending get() = File(root, "pending")
    private val databaseFiles = listOf(databaseFile) + extraDatabaseFiles

    fun createStagingDirectory(): File {
        check(!pending.exists()) { "A backup restore is already pending. Restart the app first." }
        check(root.isDirectory || root.mkdirs()) { "Cannot create backup staging directory" }
        return Files.createTempDirectory(root.toPath(), "preparing-").toFile()
    }

    fun publish(staging: File) {
        check(!pending.exists()) { "A backup restore is already pending. Restart the app first." }
        move(staging, pending)
    }

    fun stageProtectedMetadata(staging: File, name: String, json: String) {
        val codec = checkNotNull(metadataCodec)
        val bytes = json.encodeToByteArray()
        try {
            writeDurably(File(staging, "$name.enc"), codec.seal(name, bytes))
        } finally {
            bytes.fill(0)
        }
    }

    private fun readStagedMetadata(name: String): String? {
        val protected = File(pending, "$name.enc")
        if (protected.exists()) {
            // A broken protected record never falls back to an older plaintext record.
            val bytes = checkNotNull(metadataCodec).open(name, protected.readBytes())
            return try { bytes.decodeToString() } finally { bytes.fill(0) }
        }
        return File(pending, name).takeIf { it.isFile }?.readText()
    }

    /** Installs the staged payload. Deliberately not named `apply`, which silently falls back to the stdlib scope function. */
    suspend fun installRestore(
        restoreSettings: suspend (String) -> Unit,
        restoreSecrets: (suspend (String) -> Unit)? = null,
    ): Boolean {
        // Completed restores must never be replayed, even if cleanup was interrupted.
        root.listFiles()?.filter {
            it.name.startsWith("completed-") || it.name.startsWith("preparing-")
        }?.forEach { it.deleteRecursively() }
        if (!pending.isDirectory) return false

        val journal = File(pending, "journal.json")
        val entries = if (journal.exists()) {
            // An existing journal may describe an interrupted installation; keep it if reading fails.
            Json.decodeFromString<List<RestoreEntry>>(journal.readText())
        } else {
            try {
                buildEntries().also { writeDurably(journal, Json.encodeToString(it)) }
            } catch (e: Exception) {
                // No live files have been changed yet, so this restore can be safely rejected.
                move(pending, File(root, "failed-${UUID.randomUUID()}"))
                throw RestoreFailedException(e)
            }
        }
        try {
            // Verify both records before invoking callbacks or moving files, on retries too.
            val settings = readStagedMetadata("settings.json")
            val stagedSecrets = if (restoreSecrets != null) readStagedMetadata("staged_secrets.json") else null
            entries.forEach { entry ->
                val target = targetFile(entry.path)
                val original = File(pending, "originals/${entry.path}")
                val source = File(pending, "payload/${entry.path}")
                if (entry.install && !source.exists()) {
                    // A previous process already moved this source into place.
                    check(target.isFile) { "Interrupted restore is missing ${entry.path}" }
                } else {
                    if (entry.hadOriginal && !original.exists()) move(target, original)
                    if (entry.install) move(source, target)
                }
            }
            if (settings != null) restoreSettings(settings)
            if (stagedSecrets != null) restoreSecrets?.invoke(stagedSecrets)
        } catch (e: Exception) {
            try {
                rollback(entries)
            } catch (rollbackError: Exception) {
                e.addSuppressed(rollbackError)
                // Do not start the app with a partially restored database. Keep the journal for retry.
                throw e
            }
            move(pending, File(root, "failed-${UUID.randomUUID()}"))
            throw RestoreFailedException(e)
        }

        // Commit by removing the pending name atomically before any live connection can be opened.
        // If this move fails, startup aborts and the next launch retries the same installation.
        val completed = File(root, "completed-${UUID.randomUUID()}")
        move(pending, completed)
        completed.deleteRecursively()
        return true
    }

    private fun buildEntries(): List<RestoreEntry> {
        val payload = File(pending, "payload")
        val paths = payload.walkTopDown().filter { it.isFile }.map {
            it.relativeTo(payload).invariantSeparatorsPath
        }.toList().sorted()
        val entries = paths.map { path ->
            RestoreEntry(path, install = true, hadOriginal = targetFile(path).exists())
        }.toMutableList()
        databaseFiles.forEach { file ->
            if (paths.contains("database/${file.name}")) {
                // The new database is standalone. Keep the old DB's sidecars with the old DB only.
                for (suffix in listOf("-wal", "-shm", "-journal")) {
                    val path = "database/${file.name}$suffix"
                    entries.add(0, RestoreEntry(path, install = false, hadOriginal = targetFile(path).exists()))
                }
            }
        }
        return entries
    }

    private fun rollback(entries: List<RestoreEntry>) {
        entries.asReversed().forEach { entry ->
            val target = targetFile(entry.path)
            val original = File(pending, "originals/${entry.path}")
            val source = File(pending, "payload/${entry.path}")
            if (entry.install && !source.exists() && target.exists()) move(target, source)
            if (original.exists()) move(original, target)
        }
    }

    private fun targetFile(path: String): File {
        return when {
            path.startsWith("database/") -> {
                val name = path.removePrefix("database/")
                val database = databaseFiles.firstOrNull { file ->
                    name in listOf(file.name, file.name + "-wal", file.name + "-shm", file.name + "-journal")
                }
                require(database != null) { "Invalid restore database path" }
                File(database.parentFile, name)
            }
            path.startsWith("files/shared_prefs/") -> {
                val name = path.removePrefix("files/shared_prefs/")
                require(name in BackupLayout.sharedPreferenceFiles) { "Invalid preference restore path" }
                resolveInside(File(filesDir.parentFile, "shared_prefs"), name)
            }
            path.startsWith("files/") -> resolveInside(filesDir, path.removePrefix("files/"))
            else -> error("Invalid restore path: $path")
        }
    }

    @Serializable
    private data class RestoreEntry(val path: String, val install: Boolean, val hadOriginal: Boolean)

    companion object {
        fun resolveInside(root: File, relativePath: String): File {
            require(relativePath.isNotBlank() && !relativePath.startsWith('/') &&
                '\\' !in relativePath && relativePath.split('/').none { it == ".." || it == "." }) {
                "Invalid backup file path: $relativePath"
            }
            val target = File(root, relativePath).canonicalFile
            require(target.path.startsWith(root.canonicalPath + File.separator)) {
                "Backup file is outside its target directory"
            }
            return target
        }

        fun writeDurably(file: File, text: String) = writeDurably(file, text.encodeToByteArray())

        private fun writeDurably(file: File, bytes: ByteArray) {
            val temporary = File(file.parentFile, file.name + ".tmp")
            FileOutputStream(temporary).use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            move(temporary, file)
        }

        private fun move(source: File, target: File) {
            val parent = requireNotNull(target.parentFile)
            check(parent.isDirectory || parent.mkdirs()) { "Cannot create restore directory" }
            Files.move(source.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        }
    }
}

/** Only thrown when original files are intact and the failed import has been isolated. */
internal class RestoreFailedException(cause: Exception) : Exception("Backup restore failed; original files restored", cause)
