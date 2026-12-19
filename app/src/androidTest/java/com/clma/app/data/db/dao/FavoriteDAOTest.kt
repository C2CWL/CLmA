package com.clma.app.data.db.dao

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.clma.app.data.db.AppDatabase
import com.clma.app.data.db.entity.ConversationEntity
import com.clma.app.data.db.entity.FavoriteEntity
import com.clma.app.data.db.entity.MessageNodeEntity
import io.requery.android.database.sqlite.RequerySQLiteOpenHelperFactory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FavoriteDAOTest {
    @Test
    fun deleteSelectedIncludingMissingSourcesAcrossChunks() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java,
        ).openHelperFactory(RequerySQLiteOpenHelperFactory()).build()
        try {
            val dao = db.favoriteDao()
            db.conversationDao().insert(
                ConversationEntity("chat", "assistant", "Title", "[]", 0, 0, "[]", false)
            )
            db.messageNodeDao().insert(MessageNodeEntity("0", "chat", 0, "[]", 0))
            assertTrue(dao.nodeExists("chat", "0"))
            for (i in 0..1000) {
                dao.upsert(FavoriteEntity("id$i", "node", "node:chat:$i", "{}", "", null, 0, 0))
            }
            assertEquals("assistant", dao.owners(listOf("chat", "missing")).single().assistantId)
            val key = "node:chat:0"
            assertTrue(dao.take("stale", key) == null)
            val removed = checkNotNull(dao.take("id0", key))
            assertTrue(dao.take("id0", key) == null)
            assertTrue(dao.restore(removed.copy(id = "new")) != -1L)
            assertEquals(-1L, dao.restore(removed))
            assertEquals("new", dao.getByRefKey(key)?.id)
            dao.upsert(removed)
            db.conversationDao().deleteById("chat")
            assertFalse(dao.nodeExists("chat", "0"))
            assertTrue(dao.existsByRefKey("node:chat:0"))
            assertEquals(0, dao.deleteByIds(emptySet()))
            val selected = (0 until 1000).map { "id$it" }.toSet()
            assertEquals(1000, dao.deleteByIds(selected))
            assertEquals(0, dao.deleteByIds(selected))
            assertTrue(dao.existsByRefKey("node:chat:1000"))
        } finally {
            db.close()
        }
    }
}
