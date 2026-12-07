package com.clma.app.data.db

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.clma.app.data.db.entity.ConversationEntity
import com.clma.app.data.db.entity.MessageNodeEntity
import com.clma.app.data.db.fts.MessageFtsManager
import com.clma.app.data.sync.DatabaseBackup
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files

/**
 * Exercises the real Room factory, Android Keystore, bundled Jieba, WAL migration and portable
 * export on synthetic chat data only.
 */
@RunWith(AndroidJUnit4::class)
class LocalDatabasePrivacyContractTest {
    @Test fun encryptedMigrationPreservesCommittedWalAndDifferentInstallRestore() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val root = Files.createTempDirectory(app.cacheDir.toPath(), "encrypted-chat-fixture-").toFile()
        fun install(dir: File) = object : ContextWrapper(app) {
            override fun getApplicationContext() = this
            override fun getDatabasePath(name: String) =
                if (File(name).isAbsolute) File(name) else File(dir, "db/$name").apply { parentFile!!.mkdirs() }
            override fun getFilesDir() = File(dir, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(dir, "no_backup").apply { mkdirs() }
        }
        val first = install(File(root, "device-a"))
        val second = install(File(root, "device-b"))
        val name = SQLiteConfiguration.DATABASE_NAME
        val legacy = first.getDatabasePath(name)
        val sourceWal = File(legacy.path + "-wal")
        val committedCopy = File(root, "committed-wal-copy")
        val mainCopy = File(root, "precheckpoint-main-copy")
        val portable = File(root, "portable-snapshot")
        val fixture = "从北京到南京"
        try {
            AppDatabaseFactory.create(first).withOpen { old ->
                val db = old.openHelper.writableDatabase
                db.execSQL("CREATE TABLE privacy_probe (message TEXT)")
                DatabaseBackup.checkpoint(db)
                db.query("PRAGMA wal_autocheckpoint=0").use { assertTrue(it.moveToFirst()) }
                db.execSQL("INSERT INTO privacy_probe VALUES (?)", arrayOf(fixture))
                db.execSQL(
                    "INSERT INTO message_fts(text,node_id,message_id,conversation_id,title,update_at) VALUES (?,?,?,?,?,?)",
                    arrayOf(fixture, "fixture-node", "fixture-message", "fixture-conversation", "fixture-title", "2"),
                )
                assertTrue(sourceWal.length() > 32)
                sourceWal.copyTo(committedCopy)
                legacy.copyTo(mainCopy)
            }
            mainCopy.copyTo(legacy, overwrite = true)
            committedCopy.copyTo(sourceWal, overwrite = true)
            assertTrue(ChatCipherDatabase.legacyPlaintext(legacy))

            AppDatabaseFactory.createLive(first).withOpen { encrypted ->
                val db = encrypted.openHelper.writableDatabase
                db.query("SELECT message FROM privacy_probe").use {
                    assertTrue(it.moveToFirst())
                    assertEquals(fixture, it.getString(0))
                }
                assertTrue(MessageFtsManager(encrypted).search("北京").any { it.nodeId == "fixture-node" })
                assertFalse(ChatCipherDatabase.legacyPlaintext(legacy))
                assertFalse(legacy.readBytes().toString(Charsets.UTF_8).contains(fixture))
                ChatDatabaseProtection.exportPortable(first, portable)
                assertTrue(ChatCipherDatabase.legacyPlaintext(portable))
                // Requery staging and SQLCipher live search use separate Simple instances.
                // Exercise both while the encrypted Room connection remains open.
                AppDatabaseFactory.create(first, portable.absolutePath).withOpen { plain ->
                    assertTrue(MessageFtsManager(plain).search("北京").any { it.nodeId == "fixture-node" })
                    assertTrue(MessageFtsManager(encrypted).search("南京").any { it.nodeId == "fixture-node" })
                    assertTrue(MessageFtsManager(plain).search("南京").any { it.nodeId == "fixture-node" })
                }
            }
            val wrongKey = ChatDatabaseKey.load(second, allowCreate = true)
            val rightKey = ChatDatabaseKey.load(first, allowCreate = false)
            assertFalse(rightKey.contentEquals(wrongKey))
            rightKey.fill(0)
            val wrong = AppDatabaseFactory.create(first, name, ChatCipherDatabase.factory(
                wrongKey, EncryptedChatTokenizer.hook(first),
            ))
            wrongKey.fill(0)
            val encryptedBytes = legacy.readBytes()
            try {
                val opened = runCatching { wrong.openHelper.writableDatabase }.isSuccess
                assertFalse("Wrong device key must not open the original", opened)
            } finally {
                wrong.close()
            }
            assertArrayEquals(encryptedBytes, legacy.readBytes())

            val receivingFile = second.getDatabasePath(name)
            portable.copyTo(receivingFile)
            ChatDatabaseProtection.protectPreparedRestore(second, receivingFile)
            assertFalse(ChatCipherDatabase.legacyPlaintext(receivingFile))
            AppDatabaseFactory.createLive(second).withOpen { received ->
                assertTrue(MessageFtsManager(received).search("南京").any { it.nodeId == "fixture-node" })
                received.openHelper.readableDatabase.query("SELECT message FROM privacy_probe").use {
                    assertTrue(it.moveToFirst())
                    assertEquals(fixture, it.getString(0))
                }
            }
            AppDatabaseFactory.createLive(first).withOpen { reopened ->
                assertTrue(MessageFtsManager(reopened).search("北京").any { it.nodeId == "fixture-node" })
            }
        } finally {
            root.deleteRecursively()
        }
        Unit
    }

    @Test fun portableSnapshotPreservesSearchBranchesAndAttachmentReferences() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val isolated = Files.createTempDirectory(app.cacheDir.toPath(), "db-contract-").toFile()
        val context = object : ContextWrapper(app) {
            override fun getDatabasePath(name: String): File =
                if (File(name).isAbsolute) File(name) else File(isolated, name)

            override fun getFilesDir(): File = File(isolated, "files").apply { mkdirs() }
        }
        val portableSnapshot = File(isolated, "portable.db")
        val database = AppDatabaseFactory.create(context)
        val conversation = ConversationEntity(
            id = "conversation", assistantId = "assistant", title = "北京旅行计划",
            nodes = "[]", createAt = 1, updateAt = 2, chatSuggestions = "[]", isPinned = false,
        )
        val messages = """[{"parts":[{"text":"原消息"}]},{"parts":[{"text":"北京旅行计划"},{"url":"file:///upload/fixture.png"},{"toolCallId":"same-tool-id"}]}]"""
        val node = MessageNodeEntity(
            id = "node", conversationId = conversation.id, nodeIndex = 0,
            messages = messages, selectIndex = 1,
        )
        try {
            database.conversationDao().insert(conversation)
            database.messageNodeDao().insert(node)
            database.openHelper.writableDatabase.execSQL(
                "INSERT INTO message_fts(text,node_id,message_id,conversation_id,title,update_at) VALUES (?,?,?,?,?,?)",
                arrayOf("北京旅行计划", node.id, "message", conversation.id, conversation.title, "2"),
            )
            assertTrue(MessageFtsManager(database).search("北京").any { it.nodeId == node.id })
            DatabaseBackup.createSnapshot(database.openHelper.writableDatabase, portableSnapshot)
        } finally {
            database.close()
        }
        try {
            DatabaseBackup.normalize(context, portableSnapshot)
            assertTrue(portableSnapshot.inputStream().use { stream ->
                stream.readNBytes(16).contentEquals("SQLite format 3\u0000".encodeToByteArray())
            })
            val restored = AppDatabaseFactory.create(context, portableSnapshot.absolutePath)
            try {
                assertEquals(conversation, restored.conversationDao().getConversationById(conversation.id))
                val restoredNode = restored.messageNodeDao().getNodesOfConversation(conversation.id).single()
                assertEquals(node.selectIndex, restoredNode.selectIndex)
                assertArrayEquals(messages.encodeToByteArray(), restoredNode.messages.encodeToByteArray())
                assertTrue(restored.messageNodeDao().hasFileReference("file:///upload/fixture.png"))
                assertTrue(MessageFtsManager(restored).search("北京").any { it.nodeId == node.id })
            } finally {
                restored.close()
            }
        } finally {
            isolated.deleteRecursively()
        }
        Unit
    }
}

private inline fun <T> AppDatabase.withOpen(block: (AppDatabase) -> T): T =
    try { block(this) } finally { close() }
