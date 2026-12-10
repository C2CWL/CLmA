package com.clma.app.data.ai

import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.ai.util.RequestTooLargeException
import com.clma.app.data.ai.compaction.tomc.TomcConversationIndex
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FastCompactionTest {
    @Test
    fun `a fitting prefix makes one request without indexing originals`() = runTest {
        val budget = ContextCompactionPlanner.summaryRequestBudget(null, 1_000, "Summary")
        var requests = 0
        val result = ContextCompactionPlanner.summarizeFast(
            budget = budget,
            previewSources = sequenceOf("[USER]: Keep /workspace/notes.md", "[ASSISTANT]: CI is pending"),
            selectEvidence = { error("A fitting prefix needs no evidence selection") },
            renderPrompt = { source, output -> "Summary ($output tokens)\n$source" },
        ) { request ->
            requests++
            assertFalse(request.selectedEvidence)
            assertEquals(1_000, request.outputTokens)
            assertTrue(request.prompt.contains("Keep /workspace/notes.md\n\n[ASSISTANT]: CI is pending"))
            assertEquals(request.outputTokens, budget.maxOutputFor(request.prompt))
            "Summary text"
        }
        assertEquals("Summary text", result)
        assertEquals(1, requests)
    }

    @Test
    fun `an oversized history uses one source-linked request with key facts from originals`() = runTest {
        val sha = "6d1e2567fc0dda40cf1c0edac4e50a86608ac912"
        val path = "/workspace/CLmA/ChatService.kt"
        val outcome = "校验失败：AB-116 实际条目为16"
        val tool = UIMessagePart.Tool(
            "call-116", "verify_copy", """{"record":"AB-116","expect":17}""",
            listOf(UIMessagePart.Text(outcome)),
        )
        val prefix = listOf(UIMessage.user("必须保留修复路径 $path 和基线 $sha")) +
            (1..30).map { UIMessage.user("背景资料第${it}项：" + "这段和当前任务无关。".repeat(100)) } +
            UIMessage.assistant("").copy(parts = listOf(tool))
        val budget = ContextCompactionPlanner.summaryRequestBudget(null, 1_000, "Summary")
        var selections = 0
        var requests = 0
        ContextCompactionPlanner.summarizeFast(
            budget = budget,
            previewSources = prefix.asSequence().map { ContextCompactionPlanner.mapSourceText(it) },
            selectEvidence = { limit ->
                selections++
                TomcConversationIndex().compile(prefix, "$path $sha verify_copy AB-116 校验失败", limit).text
            },
            renderPrompt = { source, output -> "Summary ($output tokens)\n$source" },
        ) { request ->
            requests++
            assertTrue(request.selectedEvidence)
            listOf("[source=", path, sha, "verify_copy", tool.input, outcome).forEach {
                assertTrue("Missing source evidence: $it", request.prompt.contains(it))
            }
            assertEquals(request.outputTokens, budget.maxOutputFor(request.prompt))
            "Summary text"
        }
        assertEquals(1, selections)
        assertEquals(1, requests)
    }

    @Test
    fun `a prompt that exceeds the full window is never submitted`() = runTest {
        val budget = ContextCompactionPlanner.summaryRequestBudget(4_096, 1_000, "Summary")
        val source = "文".repeat(2_000)
        var requests = 0
        val failure = runCatching {
            ContextCompactionPlanner.summarizeFast(
                budget = budget,
                previewSources = sequenceOf(source),
                selectEvidence = { source },
                renderPrompt = { text, _ -> "$text\n$text" },
            ) {
                requests++
                "Unexpected summary"
            }
        }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertEquals(0, requests)
    }

    @Test
    fun `provider context rejection does not retry or switch modes`() = runTest {
        val refusal = RequestTooLargeException("Provider context limit")
        val budget = ContextCompactionPlanner.summaryRequestBudget(null, 1_000, "Summary")
        var requests = 0
        val failure = runCatching {
            ContextCompactionPlanner.summarizeFast(
                budget = budget,
                previewSources = sequenceOf("Earlier task"),
                selectEvidence = { error("No fallback is allowed after sending a request") },
                renderPrompt = { source, _ -> source },
            ) {
                requests++
                throw refusal
            }
        }.exceptionOrNull()
        assertSame(refusal, failure)
        assertEquals(1, requests)
    }
}
