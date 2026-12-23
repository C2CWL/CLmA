package com.clma.app.data.datastore

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 所有排布共用同一套会话列表、文件夹、多选、搜索和菜单。 */
@Serializable
enum class DrawerStyle {
    @SerialName("card")
    CARD,

    @SerialName("rail")
    RAIL,

    @SerialName("compact")
    COMPACT,

    @SerialName("dock")
    DOCK,
}

@Serializable
data class DrawerAppearance(
    val opacity: Float = DEFAULT_OPACITY,
    val showModel: Boolean = true,
    val showTime: Boolean = true,
    val twoLineTitles: Boolean = false,
) {
    val panelOpacity: Float
        get() = if (opacity.isFinite()) opacity.coerceIn(OPACITY_RANGE) else DEFAULT_OPACITY

    companion object {
        const val DEFAULT_OPACITY = 0.84f
        val OPACITY_RANGE = 0.76f..1f
    }
}

@Serializable
data class DrawerProfile(
    val style: DrawerStyle,
    val capsules: Boolean,
    val openingMode: DrawerOpeningMode,
    val appearance: DrawerAppearance,
)

internal val drawerSlots = 1..3

internal val DisplaySetting.activeDrawerSlot: Int
    get() = drawerSlot.takeIf { it in drawerSlots } ?: drawerSlots.first

/** Keep one source of truth: the original settings are always the active slot.
 * A previously unused slot starts as a copy, not a reset of the current layout. */
internal fun DisplaySetting.selectDrawerSlot(slot: Int): DisplaySetting {
    require(slot in drawerSlots)
    if (slot == activeDrawerSlot) return this
    val active = DrawerProfile(drawerStyle, drawerCapsules, drawerOpeningMode, drawerAppearance)
    val next = savedDrawers[slot] ?: active
    val inactive = savedDrawers.filterKeys { it in drawerSlots && it != slot } +
        (activeDrawerSlot to active)
    return copy(
        drawerSlot = slot,
        savedDrawers = inactive,
        drawerStyle = next.style,
        drawerCapsules = next.capsules,
        drawerOpeningMode = next.openingMode,
        drawerAppearance = next.appearance,
    )
}
