package com.clma.app.data.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Existing summaries cannot be tied to a selected prefix retroactively. */
val Migration_38_39 = object : Migration(38, 39) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `conversation_compaction` ADD COLUMN `source_prefix_fingerprint` TEXT")
    }
}
