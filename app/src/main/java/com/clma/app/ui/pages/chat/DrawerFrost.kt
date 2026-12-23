package com.clma.app.ui.pages.chat

import com.clma.app.data.datastore.DrawerAppearance
import com.clma.app.ui.components.ui.FrostedPlateSpec
import com.clma.app.ui.components.ui.frostedPlateSpec

/** Blur the wallpaper once for the whole drawer. Nested cards must not sample the
 * original wallpaper again: doing so bypasses the panel tint below the text. */
internal fun drawerFrostedPlateSpec(
    photoShown: Boolean,
    sdkInt: Int,
    appearance: DrawerAppearance,
): FrostedPlateSpec? {
    val opacity = appearance.panelOpacity
    if (opacity == 1f) return null
    return frostedPlateSpec(photoShown, sdkInt)?.copy(tintAlpha = opacity, blurRadiusDp = 24f)
}
