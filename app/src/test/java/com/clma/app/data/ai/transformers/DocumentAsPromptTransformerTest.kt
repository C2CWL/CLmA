package com.clma.app.data.ai.transformers

import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.ai.ContextBudgetPlanner
import com.clma.app.data.ai.DocumentTokenEstimates
import com.clma.app.data.ai.document.DocumentInlineBudget
import com.clma.app.data.ai.document.DocumentInlineNotices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Coverage for [DocumentAsPromptTransformer.resolveWorkspacePathForFile] — the pure,
 * android.net.Uri-free part of the path-advertising gate shared by Document and Image parts
 * (issue #37, second bullet: generated images should be advertised the same way uploaded
 * documents are, but only for files that really live under filesDir/upload).
 *
 * Note: the android.net.Uri parsing step (`String.toUri()`) that sits in front of this
 * function is NOT covered here. The :app module's JVM unit tests run against the unmocked
 * Android stub jar (no Robolectric, no `unitTests.isReturnDefaultValues`), so
 * `android.net.Uri.parse` throws and is swallowed by the surrounding `runCatching`, making
 * `data:`/`http(s)` vs. `file:` URLs indistinguishable in this test environment (see the same
 * caveat in DownloadToolTest.kt). That parsing step is exercised implicitly by production use;
 * this test covers the part that is actually testable in isolation: given a real local file,
 * is it inside the upload folder, and if so what workspace path is advertised.
 */
class DocumentAsPromptTransformerTest {

    @Test
    fun `file inside the upload folder resolves to its workspace path`() {
        val file = File(File("/data/user/0/pkg/files/upload"), "abc.png")
        val path = DocumentAsPromptTransformer.resolveWorkspacePathForFile(file)
        assertEquals("/upload/abc.png", path)
    }

    @Test
    fun `file outside the upload folder resolves to null`() {
        val file = File(File("/data/user/0/pkg/files/other"), "abc.png")
        val path = DocumentAsPromptTransformer.resolveWorkspacePathForFile(file)
        assertNull(path)
    }

    @Test
    fun `file with no parent resolves to null`() {
        val file = File("abc.png")
        val path = DocumentAsPromptTransformer.resolveWorkspacePathForFile(file)
        assertNull(path)
    }

    // ---- inline budget (inlineDocuments, fed by fake loaders) ----

    @get:Rule
    val tmp = TemporaryFolder()

    @Before
    fun resetGlobals() {
        DocumentInlineNotices.clear()
        DocumentTokenEstimates.clear()
    }

    private fun doc(url: String, name: String = "a.txt") = UIMessagePart.Document(url = url, fileName = name)

    private fun user(vararg parts: UIMessagePart) = UIMessage(role = MessageRole.USER, parts = parts.toList())

    private fun loader(texts: Map<String, String>) = { document: UIMessagePart.Document ->
        DocumentAsPromptTransformer.LoadedDocument(
            text = texts.getValue(document.url),
            workspacePath = "/upload/${document.fileName}",
        ) { "/upload/.extracted/${document.fileName}.1-2.txt" }
    }

    private fun promptOf(message: UIMessage): String = (message.parts.first() as UIMessagePart.Text).text

    @Test
    fun `small document is inlined whole and unchanged`() {
        val messages = listOf(user(UIMessagePart.Text("看看"), doc("u1")))
        val result = DocumentAsPromptTransformer.inlineDocuments(
            messages, contextLength = 1_000_000, maxOutputTokens = null, load = loader(mapOf("u1" to "hello")),
        )
        assertEquals(
            "<UploadFile name=\"a.txt\" path=\"/upload/a.txt\">\n" +
                "path: /upload/a.txt\n" +
                "Read more on demand with read_attachment(path=\"/upload/a.txt\") or workspace_read_file offset/limit. " +
                "Do not assume this message contains the whole file.\n" +
                "```\nhello\n```\n</UploadFile>",
            promptOf(result[0]),
        )
        // The original parts (text + document) are kept after the inlined prompt.
        assertEquals(3, result[0].parts.size)
        assertFalse(DocumentInlineNotices.hasPending())
        assertEquals(2L, DocumentTokenEstimates.get("u1")) // "hello" = 5 ASCII chars = 2 tokens
    }

    @Test
    fun `large document is cut to the preview cap with a notice and the user is told`() {
        // The inline preview is capped at 8000 characters so a huge document never fills
        // the request window and triggers compaction.
        val messages = listOf(user(UIMessagePart.Text("看看"), doc("u1")))
        val result = DocumentAsPromptTransformer.inlineDocuments(
            messages, contextLength = 20_000, maxOutputTokens = 2_000,
            load = loader(mapOf("u1" to "文".repeat(50_000))),
        )
        val prompt = promptOf(result[0])
        assertTrue(prompt.contains("文".repeat(8_000) + "\n```"))
        assertFalse(prompt.contains("文".repeat(8_001)))
        assertTrue(prompt.contains("path: /upload/a.txt"))
        assertTrue(prompt.contains("read_attachment(path=\"/upload/a.txt\")"))
        assertTrue(prompt.contains("[DOCUMENT TRUNCATED]"))
        assertTrue(prompt.contains("8000 of 50000 characters (about 16%)"))
        assertTrue(prompt.contains("/upload/.extracted/a.txt.1-2.txt"))
        assertTrue(prompt.endsWith("</UploadFile>"))
        assertTrue(DocumentTokenEstimates.get("u1")!! < 16_200L)

        val notices = DocumentInlineNotices.takeFor(listOf("u1"))
        assertEquals(listOf(DocumentInlineNotices.Notice("u1", "a.txt", 16)), notices)
        // Announced once only.
        DocumentAsPromptTransformer.inlineDocuments(
            messages, 20_000, 2_000, loader(mapOf("u1" to "文".repeat(50_000))),
        )
        assertTrue(DocumentInlineNotices.takeFor(listOf("u1")).isEmpty())
    }

    @Test
    fun `newest document wins the budget over an older one`() {
        // (30_000 - 2_000) * 90% = 25_200, two empty user messages = 16 -> 25_184 available.
        val messages = listOf(
            user(doc("old", "old.txt")),
            user(doc("new", "new.txt")),
        )
        val result = DocumentAsPromptTransformer.inlineDocuments(
            messages, contextLength = 30_000, maxOutputTokens = 2_000,
            load = loader(mapOf("old" to "旧".repeat(15_000), "new" to "新".repeat(15_000))),
        )
        // Both exceed the inline preview; the newer one still gets the preview, not the whole file.
        assertTrue(promptOf(result[1]).contains("[DOCUMENT TRUNCATED]"))
        assertTrue(promptOf(result[1]).contains("新".repeat(DocumentAsPromptTransformer.INLINE_PREVIEW_CHARS)))
        assertFalse(promptOf(result[1]).contains("新".repeat(DocumentAsPromptTransformer.INLINE_PREVIEW_CHARS + 1)))
        assertTrue(promptOf(result[1]).contains("path: /upload/new.txt"))
        assertTrue(promptOf(result[0]).contains("[DOCUMENT TRUNCATED]"))
        assertTrue(promptOf(result[0]).contains("path: /upload/old.txt"))
    }

    @Test
    fun `unknown context window uses the 128k default`() {
        // Default budget: (128_000 - 16_000) * 90% = 100_800 minus 8 for the message.
        val preview = DocumentAsPromptTransformer.inlineDocuments(
            listOf(user(doc("u1"))), contextLength = null, maxOutputTokens = null,
            load = loader(mapOf("u1" to "字".repeat(90_000))),
        )
        assertTrue(promptOf(preview[0]).contains("[DOCUMENT TRUNCATED]"))
        assertTrue(promptOf(preview[0]).contains("path: /upload/a.txt"))
        assertTrue(promptOf(preview[0]).contains("字".repeat(DocumentAsPromptTransformer.INLINE_PREVIEW_CHARS)))
        assertFalse(promptOf(preview[0]).contains("字".repeat(DocumentAsPromptTransformer.INLINE_PREVIEW_CHARS + 1)))
    }

    @Test
    fun `messages without documents are returned untouched`() {
        val messages = listOf(user(UIMessagePart.Text("hi")))
        val result = DocumentAsPromptTransformer.inlineDocuments(messages, 1_000, null, loader(emptyMap()))
        assertEquals(messages, result)
    }

    @Test
    fun `complete plain text is not copied just to be inlined`() {
        val upload = tmp.newFolder("upload")
        val source = File(upload, "big.txt").also { it.writeText("line\n".repeat(10)) }
        val loaded = DocumentAsPromptTransformer.loadDocumentFile(source, "big.txt", "text/plain")
        assertEquals("line\n".repeat(10), loaded.text)
        assertEquals("/upload/big.txt", loaded.workspacePath)
        assertEquals("/upload/big.txt", loaded.fullTextPath())
        assertFalse(File(upload, ".extracted").exists())
    }

    @Test
    fun `large plain text upload is read only up to the cap and measured exactly`() {
        val upload = tmp.newFolder("upload")
        val text = "row of a large log file\n".repeat(20_000)
        val source = File(upload, "huge.log.txt").apply { writeText(text) }
        val loaded = DocumentAsPromptTransformer.loadDocumentFile(
            source, "huge.log.txt", "text/plain", maxChars = 5_000, inlineLimitKiB = 1_024,
        )
        assertEquals(text.substring(0, 5_000), loaded.text)
        assertEquals(text.length, loaded.totalChars)
        assertEquals(DocumentInlineBudget.estimateTokens(text), loaded.totalTokens)
        assertEquals(DocumentInlineBudget.lineCount(text), loaded.totalLines)
        // Sending only a preview must not copy the whole file into the extract cache.
        assertEquals("/upload/huge.log.txt", loaded.fullTextPath())
        assertFalse(File(upload, ".extracted").exists())
        val again = DocumentAsPromptTransformer.loadDocumentFile(
            source, "huge.log.txt", "text/plain", maxChars = 5_000, inlineLimitKiB = 1_024,
        )
        assertEquals(5_000, again.text.length)
        assertEquals(text.length, again.totalChars)
        assertFalse(File(upload, ".extracted").exists())
    }

    @Test
    fun `configured threshold sends contents below the limit and only an overview above it`() {
        val upload = tmp.newFolder("upload")
        val file = File(upload, "threshold.txt")
        val document = UIMessagePart.Document(url = file.toURI().toString(), fileName = "threshold.txt", mime = "text/plain")
        val messages = listOf(user(document))
        fun render() = DocumentAsPromptTransformer.inlineDocuments(
            messages = messages,
            contextLength = 32_000,
            maxOutputTokens = null,
            load = { DocumentAsPromptTransformer.loadDocumentFile(file, it.fileName, it.mime, inlineLimitKiB = 1) },
        ).single()

        file.writeText("body".repeat(255))
        assertTrue(promptOf(render()).contains("body".repeat(255)))
        file.writeText("body".repeat(256))
        assertTrue(promptOf(render()).contains("body".repeat(256)))

        file.writeText("body".repeat(257))
        val message = render()
        val overview = promptOf(message)
        assertEquals(
            ContextBudgetPlanner.estimateMessageTokens(user(UIMessagePart.Text(overview))),
            ContextBudgetPlanner.estimateMessageTokens(message),
        )
        assertTrue(overview.contains("/upload/threshold.txt"))
        assertTrue(overview.contains("1028 bytes"))
        assertTrue(overview.contains("read_attachment"))
        assertFalse(overview.contains("body"))
        assertFalse(File(upload, ".extracted").exists())
    }

    @Test
    fun `bounded load keeps the truncation notice totals of the whole document`() {
        val full = "abc\n".repeat(50_000)
        val head = full.substring(0, 9_000)
        val bounded = { document: UIMessagePart.Document, maxChars: Int ->
            DocumentAsPromptTransformer.LoadedDocument(
                text = head.take(maxChars),
                workspacePath = "/upload/${document.fileName}",
                fullTextPath = { "/upload/.extracted/${document.fileName}.1-2.txt" },
                fullSize = BoundedTextReaderFullSize(full),
            )
        }
        val result = DocumentAsPromptTransformer.inlineDocuments(
            messages = listOf(user(doc("file:///upload/a.txt"))),
            contextLength = 4_000,
            maxOutputTokens = null,
            load = { error("unbounded load must not be used") },
            loadBounded = bounded,
        )
        val prompt = promptOf(result.single())
        assertTrue(prompt.contains("of ${full.length} characters"))
        assertTrue(prompt.contains("(${DocumentInlineBudget.lineCount(full)} lines;"))
    }

    private fun BoundedTextReaderFullSize(text: String) =
        com.clma.app.data.ai.document.BoundedTextReader.FullSize(
            chars = text.length,
            tokens = DocumentInlineBudget.estimateTokens(text),
            lines = DocumentInlineBudget.lineCount(text),
        )
}
