package com.clma.app.data.datastore

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class AssistantBubbleMode {
    @SerialName("follow_layout") FOLLOW_LAYOUT,
    @SerialName("always") ALWAYS,
    @SerialName("never") NEVER,
}

@Serializable
enum class AssistantBubbleStyle {
    @SerialName("solid") SOLID,
    @SerialName("frosted") FROSTED,
}

@Serializable
enum class WallpaperPlateMode {
    @SerialName("auto") AUTO,
    @SerialName("custom") CUSTOM,
    @SerialName("off") OFF,
}

@Serializable
data class ChatBubbleSetting(
    val assistantBubbleMode: AssistantBubbleMode = AssistantBubbleMode.FOLLOW_LAYOUT,
    val assistantBubbleStyle: AssistantBubbleStyle = AssistantBubbleStyle.SOLID,
    val light: ChatBubbleThemeStyle = ChatBubbleThemeStyle(),
    val dark: ChatBubbleThemeStyle = ChatBubbleThemeStyle(),
    val assistantFitContent: Boolean = false,
    val thinkingFollowsAssistant: Boolean = false,
    val wallpaperPlateMode: WallpaperPlateMode = WallpaperPlateMode.AUTO,
    val plateColor: Long? = null,
    val plateOpacity: Float? = null,
    val customPresets: List<CustomBubblePreset> = emptyList(),
    val recentColors: List<Long> = emptyList(),
)

@Serializable
data class ChatBubbleThemeStyle(
    val user: BubbleRoleStyle = BubbleRoleStyle(),
    val assistant: BubbleRoleStyle = BubbleRoleStyle(),
    val thinking: BubbleRoleStyle = BubbleRoleStyle(),
)

// Opaque ARGB colors, separate alpha channels, dimensions in dp. Null inherits the layout/theme.
@Serializable
data class BubbleRoleStyle(
    val backgroundColor: Long? = null,
    val opacity: Float? = null,
    val borderColor: Long? = null,
    val borderOpacity: Float? = null,
    val borderWidth: Float? = null,
    val cornerRadius: Float? = null,
    val padding: Float? = null,
    val textColor: Long? = null,
    val textScale: Float? = null,
    val blur: Float? = null,
)
