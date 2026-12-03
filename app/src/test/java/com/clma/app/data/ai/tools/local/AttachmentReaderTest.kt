package com.clma.app.data.ai.tools.local

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class AttachmentReaderTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `resolveAttachmentFile resolves inside upload and rejects escapes`() {
        val uploadDir = tempFolder.newFolder("upload")
        val file = File(uploadDir, "sample.txt").apply { writeText("hello") }
        val extractedDir = File(uploadDir, ".extracted").apply { mkdirs() }
        val extracted = File(extractedDir, "sample.txt.extracted.txt").apply { writeText("parsed") }

        assertEquals(file.canonicalPath, resolveAttachmentFile(uploadDir, "/upload/sample.txt").canonicalPath)
        assertEquals(extracted.canonicalPath, resolveAttachmentFile(uploadDir, "/upload/.extracted/sample.txt.extracted.txt").canonicalPath)

        assertThrows(IllegalArgumentException::class.java) {
            resolveAttachmentFile(uploadDir, "/other/path.txt")
        }
        assertThrows(IllegalArgumentException::class.java) {
            resolveAttachmentFile(uploadDir, "/upload/../secret.txt")
        }
        assertThrows(IllegalArgumentException::class.java) {
            resolveAttachmentFile(uploadDir, "/upload/nonexistent.txt")
        }
    }

    @Test
    fun `readAttachmentPage pages by line and limit`() {
        val file =
            tempFolder.newFile("sample.txt").apply {
                writeText("line1\nline2\nline3\nline4\n")
            }
        val p1 = readAttachmentPage(file, offset = 1, column = 0, limit = 2)
        assertEquals("line1\nline2\n", p1.text)
        assertEquals(3, p1.nextOffset)
        assertEquals(0, p1.nextColumn)

        val p2 = readAttachmentPage(file, offset = p1.nextOffset!!, column = p1.nextColumn!!, limit = 2)
        assertEquals("line3\nline4\n", p2.text)
        assertNull(p2.nextOffset)
        assertNull(p2.nextColumn)
    }

    @Test
    fun `readAttachmentPage bounds long line without newline`() {
        val file =
            tempFolder.newFile("longline.txt").apply {
                writeText("a".repeat(250))
            }
        val p1 = readAttachmentPage(file, offset = 1, column = 0, limit = 10, maxChars = 100)
        assertEquals(100, p1.text.length)
        assertEquals(1, p1.nextOffset)
        assertEquals(100, p1.nextColumn)

        val p2 = readAttachmentPage(file, offset = p1.nextOffset!!, column = p1.nextColumn!!, limit = 10, maxChars = 100)
        assertEquals(100, p2.text.length)
        assertEquals(1, p2.nextOffset)
        assertEquals(200, p2.nextColumn)

        val p3 = readAttachmentPage(file, offset = p2.nextOffset!!, column = p2.nextColumn!!, limit = 10, maxChars = 100)
        assertEquals(50, p3.text.length)
        assertNull(p3.nextOffset)
        assertNull(p3.nextColumn)
    }

    @Test
    fun `resolveAttachmentFile rejects symlink outside upload`() {
        val uploadDir = tempFolder.newFolder("symlink-upload")
        val secret = tempFolder.newFile("private.txt").apply { writeText("private") }
        java.nio.file.Files
            .createSymbolicLink(File(uploadDir, "link.txt").toPath(), secret.toPath())
        assertThrows(IllegalArgumentException::class.java) {
            resolveAttachmentFile(uploadDir, "/upload/link.txt")
        }
    }

    @Test
    fun `readAttachmentPage preserves Chinese content and line boundaries`() {
        val file = tempFolder.newFile("chinese.txt").apply { writeText("中文内容\n第二行") }
        val first = readAttachmentPage(file, offset = 1, column = 0, limit = 1, maxChars = 100)
        assertEquals("中文内容\n", first.text)
        val rest = readAttachmentPage(file, first.nextOffset!!, first.nextColumn!!, limit = 1)
        assertEquals("第二行", rest.text)
        assertNull(rest.nextOffset)
    }

    private fun read(
        upload: File,
        args: String,
        pdf: (File, Int, Int, Int) -> String = { _, _, _, _ -> error("Unexpected PDF read") },
    ) = runBlocking {
        val input = Json.parseToJsonElement(args).jsonObject
        Json.parseToJsonElement(readAttachment(upload, input, { it.replace("private", "[masked]") }, pdf)).jsonObject
    }

    @Test
    fun `PDF mode requests just one page and masks text before returning it`() {
        val upload = tempFolder.newFolder("upload")
        val file = File(upload, "report.pdf").apply { writeText("%PDF") }
        val args = """{"path":"/upload/report.pdf","mode":"pdf","page":13,"column":5}"""
        val result = read(upload, args) { source, page, offset, limit ->
            assertEquals(file.canonicalFile, source)
            assertEquals(13, page)
            assertEquals(5, offset)
            "private" + "a".repeat(limit - 7)
        }
        assertTrue(result.getValue("text").jsonPrimitive.content.startsWith("[masked]"))
        assertEquals("16389", result.getValue("next_column").jsonPrimitive.content)
        assertFalse(result.toString().contains("private"))
    }

    @Test
    fun `line and keyword reads are masked and search finds matches across windows`() {
        val upload = tempFolder.newFolder("upload")
        File(upload, "log.txt").writeText("header\nprivate\n" + "a".repeat(65_534) + "NEEDLE tail")
        val page = read(upload, """{"path":"/upload/log.txt","offset":2,"limit":1}""")
        assertEquals("[masked]\n", page.getValue("text").jsonPrimitive.content)
        assertEquals("3", page.getValue("next_offset").jsonPrimitive.content)

        val search = """{"path":"/upload/log.txt","mode":"search","offset":3,"keyword":"needle"}"""
        val first = read(upload, search)
        assertTrue(first.getValue("matches").jsonArray.isEmpty())
        val cursor = first.getValue("next_column").jsonPrimitive.content
        val second = read(upload, """${search.dropLast(1)},"column":$cursor}""")
        val match = second.getValue("matches").jsonArray.single().jsonObject
        assertEquals("3", match.getValue("line").jsonPrimitive.content)
        assertTrue(match.getValue("text").jsonPrimitive.content.contains("NEEDLE"))
    }

    @Test
    fun `table mode selects rows and columns including quoted multiline cells`() {
        val upload = tempFolder.newFolder("upload")
        File(upload, "table.csv").writeText("id,note,flag\r\n1,\"private,\nvalue\",yes\r\n2,other,no")
        val page = read(upload, """{"path":"/upload/table.csv","mode":"table","row":2,"col":2,"rows":1,"cols":1}""")
        val row = page.getValue("rows").jsonArray.single().jsonObject
        assertEquals("2", row.getValue("row").jsonPrimitive.content)
        assertEquals("[masked],\nvalue", row.getValue("cells").jsonArray.single().jsonPrimitive.content)
        val overview = read(upload, """{"path":"/upload/table.csv","mode":"overview","mime":"text/csv"}""")
        assertTrue(overview.getValue("overview").jsonPrimitive.content.contains("rows: 3; columns: 3"))
        assertFalse(overview.toString().contains("private"))
    }

    @Test
    fun `archive list returns indices and a read opens only the selected entry`() {
        val upload = tempFolder.newFolder("upload")
        val zip = File(upload, "bundle.zip")
        ZipOutputStream(zip.outputStream()).use { output ->
            listOf("private.txt" to "first", "chosen.txt" to "private second").forEach { (name, text) ->
                output.putNextEntry(ZipEntry(name))
                output.write(text.toByteArray())
                output.closeEntry()
            }
        }
        val listing = read(upload, """{"path":"/upload/bundle.zip","mode":"archive_list"}""")
        val entries = listing.getValue("entries").jsonArray
        assertEquals("[masked].txt", entries.first().jsonObject.getValue("name").jsonPrimitive.content)
        val index = entries.last().jsonObject.getValue("entry_index").jsonPrimitive.content
        val page = read(upload, """{"path":"/upload/bundle.zip","mode":"archive_entry","entry_index":$index}""")
        assertEquals("[masked] second", page.getValue("text").jsonPrimitive.content)
    }
}
