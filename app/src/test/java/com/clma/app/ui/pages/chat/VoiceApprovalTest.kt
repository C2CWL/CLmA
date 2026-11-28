package com.clma.app.ui.pages.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceApprovalTest {
    @Test fun `matches the full localized decision with ASR punctuation`() {
        assertEquals(VoiceApproval.Approve, parseVoiceApproval(" APPROVE ONCE. ", "Approve once", "Deny request"))
        assertEquals(VoiceApproval.Deny, parseVoiceApproval("拒绝请求。", "仅批准这一次", "拒绝请求"))
    }

    @Test fun `ignores fragments and decisions embedded in a sentence`() {
        listOf("approve", "do not approve once", "approve once or deny request", "yes", "").forEach {
            assertNull(parseVoiceApproval(it, "Approve once", "Deny request"))
        }
    }
}
