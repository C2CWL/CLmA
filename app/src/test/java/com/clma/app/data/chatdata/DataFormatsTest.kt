package com.clma.app.data.chatdata

import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DataFormatsTest {
    @Test
    fun csvPreservesQuotesMultilineFieldsAndTextIdentifiers() {
        val parsed = DataFormats.parse(
            "orders.csv", null,
            "id,amount,note\r\n001,7.5,\"comma, \"\"quote\"\"\r\nnext line\"\r\n002,,",
        )

        assertEquals(
            Json.parseToJsonElement("""[["001",7.5,"comma, \"quote\"\r\nnext line"],["002",null,""]]"""),
            parsed.getValue("rows"),
        )
    }

    @Test
    fun tsvSupportsQuotedTabsAndBlankLines() {
        val parsed = DataFormats.parse("table.tsv", null, "col\tvalue\n\n\"x\ty\"\t-12\n")
        assertEquals(Json.parseToJsonElement("""[["x\ty",-12]]"""), parsed.getValue("rows"))
    }

    @Test
    fun jsonUsesUnionOfColumnsAndPreservesScalars() {
        val parsed = DataFormats.parse(
            "records", "application/json", """[{"id":"001"},{"id":"002","count":2,"ready":true}]""",
        )
        assertEquals(Json.parseToJsonElement("""["id","count","ready"]"""), parsed.getValue("columns"))
        assertEquals(Json.parseToJsonElement("""[["001",null,null],["002",2,true]]"""), parsed.getValue("rows"))
    }

    @Test
    fun rejectsDelimitedRowsWithWrongWidthOrBrokenQuotes() {
        assertThrows(IllegalArgumentException::class.java) {
            DataFormats.parse("bad.csv", null, "a,b\n1\n")
        }
        assertThrows(IllegalArgumentException::class.java) {
            DataFormats.parse("bad.csv", null, "a,b\n1,\"unclosed")
        }
    }

    @Test
    fun exportsCsvAndMarkdownWithEscaping() {
        val table = DataTable(listOf("a", "b"), listOf(listOf("x|y\nz", "\"foo,bar\"")))
        assertEquals("a,b\r\n\"x|y\nz\",\"\"\"foo,bar\"\"\"\r\n", DataFormats.csv(table))
        assertEquals("| a | b |\n| --- | --- |\n| x\\|y z | \"foo,bar\" |", DataFormats.markdown(table))
        val emptyCell = DataTable(listOf("value"), listOf(listOf(null)))
        assertEquals("value\r\n\"\"\r\n", DataFormats.csv(emptyCell))
    }
}
