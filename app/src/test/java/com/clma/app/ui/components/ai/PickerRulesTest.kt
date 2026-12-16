package com.clma.app.ui.components.ai

import com.clma.app.utils.ChatAttachmentKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class PickerRulesTest {
    @Test
    fun sizeCeilingsAreInclusiveAndUnknownSizesPass() {
        for ((kind, limit) in listOf(ChatAttachmentKind.AUDIO to 20L, ChatAttachmentKind.VIDEO to 100L)) {
            val bytes = limit * 1024 * 1024
            assertFalse(exceedsAttachmentLimit(kind, null))
            assertFalse(exceedsAttachmentLimit(kind, bytes))
            assertTrue(exceedsAttachmentLimit(kind, bytes + 1))
        }
        assertFalse(exceedsAttachmentLimit(ChatAttachmentKind.IMAGE, Long.MAX_VALUE))
        assertFalse(exceedsAttachmentLimit(ChatAttachmentKind.DOCUMENT, Long.MAX_VALUE))
    }

    @Test
    fun togglePrunesMissingIdsAndPreservesOtherConfiguredServers() {
        val retained = Uuid.random()
        val target = Uuid.random()
        val configured = setOf(retained, target)
        val stale = Uuid.random()
        assertEquals(configured, updatedMcpIds(setOf(stale, retained), target, true, configured))
        assertEquals(setOf(retained), updatedMcpIds(configured + stale, target, false, configured))
    }
}
