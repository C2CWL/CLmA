package com.clma.app.data.repository

import com.clma.app.data.db.entity.MessageNodeEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageNodeDiffTest {
    private fun entity(id: String, index: Int, messages: String, select: Int = 0) =
        MessageNodeEntity(id, "conversation", index, messages, select)

    @Test
    fun `unchanged history is not rewritten`() {
        val history = (0 until 300).map { entity("n$it", it, "[\"m$it\"]") }
        val last = entity("last", 300, "[\"streaming\"]")
        val desired = history + last
        val diff = diffMessageNodes(history + entity("last", 300, "[\"old\"]"), desired)
        assertEquals(listOf(last), diff.changed)
        assertTrue(diff.removedIds.isEmpty())
    }

    @Test
    fun `new, reordered and removed nodes are all handled`() {
        val stored = listOf(
            entity("a", 0, "[\"a\"]"),
            entity("b", 1, "[\"b\"]"),
            entity("gone", 2, "[\"gone\"]"),
        )
        val desired = listOf(
            entity("b", 0, "[\"b\"]"),
            entity("a", 1, "[\"a\"]"),
        )
        val diff = diffMessageNodes(stored, desired)
        assertEquals(desired, diff.changed)
        assertEquals(setOf("gone"), diff.removedIds)
    }

    @Test
    fun `no-op snapshots produce no writes`() {
        val nodes = listOf(entity("a", 0, "[\"a\"]"))
        val diff = diffMessageNodes(nodes, nodes)
        assertTrue(diff.changed.isEmpty())
        assertTrue(diff.removedIds.isEmpty())
        assertTrue(diffMessageNodes(emptyList(), emptyList()).changed.isEmpty())
    }
}
