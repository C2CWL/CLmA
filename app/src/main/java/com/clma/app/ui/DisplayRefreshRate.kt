package com.clma.app.ui

import android.app.Activity
import android.os.Build

internal data class RefreshMode(
    val modeId: Int,
    val physicalWidth: Int,
    val physicalHeight: Int,
    val refreshRate: Float,
)

internal fun highestRefreshModeId(modes: List<RefreshMode>, width: Int, height: Int): Int? =
    modes.filter { it.physicalWidth == width && it.physicalHeight == height }
        .maxByOrNull { it.refreshRate }?.modeId

fun requestHighestRefreshRate(activity: Activity) {
    runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.display ?: return
        } else {
            @Suppress("DEPRECATION")
            activity.windowManager.defaultDisplay
        }
        val current = display.mode
        val modes = display.supportedModes.map {
            RefreshMode(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate)
        }
        val id = highestRefreshModeId(modes, current.physicalWidth, current.physicalHeight) ?: return
        val window = activity.window
        window.attributes = window.attributes.apply {
            preferredDisplayModeId = id
            preferredRefreshRate = modes.first { it.modeId == id }.refreshRate
        }
    }
}
