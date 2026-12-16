package com.clma.app.web

import com.clma.ai.provider.BuiltInTools
import com.clma.app.web.routes.builtInToolFromName
import com.clma.app.web.routes.mimeFromExtension
import com.clma.app.web.routes.uploadDisplayName
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/** Behaviour spec for small helpers of the web routes (upstream rewrite, chunk 13b). */
class WebRoutesSpecTest {

    @Test
    fun uploadNamesKeepLastSegmentWithoutControlCharacters() {
        assertEquals("a.txt", uploadDisplayName("C:" + 92.toChar() + "dir" + 92.toChar() + "a.txt"))
        assertEquals("b.png", uploadDisplayName("/x/y/b.png"))
        assertEquals("cd", uploadDisplayName("c\u0001d".let { "c" + 1.toChar() + "d" }))
        assertEquals("file", uploadDisplayName("   "))
        assertEquals("file", uploadDisplayName("dir/"))
    }

    @Test
    fun extensionMimeTypesMatchTheOldTable() {
        assertEquals("image/jpeg", mimeFromExtension("JPG"))
        assertEquals("text/markdown", mimeFromExtension("md"))
        assertEquals("text/plain", mimeFromExtension("kt"))
        assertEquals("text/yaml", mimeFromExtension("yaml"))
        assertEquals("audio/mpeg", mimeFromExtension("mp3"))
        assertEquals("video/webm", mimeFromExtension("webm"))
        assertEquals("application/octet-stream", mimeFromExtension("bin"))
    }

    @Test
    fun builtInToolNamesAcceptKnownSpellings() {
        assertEquals(BuiltInTools.Search, builtInToolFromName(" Search "))
        assertEquals(BuiltInTools.UrlContext, builtInToolFromName("url-context"))
        assertEquals(BuiltInTools.ImageGeneration, builtInToolFromName("imagegeneration"))
        try {
            builtInToolFromName("nope"); fail()
        } catch (e: BadRequestException) {
            assertEquals("Unsupported built-in tool", e.message)
        }
    }
}
