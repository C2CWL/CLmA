package com.clma.app.data.datastore

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class ArchivedPlaceTest {
    @Test
    fun preservesHistoricalPlaceKeysMembershipAndDefaults() {
        val botId = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
        val channelId = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"
        val settings = Json.decodeFromString<DisplaySetting>(
            """{"botPlaces":[{"name":"Saved","color":"GREEN","botIds":["$botId"],"channelIds":["$channelId"]},{"name":"Default"}]}""",
        )
        val saved = settings.botPlaces.first()
        assertEquals(ArchivedPlaceColor.GREEN, saved.color)
        assertEquals(setOf(Uuid.parse(botId)), saved.botIds)
        assertEquals(setOf(Uuid.parse(channelId)), saved.channelIds)
        assertEquals(ArchivedPlaceColor.DEFAULT, settings.botPlaces.last().color)
        val encoded = Json.encodeToString(settings)
        assertTrue("botPlaces" in Json.parseToJsonElement(encoded).jsonObject.keys)
        assertEquals(settings.botPlaces, Json.decodeFromString<DisplaySetting>(encoded).botPlaces)
    }
}
