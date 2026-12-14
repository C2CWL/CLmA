package com.clma.app.data.datastore

import kotlinx.serialization.Serializable

@Serializable
data class CustomBubblePreset(val id: String, val name: String, val appearance: ChatBubbleAppearance)

// The backplate belongs to the wallpaper and remains independent of bubble presets.
@Serializable
data class ChatBubbleAppearance(
    val assistantBubbleMode: AssistantBubbleMode = AssistantBubbleMode.FOLLOW_LAYOUT,
    val assistantBubbleStyle: AssistantBubbleStyle = AssistantBubbleStyle.SOLID,
    val light: ChatBubbleThemeStyle = ChatBubbleThemeStyle(),
    val dark: ChatBubbleThemeStyle = ChatBubbleThemeStyle(),
    val assistantFitContent: Boolean = false,
    val thinkingFollowsAssistant: Boolean = false,
)

fun ChatBubbleSetting.appearance() = ChatBubbleAppearance(
    assistantBubbleMode, assistantBubbleStyle, light, dark, assistantFitContent, thinkingFollowsAssistant,
)

fun ChatBubbleSetting.applyPreset(preset: ChatBubbleAppearance) = copy(
    assistantBubbleMode = preset.assistantBubbleMode,
    assistantBubbleStyle = preset.assistantBubbleStyle,
    light = preset.light,
    dark = preset.dark,
    assistantFitContent = preset.assistantFitContent,
    thinkingFollowsAssistant = preset.thinkingFollowsAssistant,
)

fun ChatBubbleSetting.withRecentColor(color: Long) =
    copy(recentColors = (listOf(color) + recentColors).distinct().take(6))

fun matchPreset(setting: ChatBubbleSetting): String? {
    val current = setting.appearance()
    return builtInBubblePresets.entries.firstOrNull { it.value == current }?.key
        ?: setting.customPresets.firstOrNull { it.appearance == current }?.id
}

private const val WHITE = 0xFFFFFFFFL
private const val BLACK = 0xFF000000L
private const val INK = 0xFF1D1B20L
private const val LIGHT = 0xFFF4EFF4L

private fun solid(fill: Long, text: Long) = BubbleRoleStyle(backgroundColor = fill, opacity = 1f, textColor = text)

private fun paper(user: Long, assistant: Long, thinking: Long, text: Long) =
    ChatBubbleThemeStyle(solid(user, text), solid(assistant, text), solid(thinking, text))

private fun glass(
    fill: Long, opacity: Float, edge: Float, text: Long, user: Long, userOpacity: Float, blur: Float,
): ChatBubbleThemeStyle {
    val reply = solid(fill, text).copy(
        opacity = opacity, borderColor = WHITE, borderOpacity = edge, borderWidth = 1f, blur = blur,
    )
    return ChatBubbleThemeStyle(
        user = reply.copy(backgroundColor = user, opacity = userOpacity, blur = null),
        assistant = reply,
        thinking = reply.copy(blur = null, opacity = opacity + 0.12f),
    )
}

private fun preset(light: ChatBubbleThemeStyle, dark: ChatBubbleThemeStyle, frosted: Boolean = false) =
    ChatBubbleSetting(
        assistantBubbleMode = AssistantBubbleMode.ALWAYS,
        assistantBubbleStyle = if (frosted) AssistantBubbleStyle.FROSTED else AssistantBubbleStyle.SOLID,
        light = light,
        dark = dark,
    ).appearance()

private val darkGlass = glass(INK, 0.6f, 0.25f, LIGHT, 0xFF503C78, 0.75f, 14f)

val builtInBubblePresets = mapOf(
    "default" to ChatBubbleSetting().appearance(),
    "clear_glass" to preset(
        glass(WHITE, 0.25f, 0.7f, INK, 0xFFD0BCFF, 0.42f, 14f),
        glass(BLACK, 0.3f, 0.25f, LIGHT, 0xFF57437C, 0.55f, 14f),
        frosted = true,
    ),
    "soft_frost" to preset(
        glass(WHITE, 0.55f, 0.5f, INK, 0xFFE8DEF8, 0.65f, 18f),
        glass(INK, 0.55f, 0.18f, LIGHT, 0xFF514568, 0.7f, 18f),
        frosted = true,
    ),
    "dark_glass" to preset(darkGlass, darkGlass, frosted = true),
    "warm_paper" to preset(
        paper(0xFFF2DCC0, 0xFFFFF8EC, 0xFFF7EFE2, 0xFF372B1E),
        paper(0xFF4A3B2A, 0xFF3A3226, 0xFF42382C, 0xFFF3E6D3),
    ),
    "mint" to preset(
        paper(0xFFC8EAD6, 0xFFEEFAF2, 0xFFDDF3E6, 0xFF163829),
        paper(0xFF2C4A3B, 0xFF1F332A, 0xFF243F32, 0xFFE4F8ED),
    ),
    "lavender" to preset(
        paper(0xFFD8CCF5, 0xFFF3EEFF, 0xFFEAE2FC, 0xFF2B203E),
        paper(0xFF3D3354, 0xFF2B2638, 0xFF342E45, 0xFFF3EEFF),
    ),
    "high_contrast" to preset(
        ChatBubbleThemeStyle(
            user = solid(0xFF4F378B, WHITE),
            assistant = solid(WHITE, BLACK).copy(borderColor = INK, borderWidth = 2f),
            thinking = solid(WHITE, BLACK),
        ),
        ChatBubbleThemeStyle(
            user = solid(0xFFD0BCFF, BLACK),
            assistant = solid(BLACK, WHITE).copy(borderColor = WHITE, borderWidth = 2f),
            thinking = solid(BLACK, WHITE),
        ),
    ),
)
