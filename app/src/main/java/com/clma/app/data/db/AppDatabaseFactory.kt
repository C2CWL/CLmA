package com.clma.app.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.clma.app.data.db.fts.SimpleDictManager
import com.clma.app.data.db.migrations.Migration_6_7
import com.clma.app.data.db.migrations.Migration_11_12
import com.clma.app.data.db.migrations.Migration_13_14
import com.clma.app.data.db.migrations.Migration_14_15
import com.clma.app.data.db.migrations.Migration_15_16
import com.clma.app.data.db.migrations.Migration_23_24
import com.clma.app.data.db.migrations.Migration_30_31
import com.clma.app.data.db.migrations.Migration_31_32
import com.clma.app.data.db.migrations.Migration_32_33
import com.clma.app.data.db.migrations.Migration_33_34
import com.clma.app.data.db.migrations.Migration_34_35
import com.clma.app.data.db.migrations.Migration_35_36
import com.clma.app.data.db.migrations.Migration_36_37
import com.clma.app.data.db.migrations.Migration_37_38
import com.clma.app.data.db.migrations.Migration_38_39
import com.clma.app.data.db.migrations.Migration_39_40
import com.clma.app.data.db.migrations.Migration_40_41

/** Shared schema, migrations and extensions for the app and staged backup validation. */
internal object AppDatabaseFactory {
    fun createLive(context: Context): AppDatabase = create(
        context, SQLiteConfiguration.DATABASE_NAME,
        SupportSQLiteOpenHelper.Factory { configuration ->
            ChatDatabaseProtection.factoryForLive(context).create(configuration)
        },
    )

    /** Plaintext staging only, before a portable restore is sealed to this installation. */
    fun create(
        context: Context,
        name: String = SQLiteConfiguration.DATABASE_NAME,
        factory: SupportSQLiteOpenHelper.Factory = SQLiteConfiguration.openHelperFactory(context),
    ): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, name)
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addMigrations(Migration_6_7, Migration_11_12, Migration_13_14, Migration_14_15, Migration_15_16, Migration_23_24, Migration_30_31, Migration_31_32, Migration_32_33, Migration_33_34, Migration_34_35, Migration_35_36, Migration_36_37, Migration_37_38, Migration_38_39, Migration_39_40, Migration_40_41)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onOpen(db: SupportSQLiteDatabase) {
                    // Both steps below are best-effort FTS setup: a failure here (missing dict
                    // assets, FTS5 module unavailable, native lib not loaded yet) must degrade
                    // search, not crash every single app launch by throwing out of onOpen and
                    // failing the whole database open.
                    try {
                        val dictDir = SimpleDictManager.extractDict(context)
                        val cursor = db.query("SELECT jieba_dict(?)", arrayOf(dictDir.absolutePath))
                        cursor.use {
                            if (it.moveToFirst()) {
                                val result = it.getString(0)
                                val success = result?.trimEnd('/') == dictDir.absolutePath.trimEnd('/')
                                if (!success) {
                                    android.util.Log.e(
                                        "DataSourceModule",
                                        "jieba_dict failed: $result, path=${dictDir.absolutePath}"
                                    )
                                }
                            }
                        }
                    } catch (e: Exception) {
                        android.util.Log.e("DataSourceModule", "onOpen: jieba_dict setup failed", e)
                    }

                    try {
                        db.execSQL(com.clma.app.data.db.fts.MESSAGE_FTS_CREATE_SQL.trimIndent())
                    } catch (e: Exception) {
                        android.util.Log.e("DataSourceModule", "onOpen: message_fts table creation failed", e)
                    }
                }
            })
            .openHelperFactory(factory)
            .build()
}
