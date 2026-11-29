package com.clma.app.data.db.migrations

import android.util.Log
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

private const val TAG = "Migration_36_37"

/**
 * v36 → v37: the `conversation_progress` table backing the per-conversation progress card.
 *
 * Hand-written instead of an AutoMigration: 32.json..36.json were never committed (fork
 * migrations 31→36 are all explicit), so Room cannot generate 36→37 from a schema file.
 * The FOREIGN KEY clause must be written here: Room validates the real table against
 * [com.clma.app.data.db.entity.ConversationProgressEntity] on every open, and a CREATE TABLE
 * without it fails with "Migration didn't properly handle". `IF NOT EXISTS` keeps the step
 * idempotent for databases restored from a backup that already carried the table.
 */
val Migration_36_37 = object : Migration(36, 37) {
    override fun migrate(db: SupportSQLiteDatabase) {
        Log.i(TAG, "migrate: start migrate from 36 to 37 (conversation_progress)")
        db.beginTransaction()
        try {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `conversation_progress` (
                    `conversation_id` TEXT NOT NULL,
                    `body` TEXT NOT NULL,
                    `updated_at` INTEGER NOT NULL,
                    PRIMARY KEY(`conversation_id`),
                    FOREIGN KEY(`conversation_id`) REFERENCES `ConversationEntity`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.setTransactionSuccessful()
            Log.i(TAG, "migrate: migrate from 36 to 37 success")
        } finally {
            db.endTransaction()
        }
    }
}
