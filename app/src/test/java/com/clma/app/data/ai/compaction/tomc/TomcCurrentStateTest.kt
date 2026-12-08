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
    fun `Chinese numbered updates replay all keys and keep quoted separators literal`() {
        val sources = listOf(
            TomcAgentCompiler.Source("old", "assistant", "版本：1.2; DB = MariaDB"),
            TomcAgentCompiler.Source("new", "user", "更新如下\n1. 更正：版本 ＝ 1.3；db = PostgreSQL; 标签 = “甲；乙”; path = \"a;b\""),
        )
        val rows = TomcAgentCompiler.compile(sources, "当前版本和 db", 2_000).text
        assertTrue(rows.contains("[STATE source=new:L2] 版本 = 1.3"))
        assertTrue(rows.contains("[STATE source=new:L2] db = PostgreSQL"))
        assertTrue(rows.contains("[STATE source=new:L2] 标签 = “甲；乙”"))
        assertTrue(rows.contains("[STATE source=new:L2] path = \"a;b\""))
        assertFalse(rows.contains("MariaDB"))
    }

    @Test
    fun `plain speaker dialogue comparisons and examples do not establish facts`() {
        val text = """
            + Alex: db = Postgres; region: CN
            Alex: looks good
            假如：
            - db = SQLite
            cache == disabled
            retries >= 9
            retries = = 10
            ---
            db: MySQL
            title: incident report
            ---
            ~~~text
            db = Redis
            ```
            db = MariaDB
            ~~~
            db = Test // example
        """.trimIndent()
        val rows = TomcAgentCompiler.compile(listOf(TomcAgentCompiler.Source("note", "user", text)), "current db", 2_000)
            .text.lineSequence().filter { it.startsWith("[STATE") }.toList()
        assertEquals(listOf("[STATE source=note:L1] db = Postgres", "[STATE source=note:L1] region = CN"), rows)
    }

    @Test
    fun `a mixed update flags only uncertain keys and an unnamed undo refers to the final same-line assignment`() {
        val initial = TomcAgentCompiler.Source("initial", "user", "db = PostgreSQL; region = CN")
        val update = TomcAgentCompiler.Source("update", "assistant", "Update: db = maybe SQLite; region = US; port = 443")
        val undo = TomcAgentCompiler.Source("undo", "user", "Scratch that.")
        val rows = TomcAgentCompiler.compile(listOf(initial, update, undo), "current db region port", 2_000).text
        assertTrue(rows.contains("[STATE? source=initial:L1] db = PostgreSQL [possible change source=update:L1]"))
        assertTrue(rows.contains("[STATE source=update:L1] region = US"))
        assertTrue(rows.contains("[STATE? source=update:L1] port = 443 [possible change source=undo:L1]"))
    }

    @Test
    fun `a multi-key source line is superseded only after all its keys are replaced`() {
        val state = TomcCurrentState()
        val initial = TomcAgentCompiler.Source("initial", "user", "a=1; b=2")
        val update = TomcAgentCompiler.Source("update", "user", "A=3\nB=4")
        state.append(initial, 1, initial.text, 0)
        state.append(update, 1, "A=3", 1)
        assertFalse(state.isSuperseded(0))
        state.append(update, 2, "B=4", 2)
        assertTrue(state.isSuperseded(0))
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
