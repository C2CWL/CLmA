package com.clma.app.web

import com.clma.app.web.routes.resolveWebFile
import com.clma.app.web.routes.safeWebFileContentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class WebFilesPolicyTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `file must resolve below the expected root`() {
        val root = temp.newFolder("files")
        val upload = File(root, "upload").apply { mkdir() }
        val file = File(upload, "note.txt").apply { writeText("test fixture") }
        assertEquals(file.canonicalFile, resolveWebFile(root, "upload", "upload/note.txt"))
        val outside = temp.newFile("other.txt")
        Files.createSymbolicLink(File(upload, "alias.txt").toPath(), outside.toPath())
        assertThrows(NotFoundException::class.java) {
            resolveWebFile(root, "upload", "upload/alias.txt")
        }
        Files.createSymbolicLink(File(root, "redirected").toPath(), upload.toPath())
        assertThrows(NotFoundException::class.java) {
            resolveWebFile(root, "redirected", "redirected/note.txt")
        }
    }

    @Test
    fun `active document formats never inherit the app origin through attachment rendering`() {
        assertEquals("application/octet-stream", safeWebFileContentType("text/html; charset=utf-8"))
        assertEquals("application/octet-stream", safeWebFileContentType("image/svg+xml"))
        assertEquals("image/png", safeWebFileContentType("image/png"))
        assertEquals("video/mp4", safeWebFileContentType("video/mp4"))
    }
}
