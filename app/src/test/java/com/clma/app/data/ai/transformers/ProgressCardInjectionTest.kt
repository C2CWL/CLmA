package com.clma.app.data.ai.transformers

import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressCardInjectionTest {
    @Test
    fun `progress card is appended after history so an update cannot split the prefix`() {
        val history = listOf(
            UIMessage.user("earlier question"),
            UIMessage.assistant("earlier answer"),
        )
        val card = "【会话进度卡片】\n目标：查缓存"
        val injected = injectProgressCard(history, card)

        assertEquals(3, injected.size)
        assertEquals(history, injected.take(2))
        val tail = injected.last()
        assertEquals(MessageRole.USER, tail.role)
        assertTrue(tail.isSynthetic)
        assertEquals(card, tail.toText())
    }

    @Test
    fun `blank progress card leaves the request unchanged`() {
        val history = listOf(UIMessage.user("question"))
        assertEquals(history, injectProgressCard(history, "   "))
    }
}
