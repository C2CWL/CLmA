package com.clma.app.data.datastore

/** Input-bar model logo size (DisplaySetting.inputModelIconSizeDp), in dp. */
const val DEFAULT_INPUT_MODEL_ICON_SIZE_DP = 26
const val MIN_INPUT_MODEL_ICON_SIZE_DP = 12
const val MAX_INPUT_MODEL_ICON_SIZE_DP = 48

/** Out-of-range values (typed or from old/edited backups) are pulled back to the nearest bound. */
fun clampInputModelIconSizeDp(sizeDp: Int): Int =
    sizeDp.coerceIn(MIN_INPUT_MODEL_ICON_SIZE_DP, MAX_INPUT_MODEL_ICON_SIZE_DP)

fun clampInputModelIconSizeDp(sizeDp: Float): Int =
    if (sizeDp.isNaN()) DEFAULT_INPUT_MODEL_ICON_SIZE_DP
    else Math.round(sizeDp).coerceIn(MIN_INPUT_MODEL_ICON_SIZE_DP, MAX_INPUT_MODEL_ICON_SIZE_DP)
