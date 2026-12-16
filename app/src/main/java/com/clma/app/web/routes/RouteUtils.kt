package com.clma.app.web.routes

import com.clma.app.web.BadRequestException
import kotlin.uuid.Uuid

/**
 * Parses a request value (path/query parameter or JSON id) as a UUID.
 * A missing value reports "Missing <name>", an unparsable one "Invalid <name>", both as HTTP 400.
 */
internal fun String?.toUuid(name: String = "id"): Uuid {
    val raw = this ?: throw BadRequestException("Missing $name")
    return Uuid.parseOrNull(raw) ?: throw BadRequestException("Invalid $name")
}
