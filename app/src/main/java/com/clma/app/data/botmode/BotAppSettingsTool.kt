// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/drivers/agents-app-settings-tool.ts, server/app-settings/cards.ts, server/routes/app-settings.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode

import com.clma.app.data.ai.tools.RetiredChatToolIds
import androidx.annotation.StringRes
import com.clma.ai.core.InputSchema
import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart
import com.clma.app.R
import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.model.isBot
import com.clma.app.utils.JsonInstant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.uuid.Uuid

@Serializable
data class BotSettingReceipt(val token: String, val undone: Boolean = false)

internal object BotAppSettingsTool {
    const val NAME = RetiredChatToolIds.APP_SETTINGS

    enum class Setting(
        val id: String,
        val description: String,
        @param:StringRes @get:StringRes val label: Int,
        val read: (DisplaySetting) -> Boolean,
        val write: (DisplaySetting, Boolean) -> DisplaySetting,
    ) {
        MODEL_NAME("show_model_name", "show model names in chat",
            R.string.setting_display_page_show_model_name_title,
            { it.showModelName }, { display, value -> display.copy(showModelName = value) }),
        TOKEN_USAGE("show_token_usage", "show token and context statistics",
            R.string.setting_display_page_show_token_usage_title,
            { it.showTokenUsage }, { display, value -> display.copy(showTokenUsage = value) }),
        CODE_WRAP("code_block_auto_wrap", "wrap long lines in code blocks",
            R.string.setting_display_page_code_block_auto_wrap_title,
            { it.codeBlockAutoWrap }, { display, value -> display.copy(codeBlockAutoWrap = value) }),
        SEND_ON_ENTER("send_on_enter", "send messages when Enter is pressed",
            R.string.setting_display_page_send_on_enter_title,
            { it.sendOnEnter }, { display, value -> display.copy(sendOnEnter = value) }),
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

    fun build(store: SettingsStore, assistantId: Uuid, conversationId: Uuid, eligible: () -> Boolean) = Tool(
        name = NAME,
        description = "Propose one CLmA display setting change only when the person asks in this chat. " +
            "The app waits for confirmation and offers Undo. Supported settings: " +
            Setting.entries.joinToString { "${it.id} (${it.description})" } + ".",
        parameters = {
            InputSchema.Obj(buildJsonObject {
                put("setting", buildJsonObject {
                    put("type", "string")
                    putJsonArray("enum") { Setting.entries.forEach { add(JsonPrimitive(it.id)) } }
                })
                put("value", buildJsonObject { put("type", "boolean") })
            }, required = listOf("setting", "value"))
        },
        needsApproval = { true },
        execute = { input ->
            val (setting, value) = requireNotNull(parse(input)) { "Unsupported setting or invalid value." }
            val token = "$conversationId:${Uuid.random()}"
            var changed = false
            var handled = false
            store.updateFromBotSettingCard { settings ->
                check(eligible() && settings.assistants.any { it.id == assistantId && it.isBot }) {
                    "Settings changes require an active Bot chat."
                }
                val display = settings.displaySetting
                changed = setting.read(display) != value
                handled = true
                if (!changed) settings else settings.copy(displaySetting = setting.write(display, value).copy(
                    botSettingReceipts = display.botSettingReceipts + (setting.id to BotSettingReceipt(token)),
                ))
            }
            check(handled) { "App settings are unavailable." }
            listOf(UIMessagePart.Text(
                if (changed) "App setting applied." else "App setting already had the requested value.",
                buildJsonObject { put(NAME, JsonInstant.encodeToJsonElement(Applied(token, changed))) },
            ))
        },
    )

    suspend fun undo(
        store: SettingsStore,
        assistantId: Uuid,
        conversationId: Uuid,
        change: Change,
        token: String,
    ) {
        check(token.startsWith("$conversationId:"))
        val (setting, value) = change
        var undone = false
        store.updateFromBotSettingCard { settings ->
            val display = settings.displaySetting
            val receipt = display.botSettingReceipts[setting.id]
            check(settings.assistants.any { it.id == assistantId && it.isBot } &&
                receipt?.token == token && !receipt.undone && setting.read(display) == value)
            undone = true
            settings.copy(displaySetting = setting.write(display, !value).copy(
                botSettingReceipts = display.botSettingReceipts + (setting.id to receipt.copy(undone = true)),
            ))
        }
        check(undone)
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
