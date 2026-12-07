package com.clma.app.data.db

import android.content.Context
import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.clma.app.data.sync.DatabaseBackup
import java.io.File

/** Chat-only encryption. The usage ledger and other databases keep their own open helpers. */
internal object ChatDatabaseProtection {
    private fun liveFile(context: Context) = context.getDatabasePath(SQLiteConfiguration.DATABASE_NAME)

    @Synchronized
    fun factoryForLive(context: Context): SupportSQLiteOpenHelper.Factory {
        val file = liveFile(context)
        val legacy = ChatCipherDatabase.legacyPlaintext(file)
        val key = ChatDatabaseKey.load(context, allowCreate = !file.exists() || legacy)
        val hook = EncryptedChatTokenizer.hook(context)
        return try {
            if (legacy) {
                // Requery knows CLmA's historic SQLite and can checkpoint/validate its WAL.
                DatabaseBackup.normalize(context, file)
                ChatCipherDatabase.encryptPlaintextInPlace(file, key, hook)
            }
            ChatCipherDatabase.factory(key, hook)
        } finally {
            key.fill(0)
        }
    }

    fun exportPortable(context: Context, output: File) {
        val key = ChatDatabaseKey.load(context, allowCreate = false)
        try {
            ChatCipherDatabase.exportPortable(liveFile(context), key, output, EncryptedChatTokenizer.hook(context))
        } finally {
            key.fill(0)
        }
    }

    fun protectPreparedRestore(context: Context, prepared: File) {
        val live = liveFile(context)
        val legacy = ChatCipherDatabase.legacyPlaintext(live)
        val key = ChatDatabaseKey.load(context, allowCreate = !live.exists() || legacy)
        try {
            // Old and cross-device backups contain a portable database. Seal it to this
            // installation before the restore journal can replace the old live database.
            ChatCipherDatabase.encryptPlaintextInPlace(prepared, key, EncryptedChatTokenizer.hook(context))
        } finally {
            key.fill(0)
        }
    }
}
