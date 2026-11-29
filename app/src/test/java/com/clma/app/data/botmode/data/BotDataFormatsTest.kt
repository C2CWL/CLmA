package com.clma.app.data.botmode.data

import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BotDataFormatsTest {
    @Test
    fun csvPreservesQuotesMultilineFieldsAndTextIdentifiers() {
        val parsed = BotDataFormats.parse(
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
        val parsed = BotDataFormats.parse("table.tsv", null, "col\tvalue\n\n\"x\ty\"\t-12\n")
        assertEquals(Json.parseToJsonElement("""[["x\ty",-12]]"""), parsed.getValue("rows"))
    }

    @Test
    fun jsonUsesUnionOfColumnsAndPreservesScalars() {
        val parsed = BotDataFormats.parse(
            "records", "application/json", """[{"id":"001"},{"id":"002","count":2,"ready":true}]""",
        )
        assertEquals(Json.parseToJsonElement("""["id","count","ready"]"""), parsed.getValue("columns"))
        assertEquals(Json.parseToJsonElement("""[["001",null,null],["002",2,true]]"""), parsed.getValue("rows"))
    }

    @Test
    fun rejectsDelimitedRowsWithWrongWidthOrBrokenQuotes() {
        assertThrows(IllegalArgumentException::class.java) {
            BotDataFormats.parse("bad.csv", null, "a,b\n1\n")
        }
        assertThrows(IllegalArgumentException::class.java) {
            BotDataFormats.parse("bad.csv", null, "a,b\n1,\"unclosed")
        }
    }

    @Test
    fun exportsCsvAndMarkdownWithEscaping() {
        val table = BotDataTable(listOf("a", "b"), listOf(listOf("x|y\nz", "\"foo,bar\"")))
        assertEquals("a,b\r\n\"x|y\nz\",\"\"\"foo,bar\"\"\"\r\n", BotDataFormats.csv(table))
        assertEquals("| a | b |\n| --- | --- |\n| x\\|y z | \"foo,bar\" |", BotDataFormats.markdown(table))
        val emptyCell = BotDataTable(listOf("value"), listOf(listOf(null)))
        assertEquals("value\r\n\"\"\r\n", BotDataFormats.csv(emptyCell))
    }
}
