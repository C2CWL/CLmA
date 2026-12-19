package com.clma.app.data.retrieval

import com.clma.app.data.ai.compaction.tomc.TomcBm25
import com.clma.app.data.ai.compaction.tomc.TomcTokenizer
import com.clma.app.data.memory.ColdMemoryLexicalSearch
import com.clma.app.data.memory.ColdMemoryLexicalSearch.Document
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class RetrievalTest {
    private val native = java.lang.Boolean.getBoolean("clma.testRustRetrieval")

    @Test
    fun coldMemoryMatchesReferenceAcrossReplacementsAndRemoval() {
        val session = ColdMemoryLexicalSearch.Session()
        val reference = ColdMemoryLexicalSearch.Session(useNative = false)
        val first = Document("a-配置.md", "Test_id かな 한글 中文\n".repeat(600))
        val second = Document("b_notes.md", "ABC 㐀 是的 ｱｲ 😀\n".repeat(700))
        val changed = first.copy(text = first.text.replace("中文", "替换"))
        for (docs in listOf(listOf(first, second), listOf(changed, second), listOf(second), emptyList())) {
            for (q in listOf("中文 替换", "配置 notes", "test_ID かな 한글 㐀 ｱｲ", "😀", "missing")) {
                assertEquals(reference.search(docs, q, 8), session.search(docs, q, 8))
            }
        }
    }

    @Test
    fun realBridgeScoresBothModesAndDefersUnicodeWords() {
        assumeTrue(native)
        assertTrue(Retrieval.eligible(8192L))
        val cold = checkNotNull(Retrieval.scores(arrayOf("中文", "abc"), listOf("中文"), arrayOf("", "中文")))
        assertTrue(cold[1] > cold[0] && cold[0] > 0.0)
        val texts = listOf("是的 the Foo_bar 123 😀", "中文 㐀 common", "中文 common", "", "FOO".repeat(10))
        val query = TomcTokenizer.tokens("中文 是的 foo foo common 123 㐀")
        val reference = TomcBm25(texts.map(TomcTokenizer::tokens))
        val actual = checkNotNull(TomcTokenizer.nativeScores(texts, query))
        texts.indices.forEach { assertEquals(reference.score(query, it), actual[it], 1e-12) }
        assertNull(TomcTokenizer.nativeScores(listOf("café"), query))
        assertNotNull(TomcTokenizer.nativeScores(List(1024) { "hello" }, query))
    }

    @Test
    fun longConversationKeepsTieOrderAndUnsupportedTextFallsBack() {
        val query = TomcTokenizer.tokens("中文 alpha 是的 alpha")
        val texts = List(200) { if (it % 3 == 0) "是的 中文 alpha ".repeat(8) else "beta 你好 ".repeat(8) }
        for (batch in listOf(texts, texts + "café")) {
            val expected = TomcBm25(batch.map(TomcTokenizer::tokens)).rankScored(query)
            val actual = TomcBm25.rankTexts(batch, query)
            assertEquals(expected.map { it.first }, actual.map { it.first })
            expected.indices.forEach { assertEquals(expected[it].second, actual[it].second, 1e-10) }
        }
    }

    @Test
    fun reportHostMedianForEquivalentLongQueries() {
        assumeTrue(native)
        val docs = List(24) { Document("$it.md", "测试 中文 加载 hello $it\n".repeat(300)) }
        val reference = ColdMemoryLexicalSearch.Session(useNative = false)
        val rust = ColdMemoryLexicalSearch.Session()
        val query = "测试 中文 17"
        val expected = reference.search(docs, query, 8)
        fun median(session: ColdMemoryLexicalSearch.Session): Long {
            repeat(3) { assertEquals(expected, session.search(docs, query, 8)) }
            return List(7) {
                kotlin.system.measureNanoTime { assertEquals(expected, session.search(docs, query, 8)) }
            }.sorted()[3]
        }
        println("Retrieval host median ns: kotlin=${median(reference)} rust=${median(rust)}")
    }
}
