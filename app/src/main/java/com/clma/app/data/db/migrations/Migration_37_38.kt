package com.clma.app.data.db.migrations

import android.util.Log
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

private const val TAG = "Migration_37_38"

/**
 * v37 → v38: rebuild `conversation_progress` with the FOREIGN KEY that Migration_36_37 omitted.
 *
 * v5.0 users already ran 36→37, so their table has no FK and Room's open validation crashes
 * with "Migration didn't properly handle". Rebuilding adds the FK and keeps existing progress
 * cards. Orphan rows (no matching conversation) are skipped so the FK can be created even on
 * databases restored from unusual backups.
 */
val Migration_37_38 = object : Migration(37, 38) {
    override fun migrate(db: SupportSQLiteDatabase) {
        Log.i(TAG, "migrate: start migrate from 37 to 38 (conversation_progress FK)")
        db.beginTransaction()
        try {
            db.execSQL(
                """
                CREATE TABLE `conversation_progress_new` (
                    `conversation_id` TEXT NOT NULL,
                    `body` TEXT NOT NULL,
                    `updated_at` INTEGER NOT NULL,
                    PRIMARY KEY(`conversation_id`),
                    FOREIGN KEY(`conversation_id`) REFERENCES `ConversationEntity`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO `conversation_progress_new` (`conversation_id`, `body`, `updated_at`)
                SELECT `conversation_id`, `body`, `updated_at` FROM `conversation_progress`
                WHERE `conversation_id` IN (SELECT `id` FROM `ConversationEntity`)
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `conversation_progress`")
            db.execSQL("ALTER TABLE `conversation_progress_new` RENAME TO `conversation_progress`")
            db.setTransactionSuccessful()
            Log.i(TAG, "migrate: migrate from 37 to 38 success")
        } finally {
            db.endTransaction()
        }
    }
}
