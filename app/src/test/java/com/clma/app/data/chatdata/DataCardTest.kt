package com.clma.app.data.chatdata

import com.clma.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DataCardTest {
    private val archived = UIMessagePart.Tool(
        toolCallId = "history",
        toolName = "data_show",
        input = """{"title":"Orders","kind":"chart","columns":["id","amount"],"rows":[["001",3],["002",null]]}""",
        output = listOf(UIMessagePart.Text("""{"status":"data_card_ready"}""")),
    )

    @Test
    fun decodesArchivedChartsAndPreservesValuesForExport() {
        val card = requireNotNull(DataCard.fromTool(archived))
        assertTrue(card.chart)
        assertEquals("Orders", card.title)
        assertEquals(listOf(listOf("001", 3L), listOf("002", null)), card.table.rows)
        assertEquals("id,amount\r\n001,3\r\n002,\"\"\r\n", DataFormats.csv(card.table))
    }

    @Test
    fun ignoresUnsuccessfulAndMalformedArchiveRecords() {
        assertNull(DataCard.fromTool(archived.copy(output = emptyList())))
        assertNull(DataCard.fromTool(archived.copy(toolName = "unknown")))
        assertNull(DataCard.fromTool(archived.copy(input = """{"columns":["A","a"],"rows":[[1,2]]}""")))
    }
}
