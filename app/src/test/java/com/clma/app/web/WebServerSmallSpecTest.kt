package com.clma.app.web

import com.clma.app.web.dto.ConversationDto
import com.clma.app.web.dto.MessageNodeDto
import com.clma.app.web.routes.letterIconSvg
import com.clma.app.web.routes.singleNodeDiffOrNull
import com.clma.app.web.routes.toUuid
import io.ktor.http.HttpStatusCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.uuid.Uuid

/** Behaviour spec for the small web server helpers (upstream rewrite, chunk 13a). */
class WebServerSmallSpecTest {

    @Test
    fun apiExceptionsCarryTheirStatus() {
        val cases: List<Pair<ApiException, HttpStatusCode>> = listOf(
            BadRequestException("a") to HttpStatusCode.BadRequest,
            UnauthorizedException("b") to HttpStatusCode.Unauthorized,
            ForbiddenException("c") to HttpStatusCode.Forbidden,
            NotFoundException("d") to HttpStatusCode.NotFound,
            ConflictException("e") to HttpStatusCode.Conflict,
        )
        cases.forEach { (e, status) ->
            assertEquals(status, e.status)
            assertTrue(e is RuntimeException)
        }
        assertEquals("a", BadRequestException("a").message)
    }

    @Test
    fun uuidParsingReportsMissingAndInvalid() {
        val id = Uuid.random()
        assertEquals(id, id.toString().toUuid())
        try {
            null.toUuid("conversation id"); fail()
        } catch (e: BadRequestException) {
            assertEquals("Missing conversation id", e.message)
        }
        try {
            "not-a-uuid".toUuid(); fail()
        } catch (e: BadRequestException) {
            assertEquals("Invalid id", e.message)
        }
        try {
            "".toUuid("folderId"); fail()
        } catch (e: BadRequestException) {
            assertEquals("Invalid folderId", e.message)
        }
    }

    private fun node(tag: String) = MessageNodeDto(id = tag, messages = emptyList(), selectIndex = 0)

    private fun conv(nodes: List<MessageNodeDto>, title: String = "t") = ConversationDto(
        id = "c", assistantId = "a", title = title, messages = nodes,
        chatSuggestions = emptyList(), isPinned = false, createAt = 1L, updateAt = 2L,
    )

    @Test
    fun singleNodeDiffDetectsExactlyOneChangedOrAppendedNode() {
        val a = node("1"); val b = node("2"); val b2 = node("2x"); val c = node("3")
        val base = conv(listOf(a, b))

        assertNull(base.singleNodeDiffOrNull(conv(listOf(a, b))))

        val replaced = base.singleNodeDiffOrNull(conv(listOf(a, b2)))
        assertEquals(1, replaced?.nodeIndex)
        assertSame(b2, replaced?.node)

        val appended = base.singleNodeDiffOrNull(conv(listOf(a, b, c)))
        assertEquals(2, appended?.nodeIndex)
        assertSame(c, appended?.node)

        assertNull(base.singleNodeDiffOrNull(conv(listOf(b2, c))))
        assertNull(conv(listOf(a, b, c)).singleNodeDiffOrNull(base))
        assertNull(base.singleNodeDiffOrNull(conv(listOf(a, b2), title = "other")))
        assertNull(base.singleNodeDiffOrNull(conv(listOf(a, b, c, node("4")))))
    }

    @Test
    fun letterIconUsesFirstCharacterUppercased() {
        val svg = letterIconSvg(" openai")
        assertTrue(svg.startsWith("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"64\" height=\"64\" viewBox=\"0 0 64 64\">\n"))
        assertTrue(svg.contains("fill=\"#4E5969\">O</text>"))
        assertTrue(svg.endsWith("</svg>"))
        assertTrue(letterIconSvg("  ").contains(">A</text>"))
        assertTrue(letterIconSvg("<").contains(">&lt;</text>"))
        assertTrue(letterIconSvg("&").contains(">&amp;</text>"))
    }
}
