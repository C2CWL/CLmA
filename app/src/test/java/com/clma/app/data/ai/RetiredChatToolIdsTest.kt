package com.clma.app.data.ai

import com.clma.app.data.ai.tools.RetiredChatToolIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetiredChatToolIdsTest {
    @Test
    fun preservesHistoricalWireNamesAndExactConfirmationMatching() {
        assertEquals("bot_working_folder", RetiredChatToolIds.WORKING_FOLDER)
        assertTrue(RetiredChatToolIds.requiresHistoricalConfirmation("bot_batch"))
        assertTrue(RetiredChatToolIds.requiresHistoricalConfirmation("bot_app_settings"))
        assertFalse(RetiredChatToolIds.requiresHistoricalConfirmation("bot_working_folder"))
        assertFalse(RetiredChatToolIds.requiresHistoricalConfirmation("workspace_read"))
        assertFalse(RetiredChatToolIds.requiresHistoricalConfirmation("bot_batch_log"))
    }
}
