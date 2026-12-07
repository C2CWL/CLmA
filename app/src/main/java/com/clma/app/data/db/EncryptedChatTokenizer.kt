package com.clma.app.data.db

import android.content.Context
import androidx.annotation.Keep
import com.clma.app.data.db.fts.SimpleDictManager
import net.zetetic.database.sqlcipher.SQLiteConnection
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook
import android.database.sqlite.SQLiteException
import java.io.File

/** Registers the bundled tokenizer after keying on every SQLCipher connection. */
@Keep
internal object EncryptedChatTokenizer {
    private var dictionary: String? = null

    @Synchronized
    fun hook(context: Context): SQLiteDatabaseHook {
        val dict = dictionary ?: run {
            System.loadLibrary("sqlcipher")
            System.loadLibrary("clma_chat_tokenizer")
            val library = File(context.applicationInfo.nativeLibraryDir, "libsimple.so").canonicalFile
            check(library.isFile && nativeInstall(library.absolutePath)) {
                "Could not register the bundled chat tokenizer"
            }
            SimpleDictManager.extractDict(context).canonicalPath.also { dictionary = it }
        }
        return object : SQLiteDatabaseHook {
            override fun preKey(connection: SQLiteConnection) = Unit
            override fun postKey(connection: SQLiteConnection) {
                if (connection.executeForLong("SELECT clma_install_chat_tokenizer()", null, null) != 1L) {
                    throw SQLiteException("Could not initialize the chat tokenizer")
                }
                val configured = connection.executeForString("SELECT jieba_dict(?)", arrayOf(dict), null)
                if (configured?.trimEnd('/') != dict.trimEnd('/')) {
                    throw SQLiteException("Could not load the chat search dictionary")
                }
            }
        }
    }

    private external fun nativeInstall(installedPath: String): Boolean
}
