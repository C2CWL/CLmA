package com.clma.app.data.botmode

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BotChatWidgetTest {
    @Test
    fun formReturnsAllSixTypedAnswersInOneResponse() {
        val response = form.selection(null, null, json("""
            {"name":" Ada ","count":"-2.5","one":"a","many":["b","a"],"day":"2028-02-29","agree":true}
        """))
        assertEquals(
            json("""
                {"type":"widget_form_submission","title":"Survey",
                 "answers":{"name":"Ada","count":-2.5,"one":"a","many":["a","b"],"day":"2028-02-29","agree":true}}
            """),
            json(checkNotNull(response)),
        )
    }

    @Test
    fun rejectsInvalidAnswersAndKeepsOptionalFieldsTyped() {
        assertEquals(
            json("""{"name":"Ada","count":null,"one":null,"many":[],"day":null,"agree":false}"""),
            json(checkNotNull(form.selection(null, null, json("""{"name":"Ada"}"""))))["answers"],
        )
        val invalid = listOf(
            """{"name":" "}""",
            """{"name":"Ada","count":"NaN"}""",
            """{"name":"Ada","count":"1e999"}""",
            """{"name":"Ada","count":"0x1p1"}""",
            """{"name":"Ada","one":"unknown"}""",
            """{"name":"Ada","many":["a","a"]}""",
            """{"name":"Ada","many":["unknown"]}""",
            """{"name":"Ada","day":"2027-02-29"}""",
            """{"name":"Ada","agree":"true"}""",
            """{"name":"Ada","extra":"unknown"}""",
        )
        invalid.forEach { assertNull(it, form.selection(null, null, json(it))) }
    }

    @Test
    fun decimalInputPreservesPrecisionAndSupportsDecimalComma() {
        val response = form.selection(null, null, json("""{"name":"Ada","count":"9007199254740993,25"}"""))
        val answers = json(checkNotNull(response)).getValue("answers").jsonObject
        assertEquals("9007199254740993.25", answers.getValue("count").toString())
    }

    @Test
    fun rejectsDuplicateFieldIdsAndMixedReplyControls() {
        val fields = checkNotNull(form.form).fields
        val duplicate = form.copy(form = BotChatWidget.Form(fields + fields.first()))
        assertEquals(false, duplicate.isValid())
        assertEquals(false, form.copy(datePicker = BotChatWidget.DatePicker("Date")).isValid())
        assertEquals(false, form.copy(buttons = listOf(BotChatWidget.Button("reply", "Reply"))).isValid())
    }

    @Test
    fun keepsLegacyRepliesAndBlocksLinksFromSendingMessages() {
        val widget = checkNotNull(decodeBotChatWidget(json("""
            {"widget":{"title":"Actions","buttons":[
                {"id":"reply","label":"Reply"},{"id":"site","label":"Site","url":"https://example.com"}
            ],"datePicker":{"label":"Day"}}}
        """)))
        assertNotNull(widget.selection("reply", null))
        assertNotNull(widget.selection(null, "2028-02-29"))
        assertNull(widget.selection("site", null))
        assertNull(widget.selection(null, null, json("{}")))
    }

    @Test
    fun acceptsOnlyUnambiguousHttpAddresses() {
        assertEquals("example.com", widgetLink("HTTPS://example.com:8443/path?q=1")?.host)
        assertEquals("localhost", widgetLink("http://localhost:8080/")?.host)
        listOf(
            "intent://example.com", "javascript:alert(1)", "//example.com", "https:example.com",
            "https://example.com@evil.test", "https://example.com\\@evil.test",
            "https://example.com:65536", "https://example.com:", "https://example.com%2fevil.test",
        ).forEach { assertNull(it, widgetLink(it)) }
    }

    private val form = checkNotNull(decodeBotChatWidget(json("""
        {"widget":{"title":"Survey","form":{"fields":[
          {"id":"name","label":"Name","type":"text","required":true},
          {"id":"count","label":"Count","type":"number"},
          {"id":"one","label":"One","type":"single_choice","options":[{"id":"a","label":"A"}]},
          {"id":"many","label":"Many","type":"multi_choice","options":[{"id":"a","label":"A"},{"id":"b","label":"B"}]},
          {"id":"day","label":"Day","type":"date"},
          {"id":"agree","label":"Agree","type":"toggle"}
        ]}}}
    """)))

    private fun json(text: String) = Json.parseToJsonElement(text).jsonObject
}
