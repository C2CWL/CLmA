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
 * The CREATE TABLE below matches [com.clma.app.data.db.entity.ConversationProgressEntity]
 * with no indices and no default values. The foreign key lives on the entity only, the same
 * way [com.clma.app.data.db.entity.ConversationCompactionEntity] is declared without an FK
 * clause in its hand-written siblings — Room's identity hash is computed from the entity,
 * and this step only has to create the table. `IF NOT EXISTS` keeps the step idempotent.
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
                    PRIMARY KEY(`conversation_id`)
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
