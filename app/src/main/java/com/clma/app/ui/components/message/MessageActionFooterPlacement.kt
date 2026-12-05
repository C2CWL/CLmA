package com.clma.app.ui.components.message

internal data class MessageActionFooterPlacement(
    val height: Int,
    val actionsTop: Int,
    val usageTop: Int,
)

internal fun messageActionFooterPlacement(
    width: Int,
    actionsWidth: Int,
    actionsHeight: Int,
    usageWidth: Int,
    usageHeight: Int,
    gap: Int,
): MessageActionFooterPlacement {
    if (usageWidth == 0 || usageHeight == 0) {
        return MessageActionFooterPlacement(actionsHeight, 0, 0)
    }
    if (actionsWidth > width - usageWidth - gap) {
        val usageTop = actionsHeight + gap
        return MessageActionFooterPlacement(usageTop + usageHeight, 0, usageTop)
    }
    val height = maxOf(actionsHeight, usageHeight)
    return MessageActionFooterPlacement(
        height = height,
        actionsTop = (height - actionsHeight) / 2,
        usageTop = (height - usageHeight) / 2,
    )
}
