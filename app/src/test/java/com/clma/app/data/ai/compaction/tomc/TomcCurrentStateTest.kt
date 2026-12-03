package com.clma.app.data.ai.compaction.tomc

import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TomcCurrentStateTest {
    @Test
    fun `latest explicit assignment replaces the previous value and keeps its source`() {
        val old = TomcAgentCompiler.Source("old", "user", "version = 1.2\nregion = CN")
        val next = TomcAgentCompiler.Source("next", "assistant", "Following the update\nversion = 1.3")
        val result = TomcAgentCompiler.compile(listOf(old, next), "current version", 1_000)
        assertTrue(result.text.contains("[STATE source=next:L2] version = 1.3"))
        assertTrue(result.text.contains("[STATE source=old:L2] region = CN"))
        assertFalse(result.text.contains("version = 1.2"))
    }

    @Test
    fun `later uncertain change carries both sources until an assignment resolves it`() {
        val sources = listOf(
            TomcAgentCompiler.Source("initial", "user", "版本：1.2"),
            TomcAgentCompiler.Source("observed", "assistant", "版本可能已切换，值还没有确认"),
        )
        val index = TomcAgentCompiler.Index()
        sources.forEach(index::append)
        val uncertain = index.compile("当前版本", 1_000).text
        assertTrue(uncertain.contains("[STATE? source=initial:L1] 版本 = 1.2"))
        assertTrue(uncertain.contains("[possible change source=observed:L1] 版本可能已切换"))
        index.append(TomcAgentCompiler.Source("confirmed", "user", "更正：版本 ＝ 1.3"))
        val resolved = index.compile("当前版本", 1_000).text
        assertTrue(resolved.contains("[STATE source=confirmed:L1] 版本 = 1.3"))
        assertFalse(resolved.contains("[STATE?"))
    }

    @Test
    fun `a value named in a change and an unnamed undo retain their own evidence`() {
        val sources = listOf(
            TomcAgentCompiler.Source("first", "user", "backend = Flask\nversion = 1.2"),
            TomcAgentCompiler.Source("example", "assistant", "For example, backend = Django"),
            TomcAgentCompiler.Source("switch", "assistant", "We no longer use Flask."),
            TomcAgentCompiler.Source("undo", "user", "Scratch that."),
        )
        val card = TomcAgentCompiler.compile(sources, "backend and version", 1_000).text
        assertTrue(card.contains("[STATE? source=first:L1] backend = Flask [possible change source=switch:L1]"))
        assertTrue(card.contains("[STATE? source=first:L2] version = 1.2 [possible change source=undo:L1]"))
        assertFalse(card.lineSequence().any { it.startsWith("[STATE") && "Django" in it })
    }

    @Test
    fun `an unnamed change marks the queried key without inventing its new value`() {
        val index = TomcAgentCompiler.Index()
        index.append(TomcAgentCompiler.Source("initial", "user", "backend = Flask\nregion = CN"))
        index.append(TomcAgentCompiler.Source("switch", "assistant", "We moved to FastAPI"))
        val card = index.compile("Which backend?", 1_000).text
        assertTrue(card.contains("[STATE? source=initial:L1] backend = Flask [possible change source=switch:L1]"))
        assertTrue(card.contains("[STATE source=initial:L2] region = CN"))
        assertFalse(card.contains("backend = FastAPI"))
    }

    @Test
    fun `append compiles a full card and edits rebuild the local index`() {
        val index = TomcConversationIndex()
        val first = UIMessage.user("version = 1.2\nregion = CN")
        val code = UIMessage.assistant("```\nregion = US\n```")
        val tool = UIMessage.assistant("").copy(parts = listOf(
            UIMessagePart.Tool(
                toolCallId = "call",
                toolName = "read_log",
                input = "{}",
                output = listOf(UIMessagePart.Text("version = 9.9")),
            ),
        ))
        val initial = listOf(first, code, tool)
        val before = index.compile(initial, "version", 1_200)
        assertTrue(before.text.contains("[STATE source=${first.id}:L2] version = 1.2"))
        assertFalse(before.text.lineSequence().any { it.startsWith("[STATE") && "9.9" in it })
        assertFalse(before.text.lineSequence().any { it.startsWith("[STATE") && "US" in it })
        val appended = initial + UIMessage.user("version = 1.3")
        val full = index.compile(appended, "version", 1_200)
        assertTrue(full.text.lineSequence().any { it.startsWith("[STATE") && "1.3" in it })
        assertTrue(full.text.lineSequence().any { it.startsWith("[STATE") && "region = CN" in it })
        assertEquals(TomcConversationIndex().compile(appended, "version", 1_200), full)

        val edited = listOf(first.copy(parts = listOf(UIMessagePart.Text("region = FR")))) + appended.drop(1)
        val rebuilt = index.compile(edited, "region", 1_200)
        assertTrue(rebuilt.text.contains("region = FR"))
        assertFalse(rebuilt.text.contains("region = CN"))
        assertEquals(TomcConversationIndex().compile(edited, "region", 1_200), rebuilt)
    }
}
