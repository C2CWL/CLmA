package com.clma.app.data.ai

import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.ai.compaction.tomc.TomcConversationIndex
import com.clma.app.data.datastore.CompactionEngine
import com.clma.app.data.model.Conversation
import com.clma.app.data.model.ConversationCompaction
import com.clma.app.data.model.toMessageNode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.uuid.Uuid

class CompactionFidelityReplayTest {
    private fun id(n: Int): Uuid =
        Uuid.parse("00000000-0000-0000-0000-${n.toString().padStart(12, '0')}")

    private fun completed(alias: String, args: String, result: String): UIMessagePart.Tool =
        UIMessagePart.Tool(alias, alias, args, listOf(UIMessagePart.Text(result)))

    @Test
    fun `long Chinese conversation retains important tool records and pending tail across replay`() {
        val read = completed("read_catalog", """{"folder":"目录甲","limit":17}""", "目录甲返回校验码 AB-116")
        val check = completed("verify_copy", """{"record":"AB-116","expect":17}""", "AB-116 验证失败：实际条目为16")
        val planned = UIMessagePart.Tool("finalize_archive_pending", "finalize_archive", """{"record":"AB-116","dry_run":true}""")
        val latestRequest = UIMessage.user("请核对目录甲的 AB-116：核对 limit、expect、实际条目、失败缘由。未验证，不要宣告完成。")
            .copy(id = id(401))
        val latestReply = UIMessage.assistant("准备生成预览，不执行归档。").copy(id = id(402), parts = listOf(planned))
        val older = (1..75).map { n ->
            UIMessage.user("这是背景资料第${n}条。" + "这些历史细节和当前任务无关。".repeat(14)).copy(id = id(n))
        }
        val tools = UIMessage.assistant("").copy(id = id(301), parts = listOf(read, check))
        val messages = older + tools + latestRequest + latestReply
        val conversation = Conversation(
            assistantId = id(501),
            messageNodes = messages.map { message -> message.toMessageNode() },
        )
        val index = TomcConversationIndex()
        val budget = 3_200
        val source = messages.dropLast(2)
        val query = "read_catalog verify_copy 目录甲 AB-116 limit expect 校验码 验证失败 实际条目"
        index.compile(source.dropLast(1), query, budget)
        val first = index.compile(source, query, budget)
        val repeated = index.compile(source, query, budget)
        assertEquals(TomcConversationIndex().compile(source, query, budget), repeated)
        assertEquals(first, repeated)
        assertTrue(repeated.omitted > 0)
        listOf(read.input, check.input, "目录甲返回校验码 AB-116", "AB-116 验证失败：实际条目为16")
            .forEach { assertTrue("Missing: $it", repeated.text.contains(it)) }
        assertFalse(repeated.text.contains("归档已完成"))
        assertFalse(repeated.text.contains("finalize_archive_pending"))
        val sourceCount = source.size
        val compaction = ConversationCompaction(
            conversationId = conversation.id,
            summary = repeated.text,
            tailStartNodeId = conversation.messageNodes[sourceCount].id,
            sourceEndNodeId = conversation.messageNodes[sourceCount - 1].id,
            summaryModelId = id(0),
            isAuto = true,
            sourceTokenEstimate = budget,
            createdAt = Instant.EPOCH,
            sourcePrefixFingerprint = checkNotNull(
                ContextCompactionView.sourcePrefixFingerprint(conversation.messageNodes, sourceCount),
            ),
        )
        val request = ContextCompactionView.build(conversation, compaction).messages
        assertEquals(repeated.text, request.first().toText())
        assertEquals(3, request.size)
        val replayedPending = request.last().parts.single() as UIMessagePart.Tool
        assertEquals(planned, replayedPending)
        assertFalse(replayedPending.isExecuted)
        assertEquals(latestRequest, request[request.lastIndex - 1])
    }

    @Test
    fun `hybrid without evidence is model only and skip cards name no used engine`() {
        assertEquals(CompactionEngine.MODEL, completedCompactionEngine(CompactionEngine.HYBRID, false))
        assertEquals(CompactionEngine.HYBRID, completedCompactionEngine(CompactionEngine.HYBRID, true))
        assertEquals(CompactionEngine.LOCAL, completedCompactionEngine(CompactionEngine.LOCAL, false))
        fun skipped() = ContextCompactionPresentation.createSkippedTool(
            true, 1234, GenerationDiagnostics.CompactionReason.AFTER_TOOL_THRESHOLD,
            CompactionEngine.TOMC, CompactionOutcomeReason.NO_OLDER_RAW, id(1),
        )
        val card = skipped()
        val args = Json.parseToJsonElement(card.input).jsonObject
        assertEquals("skipped", args["status"]?.jsonPrimitive?.content)
        assertEquals("TOMC", args["configuredEngine"]?.jsonPrimitive?.content)
        assertEquals("NO_OLDER_RAW", args["outcomeReason"]?.jsonPrimitive?.content)
        assertFalse(args.containsKey("usedEngine"))
        assertEquals(card.toolCallId, skipped().toolCallId)
        assertTrue(ContextCompactionPresentation.isDisplayTool(card))
        assertFalse(ContextCompactionPresentation.hasBoundaryTool(UIMessage.assistant("").copy(parts = listOf(card))))
    }
}
