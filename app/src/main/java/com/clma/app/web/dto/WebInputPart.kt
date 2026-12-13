package com.clma.app.web.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Input only. Clients cannot supply arbitrary URIs, metadata, or tool state. */
@Serializable
sealed interface WebInputPart {
    @Serializable
    @SerialName("text")
    data class Text(val text: String) : WebInputPart

    @Serializable
    @SerialName("upload")
    data class Upload(val fileId: Long) : WebInputPart

    @Serializable
    @SerialName("retained_attachment")
    data class RetainedAttachment(val index: Int) : WebInputPart
}
