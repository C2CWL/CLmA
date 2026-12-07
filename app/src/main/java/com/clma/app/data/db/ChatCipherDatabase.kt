package com.clma.app.data.db

import android.content.Context
import android.system.Os
import android.system.OsConstants
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import net.zetetic.database.DatabaseErrorHandler
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook
import net.zetetic.database.sqlcipher.SQLiteOpenHelper
import java.io.File
import java.io.RandomAccessFile

/** Fail closed. The stock SQLCipher SupportOpenHelper adapter may delete a database on open errors. */
internal object ChatCipherDatabase {
    private val preserveDatabase = DatabaseErrorHandler { _, failure -> throw failure }
    private val plaintextHeader = "SQLite format 3\u0000".encodeToByteArray()
    private val emptyKey = byteArrayOf()

    fun factory(key: ByteArray, hook: SQLiteDatabaseHook): SupportSQLiteOpenHelper.Factory {
        val ownedKey = key.copyOf()
        return SupportSQLiteOpenHelper.Factory { config ->
            require(!config.useNoBackupDirectory && config.name != null) { "Unexpected chat database path" }
            val delegate = object : SQLiteOpenHelper(
                config.context, config.name, ownedKey.copyOf(), null, config.callback.version,
                0, preserveDatabase, hook, false,
            ) {
                override fun onConfigure(db: SQLiteDatabase) = config.callback.onConfigure(db)
                override fun onCreate(db: SQLiteDatabase) = config.callback.onCreate(db)
                override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) =
                    config.callback.onUpgrade(db, old, new)
                override fun onDowngrade(db: SQLiteDatabase, old: Int, new: Int) =
                    config.callback.onDowngrade(db, old, new)
                override fun onOpen(db: SQLiteDatabase) = config.callback.onOpen(db)
            }
            object : SupportSQLiteOpenHelper {
                override val databaseName: String? get() = delegate.databaseName
                override val readableDatabase: SupportSQLiteDatabase get() = delegate.writableDatabase
                override val writableDatabase: SupportSQLiteDatabase get() = delegate.writableDatabase
                override fun setWriteAheadLoggingEnabled(enabled: Boolean) =
                    delegate.setWriteAheadLoggingEnabled(enabled)
                override fun close() = delegate.close()
            }
        }
    }

    fun legacyPlaintext(file: File): Boolean {
        if (!file.exists()) {
            check(!File(file.path + "-wal").exists() && !File(file.path + "-shm").exists()) {
                "Chat database file is missing but its journal still exists"
            }
            return false
        }
        return file.inputStream().use { stream ->
            val bytes = ByteArray(plaintextHeader.size)
            var read = 0
            while (read < bytes.size) {
                val next = stream.read(bytes, read, bytes.size - read)
                if (next < 0) error("Chat database header is incomplete")
                read += next
            }
            bytes.contentEquals(plaintextHeader)
        }
    }

    /**
     * Caller holds the startup database lock, with no live helper open. A failed stage or bad key
     * cannot replace the only readable copy. The source WAL is checkpointed before the atomic swap.
     */
    fun encryptPlaintextInPlace(file: File, key: ByteArray, hook: SQLiteDatabaseHook) {
        check(legacyPlaintext(file))
        open(file.path, emptyKey, SQLiteDatabase.OPEN_READWRITE, hook).use { original ->
            original.query("PRAGMA wal_checkpoint(TRUNCATE)").use { cursor ->
                check(cursor.moveToFirst() && cursor.getInt(0) == 0) { "Chat database journal is busy" }
            }
            verifyIntegrity(original)
        }
        val stage = File(file.parentFile, ".${file.name}.clma-encrypted-stage")
        // Only this exact generated encrypted staging filename can be discarded on restart.
        discardStage(stage)
        try {
            exportCopy(file, emptyKey, stage, key, hook)
            check(!legacyPlaintext(stage)) { "Chat migration did not produce an encrypted file" }
            check(!File(file.path + "-wal").exists() || File(file.path + "-wal").length() == 0L) {
                "Chat database journal changed during migration"
            }
            syncFile(stage)
            // Leave empty old sidecars alone until just before the atomic rename; never remove a
            // sidecar with data. At this point the original main file is complete on its own.
            for (suffix in listOf("-wal", "-shm")) {
                val old = File(file.path + suffix)
                check(!old.exists() || old.delete()) { "Could not clear the old chat database journal" }
            }
            Os.rename(stage.path, file.path)
            syncDirectory(requireNotNull(file.parentFile))
        } finally {
            discardStage(stage)
        }
    }

    /** Decrypted standalone snapshot for the portable backup container, never the device key. */
    fun exportPortable(source: File, key: ByteArray, destination: File, hook: SQLiteDatabaseHook) =
        exportCopy(source, key, destination, emptyKey, hook)

    private fun exportCopy(
        source: File,
        sourceKey: ByteArray,
        output: File,
        outputKey: ByteArray,
        hook: SQLiteDatabaseHook,
    ) {
        check(source.isFile && !output.exists())
        // Use a dedicated in-memory primary database. ATTACH never changes the active Room
        // connection settings; the source is read inside sqlcipher_export's SQLite snapshot.
        open(":memory:", emptyKey, SQLiteDatabase.CREATE_IF_NECESSARY, hook).use { transfer ->
            transfer.execSQL("ATTACH DATABASE ? AS source KEY ?", arrayOf(source.absolutePath, sourceKey.decodeToString()))
            try {
                transfer.execSQL("ATTACH DATABASE ? AS output KEY ?", arrayOf(output.absolutePath, outputKey.decodeToString()))
                try {
                    transfer.query("PRAGMA source.user_version").use { version ->
                        check(version.moveToFirst())
                        val userVersion = version.getInt(0)
                        check(userVersion > 0) { "Unexpected chat database schema version" }
                        transfer.query("SELECT sqlcipher_export('output', 'source')").use {
                            check(it.moveToFirst()) { "Chat database export did not complete" }
                        }
                        transfer.execSQL("PRAGMA output.user_version = $userVersion")
                    }
                } finally {
                    transfer.execSQL("DETACH DATABASE output")
                }
            } finally {
                transfer.execSQL("DETACH DATABASE source")
            }
        }
        open(output.path, outputKey, SQLiteDatabase.OPEN_READONLY, hook).use(::verifyIntegrity)
        syncFile(output)
    }

    private fun open(path: String, key: ByteArray, flags: Int, hook: SQLiteDatabaseHook) =
        SQLiteDatabase.openDatabase(path, key, null, flags, preserveDatabase, hook)

    private fun verifyIntegrity(db: SupportSQLiteDatabase) {
        db.query("PRAGMA integrity_check").use {
            check(it.moveToFirst() && it.getString(0) == "ok" && !it.moveToNext()) {
                "Chat database integrity check failed"
            }
        }
        db.query("SELECT id FROM room_master_table WHERE id = 42").use {
            check(it.moveToFirst()) { "Chat database did not retain its Room identity" }
        }
    }

    private fun discardStage(stage: File) {
        for (file in listOf(File(stage.path + "-wal"), File(stage.path + "-shm"), File(stage.path + "-journal"), stage)) {
            check(!file.exists() || file.delete()) { "Could not clear the encrypted chat staging file" }
        }
    }

    private fun syncFile(file: File) = RandomAccessFile(file, "rw").use { it.fd.sync() }

    private fun syncDirectory(directory: File) {
        val fd = Os.open(directory.path, OsConstants.O_RDONLY, 0)
        try { Os.fsync(fd) } finally { Os.close(fd) }
    }
}
