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

/** 低于这个刷新率的模式（比如 30Hz）卡顿太明显，省电时也不选。 */
internal const val MIN_STANDARD_REFRESH_RATE = 55f

/** 省电模式：同分辨率下最低的「标准」刷新率（一般是 60Hz）；找不到就返回 null，交给系统决定。 */
internal fun lowestStandardRefreshModeId(modes: List<RefreshMode>, width: Int, height: Int): Int? =
    modes.filter {
        it.physicalWidth == width && it.physicalHeight == height && it.refreshRate >= MIN_STANDARD_REFRESH_RATE
    }.minByOrNull { it.refreshRate }?.modeId

fun requestHighestRefreshRate(activity: Activity) = applyRefreshRatePolicy(activity, powerSaving = false)

/** 普通模式请求最高刷新率；省电模式请求最低标准刷新率（找不到合适的就清掉偏好，让系统决定）。 */
fun applyRefreshRatePolicy(activity: Activity, powerSaving: Boolean) {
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
        val id = if (powerSaving) {
            lowestStandardRefreshModeId(modes, current.physicalWidth, current.physicalHeight)
        } else {
            highestRefreshModeId(modes, current.physicalWidth, current.physicalHeight)
        }
        val window = activity.window
        window.attributes = window.attributes.apply {
            if (id == null) {
                preferredDisplayModeId = 0
                preferredRefreshRate = 0f
            } else {
                preferredDisplayModeId = id
                preferredRefreshRate = modes.first { it.modeId == id }.refreshRate
            }
        }
    }
}
