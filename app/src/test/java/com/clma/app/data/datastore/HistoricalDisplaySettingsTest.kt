package com.clma.app.data.datastore

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test
    fun settingsAcceptOnlyKnownBooleanChanges() {
        fun parse(json: String) = HistoricalDisplaySettings.parse(Json.parseToJsonElement(json))
        assertEquals(
            HistoricalDisplaySettings.Change(HistoricalDisplaySettings.Setting.MODEL_NAME, false),
            parse("""{"setting":"show_model_name","value":false}"""),
        )
        assertNull(parse("""{"setting":"show_model_name","value":"false"}"""))
        assertNull(parse("""{"setting":"provider","value":true}"""))
        assertNull(parse("""{"setting":"show_model_name","value":true,"approve":true}"""))
    }

    @Test
    fun manualEditInvalidatesUndoAndAStaleSnapshotCannotRestoreIt() {
        val key = HistoricalDisplaySettings.Setting.MODEL_NAME.id
        val applied = DisplaySetting(showModelName = false, botSettingReceipts = mapOf(key to HistoricalSettingReceipt("receipt")))
        val edited = HistoricalDisplaySettings.dropStaleReceipts(applied, applied.copy(showModelName = true))
        assertTrue(edited.botSettingReceipts.isEmpty())
        val restored = HistoricalDisplaySettings.dropStaleReceipts(edited, applied)
        assertFalse(restored.showModelName)
        assertTrue(restored.botSettingReceipts.isEmpty())
        val unrelatedEdit = HistoricalDisplaySettings.dropStaleReceipts(applied, applied.copy(sendOnEnter = true))
        assertEquals(applied.botSettingReceipts, unrelatedEdit.botSettingReceipts)
    }
}
