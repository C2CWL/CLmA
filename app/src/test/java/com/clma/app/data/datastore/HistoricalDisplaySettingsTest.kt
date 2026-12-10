package com.clma.app.data.datastore

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoricalDisplaySettingsTest {
    @Test
    fun legacyReceiptAndChannelFieldsSurviveBackupRoundTrip() {
        val json = """
            {
                "botSettingReceipts": {"show_model_name": {"token": "old", "undone": true}},
                "botChannels": [{"name": "old channel", "responder": "AUTO"}]
            }
        """.trimIndent()
        val settings = Json.decodeFromString<DisplaySetting>(json)
        assertEquals(HistoricalSettingReceipt("old", true), settings.botSettingReceipts["show_model_name"])
        assertEquals(ChannelResponder.AUTO, settings.botChannels.single().responder)
        assertEquals(5, settings.botChannels.single().turnTimeoutMinutes)
        val roundTrip = Json.encodeToString(settings)
        val keys = Json.parseToJsonElement(roundTrip).jsonObject.keys
        assertTrue("botSettingReceipts" in keys)
        assertTrue("botChannels" in keys)
        assertFalse("historicalSettingReceipts" in keys)
        assertEquals(settings.botSettingReceipts, Json.decodeFromString<DisplaySetting>(roundTrip).botSettingReceipts)
        assertEquals(settings.botChannels, Json.decodeFromString<DisplaySetting>(roundTrip).botChannels)
    }
}
