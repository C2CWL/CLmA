package com.clma.app.data.datastore

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How the conversation sidebar enters on compact layouts, independent of its visual style. */
@Serializable
enum class DrawerOpeningMode {
    @SerialName("overlay")
    OVERLAY,

    @SerialName("push")
    PUSH,
}
