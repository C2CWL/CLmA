package com.clma.app.web.routes

import android.content.Context
import com.clma.app.utils.computeAIIconByName
import com.clma.app.web.BadRequestException
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.server.response.header
import io.ktor.server.response.respondOutputStream
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route

/**
 * GET /api/ai-icon?name=<provider or model name> (no authentication required).
 *
 * Serves the bundled icon from assets/icons when the name maps to one; otherwise, or when that
 * asset cannot be delivered, answers with a generated SVG showing the first letter of the name.
 */
fun Route.aiIconRoutes(context: Context) {
    route("/ai-icon") {
        get {
            val requestedName = call.request.queryParameters["name"]?.trim().orEmpty()
            if (requestedName.isEmpty()) throw BadRequestException("Missing name")

            val iconFile = computeAIIconByName(requestedName)
            val delivered = iconFile != null && runCatching {
                context.assets.open("icons/$iconFile").use { stream ->
                    call.response.header(HttpHeaders.CacheControl, "public, max-age=86400")
                    call.response.header(HttpHeaders.ContentType, iconContentType(iconFile).toString())
                    call.respondOutputStream { stream.copyTo(this) }
                }
            }.isSuccess
            if (delivered) return@get

            call.response.header(HttpHeaders.CacheControl, "public, max-age=3600")
            call.respondText(letterIconSvg(requestedName), ContentType.Image.SVG)
        }
    }
}

private fun iconContentType(path: String): ContentType =
    when (path.substringAfterLast('.', missingDelimiterValue = "").lowercase()) {
        "svg" -> ContentType.Image.SVG
        "png" -> ContentType.Image.PNG
        "jpg", "jpeg" -> ContentType.Image.JPEG
        "webp" -> ContentType("image", "webp")
        else -> ContentType.Application.OctetStream
    }

internal fun letterIconSvg(name: String): String {
    val letter = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "A"
    val safeLetter = buildString {
        for (ch in letter) {
            append(
                when (ch) {
                    '&' -> "&amp;"
                    '<' -> "&lt;"
                    '>' -> "&gt;"
                    '"' -> "&quot;"
                    '\'' -> "&apos;"
                    else -> ch.toString()
                }
            )
        }
    }
    return listOf(
        "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"64\" height=\"64\" viewBox=\"0 0 64 64\">",
        "  <rect x=\"0\" y=\"0\" width=\"64\" height=\"64\" rx=\"32\" fill=\"#E9EAEE\"/>",
        "  <text x=\"32\" y=\"36\" font-family=\"system-ui, sans-serif\" font-size=\"24\" font-weight=\"600\" text-anchor=\"middle\" fill=\"#4E5969\">$safeLetter</text>",
        "</svg>",
    ).joinToString("\n")
}
