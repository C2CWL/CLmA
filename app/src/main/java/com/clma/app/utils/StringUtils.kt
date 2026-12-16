package com.clma.app.utils

import org.apache.commons.text.StringEscapeUtils
import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.abs

fun String.urlEncode(): String = URLEncoder.encode(this, "UTF-8")

fun String.urlDecode(): String = URLDecoder.decode(this, "UTF-8")

@OptIn(ExperimentalEncodingApi::class)
fun String.base64Encode(): String = Base64.Default.encode(toByteArray(Charsets.UTF_8))

@OptIn(ExperimentalEncodingApi::class)
fun String.base64Decode(): String = String(Base64.Default.decode(this))

fun String.escapeHtml(): String = StringEscapeUtils.escapeHtml4(this)

fun String.unescapeHtml(): String = StringEscapeUtils.unescapeHtml4(this)

fun Number.toFixed(digits: Int = 0): String = String.format("%.${digits}f", this)

fun Float.toFixed(digits: Int = 0): String = (this as Number).toFixed(digits)

fun Double.toFixed(digits: Int = 0): String = (this as Number).toFixed(digits)

fun String.applyPlaceholders(vararg placeholders: Pair<String, String>): String =
    placeholders.fold(this) { text, (name, value) -> text.replace("{$name}", value) }

private val sizeUnits = listOf("KB", "MB", "GB", "TB")

fun Long.fileSizeToString(): String {
    if (this < 1024) return "$this B"

    var amount = this / 1024.0
    var unit = 0
    while (amount >= 1024 && unit < sizeUnits.lastIndex) {
        amount /= 1024.0
        unit++
    }
    val precision = when {
        amount >= 100 -> 0
        amount >= 10 -> 1
        else -> 2
    }
    return String.format("%.${precision}f %s", amount, sizeUnits[unit])
}

fun Int.formatNumber(): String {
    val magnitude = abs(this)
    val (value, suffix) = when {
        magnitude < 1_000 -> return toString()
        magnitude < 1_000_000 -> magnitude / 1_000.0 to "K"
        magnitude < 1_000_000_000 -> magnitude / 1_000_000.0 to "M"
        else -> magnitude / 1_000_000_000.0 to "B"
    }
    val sign = if (this < 0) "-" else ""
    val whole = value.toInt()
    val number = if (value == whole.toDouble()) whole.toString() else value.toFixed(1)
    return sign + number + suffix
}

private val quotePairs = listOf("“”", "‘’", "\"\"", "''", "「」", "『』")

fun String.extractQuotedContent(): List<String> {
    val contents = mutableListOf<String>()
    for (pair in quotePairs) {
        var start = indexOf(pair[0])
        while (start >= 0) {
            val end = indexOf(pair[1], start + 1)
            if (end < 0) break
            val inner = substring(start + 1, end)
            if (inner.isNotBlank()) contents.add(inner)
            start = indexOf(pair[0], end + 1)
        }
    }
    return contents
}

fun String.extractQuotedContentAsText(separator: String = "\n"): String? =
    extractQuotedContent().takeIf { it.isNotEmpty() }?.joinToString(separator)

private val parenthesized = Regex("""\([^)]*\)|（[^）]*）""")

fun String.removeBracketedContent(): String? =
    replace(parenthesized, "").trim().takeIf { it.isNotBlank() }
