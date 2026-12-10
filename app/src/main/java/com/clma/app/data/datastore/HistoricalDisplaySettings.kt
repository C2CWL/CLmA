// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/drivers/agents-app-settings-tool.ts, server/app-settings/cards.ts, server/routes/app-settings.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.datastore

import com.clma.app.data.ai.tools.RetiredChatToolIds
import androidx.annotation.StringRes
import com.clma.app.R
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

@Serializable
@SerialName("com.clma.app.data.botmode.BotSettingReceipt")
data class HistoricalSettingReceipt(val token: String, val undone: Boolean = false)

/** Decodes old display-setting records. No tool registration or settings-write API. */
internal object HistoricalDisplaySettings {
    const val NAME = RetiredChatToolIds.APP_SETTINGS

    enum class Setting(
        val id: String,
        @param:StringRes @get:StringRes val label: Int,
        val read: (DisplaySetting) -> Boolean,
    ) {
        MODEL_NAME("show_model_name",
            R.string.setting_display_page_show_model_name_title,
            { it.showModelName }),
        TOKEN_USAGE("show_token_usage",
            R.string.setting_display_page_show_token_usage_title,
            { it.showTokenUsage }),
        CODE_WRAP("code_block_auto_wrap",
            R.string.setting_display_page_code_block_auto_wrap_title,
            { it.codeBlockAutoWrap }),
        SEND_ON_ENTER("send_on_enter",
            R.string.setting_display_page_send_on_enter_title,
            { it.sendOnEnter }),
    }

    data class Change(val setting: Setting, val value: Boolean)

    @Serializable
    data class Applied(val token: String, val changed: Boolean)

    fun parse(input: JsonElement): Change? {
        val args = input as? JsonObject ?: return null
        if (args.keys != setOf("setting", "value")) return null
        val key = args["setting"] as? JsonPrimitive ?: return null
        val item = Setting.entries.firstOrNull { key.isString && it.id == key.contentOrNull } ?: return null
        val value = args["value"] as? JsonPrimitive ?: return null
        return value.takeUnless { it.isString }?.booleanOrNull?.let { Change(item, it) }
    }

    /** A manual edit to this preference invalidates its receipt, even if the value changes back later. */
    fun dropStaleReceipts(previous: DisplaySetting, next: DisplaySetting): DisplaySetting {
        if (previous.botSettingReceipts.isEmpty() && next.botSettingReceipts.isEmpty()) return next
        val receipts = previous.botSettingReceipts.filter { (id, _) ->
            val setting = Setting.entries.firstOrNull { it.id == id }
            setting != null && setting.read(previous) == setting.read(next)
        }
        return next.copy(botSettingReceipts = receipts)
    }
}
