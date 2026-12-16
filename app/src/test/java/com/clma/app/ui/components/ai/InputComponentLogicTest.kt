package com.clma.app.ui.components.ai

import kotlin.uuid.Uuid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InputComponentLogicTest {
    @Test fun meterUsesSyntheticNeighborsUntilThreeSamplesArrive() {
        assertEquals(listOf(0f, 0f, 0f), meterSamples(emptyList()))
        assertEquals(listOf(.5f, 1f, .7f), meterSamples(listOf(1f)))
        assertEquals(listOf(.6f, .5f, .4f), meterSamples(listOf(1f, .5f)))
        assertEquals(listOf(-1f, 2f, .2f), meterSamples(listOf(9f, -1f, 2f, .2f)))
    }

    @Test fun tokenInputKeepsExactDefaultAndBoundsThousands() {
        assertEquals(1234, compressionTokens("", 1234))
        assertEquals(1000, compressionTokens("0", 1234))
        assertEquals(32000, compressionTokens("032", 1234))
        assertEquals(2147483000, compressionTokens("9999999", 1234))
    }

    @Test fun folderNamesAreSingleTrimmedSegments() {
        for (invalid in listOf(" ", " . ", "..", "a/b", "a\\b")) {
            assertNull(childDirectory("root", invalid))
        }
        assertEquals("a b", childDirectory("", " a b "))
        assertEquals("a/b/.hidden", childDirectory("a/b", ".hidden"))
    }

    @Test fun pickerHandlesRootAndLegacyPaths() {
        assertEquals("", pickerRelativePath(null))
        assertEquals("", pickerRelativePath("/workspace"))
        assertEquals("x", pickerRelativePath("/workspace/x"))
        assertEquals("x", pickerRelativePath("/workspacex"))
        assertEquals("/workspace", pickerAbsolutePath(" "))
        assertEquals("/workspace/a/b", pickerAbsolutePath("a/b"))
    }

    @Test fun managedPathWinsOverDuplicateBasename() {
        val paths = mapOf("a/x" to "first")
        val names = mapOf("x" to "second")
        assertEquals("first", attachmentLabel("/files/a/x", "doc", paths, names) { "x" })
        assertEquals("second", attachmentLabel("/other/x", "doc", paths, names) { "x" })
        assertEquals("y", attachmentLabel(null, "doc", paths, names) { "a/y" })
        assertEquals("doc", attachmentLabel(null, "doc", paths, names) { " " })
    }

    @Test fun exactPathSkipsSegmentLookup() {
        val paths = mapOf("x" to "title")
        assertEquals("title", attachmentLabel("/files/x", "doc", paths, emptyMap()) { error("unused") })
    }

    @Test fun assistantMatchesAnySelectedTagOrAnEmptyFilter() {
        val a = Uuid.parse("00000000-0000-0000-0000-000000000001")
        val b = Uuid.parse("00000000-0000-0000-0000-000000000002")
        assertTrue(matchesAssistantTags(emptyList(), emptySet()))
        assertTrue(matchesAssistantTags(listOf(b), setOf(a, b)))
        assertFalse(matchesAssistantTags(listOf(b), setOf(a)))
        assertFalse(matchesAssistantTags(emptyList(), setOf(a)))
    }
}
