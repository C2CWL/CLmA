package com.clma.app.ui.components.message.tools

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ToolFormattingTest {
    @Test fun fallbackPreservesWhitespace() {
        val raw = "  truncated output\n"
        assertEquals(raw, formatToolOutput(raw))
        assertEquals("{\n    \"value\": 3\n}", formatToolOutput("""{"value":3}"""))
    }

    @Test fun onlyPrimitiveFieldsHaveContent() {
        val data = Json.parseToJsonElement("""{"n":2,"empty":null,"nested":{}}""")
        assertEquals("2", data.getStringContent("n"))
        assertNull(data.getStringContent("empty"))
        assertNull(data.getStringContent("nested"))
        assertNull(data.getStringContent("missing"))
    }
}
