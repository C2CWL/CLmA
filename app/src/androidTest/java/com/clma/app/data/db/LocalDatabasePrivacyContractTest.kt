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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files

/**
 * Real SQLite/Jieba regression fixture for a future encrypted engine. This deliberately
 * runs the production factory and portable backup reader; it makes no encryption claim.
 */
@RunWith(AndroidJUnit4::class)
class LocalDatabasePrivacyContractTest {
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
