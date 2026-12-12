package com.clma.common.android

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Applied before diagnostics enter memory, disk or an export; never changes the live request. */
object DiagnosticRedactor {
    private const val MASK = "[REDACTED]"
    private val safeHeaders = setOf("content-type", "content-length", "accept", "date", "retry-after")
    private val sensitiveKey = Regex(
        "(?i).*(authorization|cookie|api.?key|token|secret|password|passwd|credential|private.?key|" +
            "email|phone|address|session).*",
    )
    private val credentials = Regex("(?i)\\b(Bearer|Basic)\\s+[^\\s,;\"']+")
    private val tokenAuthorization = Regex("""(?i)(\bauthorization["']?\s*[:=]\s*)Token\s+[^\s,;"']+""")
    private val apiKey = Regex("\\bsk-[A-Za-z0-9_-]{8,}")
    private val assignment = Regex(
        """(?i)(\b(?:[\w-]{0,64}(?:api[_-]?key|token|secret|password|passwd|authorization|cookie|email|phone|private[_-]?key)[\w-]{0,64})["']?\s*[=:]\s*)(?:"[^"\r\n]*"|'[^'\r\n]*'|[^\s&,;]+)""",
    )
    private val refreshOutcomes = setOf("success", "failed", "started")
    private val diagnosticTokenFields = setOf(
        "input_tokens", "output_tokens", "total_tokens", "cache_hit_tokens",
        "trigger_tokens", "estimated_tokens", "before_estimated_tokens", "after_estimated_tokens",
    )
    private val email = Regex("""(?<![A-Za-z0-9._%+!-])[A-Za-z0-9._%+!-]{1,64}@[A-Za-z0-9.-]{1,253}\.[A-Za-z]{2,63}""")
    private val phone = Regex(
        """(?<![\w.-])\+[1-9](?:[ .-]?[0-9]){7,14}(?![\w.-])|""" +
            """(?<![\w.-])(?:\+?[0-9][ .-]?)?(?:\([0-9]{2,4}\)[ .-]?|[0-9]{2,4}[ .-]?)""" +
            """[0-9]{3,4}[ .-]?[0-9]{4}(?![\w.-])|(?<![0-9])(?:\+?86[ -]?)?1[3-9][0-9]{9}(?![0-9])""",
    )
    private val token = Regex(
        """-----BEGIN (?:[A-Z0-9]+ )*PRIVATE KEY-----[\s\S]*?(?:-----END (?:[A-Z0-9]+ )*PRIVATE KEY-----|\z)|""" +
            """\b(?:gh[pousr]_[A-Za-z0-9]{36,}|github_pat_[A-Za-z0-9_]{30,}|xox[baprs]-[A-Za-z0-9-]{10,}|""" +
            """AIza[A-Za-z0-9_-]{35}|eyJ[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]{6,}|""" +
            """[0-9]{8,12}:[A-Za-z0-9_-]{30,40})\b""",
    )
    private val urls = Regex("https?://[^\\s<>\"']+")

    fun headers(headers: Map<String, String>): Map<String, String> = headers.entries.associate { (name, value) ->
        text(name) to if (name.lowercase() in safeHeaders) text(value) else MASK
    }

    /** Query values, user info and fragments may contain arbitrary credentials, not only named keys. */
    fun url(value: String): String {
        val parsed = value.toHttpUrlOrNull() ?: return "[URL omitted]"
        return parsed.newBuilder().username("").password("").query(null).fragment(null).apply {
            parsed.pathSegments.forEachIndexed { index, segment ->
                val safe = sensitiveText(segment)
                if (safe != segment) setPathSegment(index, safe)
            }
            parsed.queryParameterNames.forEach { addQueryParameter(sensitiveText(it), MASK) }
        }.build().toString()
    }

    private val tokenPrefixes = arrayOf(
        "ghp_", "gho_", "ghu_", "ghs_", "ghr_", "github_pat_",
        "xoxb-", "xoxa-", "xoxp-", "xoxr-", "xoxs-", "AIza", "eyJ",
    )

    fun text(value: String): String {
        // The URL regex is case sensitive; skip its full scan when no lowercase scheme is present.
        val withSafeUrls = if (value.contains("http://") || value.contains("https://")) {
            value.replace(urls) { url(it.value) }
        } else {
            value
        }
        return sensitiveText(withSafeUrls)
    }

    private fun sensitiveText(value: String): String {
        var current = value
        if (current.contains("Bearer", ignoreCase = true) || current.contains("Basic", ignoreCase = true)) {
            current = current.replace(credentials) { "${it.groupValues[1]} $MASK" }
        }
        if (current.contains("authorization", ignoreCase = true)) {
            current = current.replace(tokenAuthorization) { "${it.groupValues[1]}$MASK" }
        }
        if (current.contains("sk-")) {
            current = current.replace(apiKey, MASK)
        }
        if (hasTokenCandidate(current)) {
            current = current.replace(token, MASK)
        }
        if (current.indexOf('@') >= 0) {
            current = current.replace(email, MASK)
        }
        if (hasPhoneCandidate(current)) {
            current = current.replace(phone, MASK)
        }
        if (current.indexOf('=') >= 0 || current.indexOf(':') >= 0) {
            current = current.replace(assignment) {
                val key = it.groupValues[1].substringBefore('=').trim()
                val maskedValue = it.value.removePrefix(it.groupValues[1])
                when {
                    key in diagnosticTokenFields && (maskedValue.toLongOrNull() != null || maskedValue == "null" || maskedValue == "unreported") -> it.value
                    key == "token_refresh" && maskedValue in refreshOutcomes -> it.value
                    else -> "${it.groupValues[1]}$MASK"
                }
            }
        }
        return current
    }

    /** Cheap pre-checks: skip regex passes that cannot match, without changing the result. */
    private fun hasTokenCandidate(value: String): Boolean {
        if (value.contains("PRIVATE KEY")) return true
        if (tokenPrefixes.any { value.contains(it) }) return true
        var digits = 0
        for (i in value.indices) {
            val c = value[i]
            if (c in '0'..'9') {
                digits++
                if (digits in 8..12 && i + 1 < value.length && value[i + 1] == ':' && hasLongTail(value, i + 2)) return true
            } else {
                digits = 0
            }
        }
        return false
    }

    private fun hasLongTail(value: String, start: Int): Boolean {
        var count = 0
        var i = start
        while (i < value.length && count < 30) {
            val c = value[i]
            if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '-') {
                count++
                i++
            } else {
                break
            }
        }
        return count >= 30
    }

    private fun hasPhoneCandidate(value: String): Boolean {
        if (value.indexOf('+') >= 0 || value.indexOf('(') >= 0) return true
        var consecutiveDigits = 0
        var separatedDigits = 0
        var separators = 0
        for (c in value) {
            when {
                c in '0'..'9' -> {
                    consecutiveDigits++
                    separatedDigits++
                    separators = 0
                    if (consecutiveDigits >= 11 || separatedDigits >= 9) return true
                }
                c == ' ' || c == '.' || c == '-' -> {
                    consecutiveDigits = 0
                    separators++
                    if (separators > 1) separatedDigits = 0
                }
                else -> {
                    consecutiveDigits = 0
                    separatedDigits = 0
                    separators = 0
                }
            }
        }
        return false
    }

    /** Fail closed on non-JSON/malformed bodies; regex replacement alone cannot safely parse them. */
    fun body(value: String): String {
        if (value.startsWith("<omitted ") && value.endsWith(" bytes>")) return value
        val element = runCatching { Json.parseToJsonElement(value) }.getOrNull()
        // Partial or malformed bodies are dropped. A bare string or assignment is redacted as text.
        if (element == null) return "[Non-JSON body omitted]"
        if (element is JsonPrimitive && !element.isString) return text(value)
        return json(element).toString()
    }

    /** Streams can split secrets across events, so retain the structure and counters of complete events. */
    fun eventStream(value: String): String {
        val normalized = value.replace("\r\n", "\n").replace('\r', '\n')
        val end = normalized.lastIndexOf("\n\n")
        if (end < 0) return "[No complete events captured]"
        return normalized.substring(0, end).split("\n\n").mapNotNull { event ->
            val data = event.lineSequence().filter { it.startsWith("data:") }
                .joinToString("\n") { it.removePrefix("data:").removePrefix(" ") }
            when (data) {
                "" -> null
                "[DONE]" -> "data: [DONE]"
                else -> {
                    val element = runCatching { Json.parseToJsonElement(data) }.getOrNull()
                    element?.let { "data: ${redactJson(it, maskStreamStrings = true)}" }
                }
            }
        }.joinToString("\n\n")
    }

    fun json(value: JsonElement): JsonElement = redactJson(value, maskStreamStrings = false)

    private fun redactJson(value: JsonElement, maskStreamStrings: Boolean): JsonElement = when (value) {
        is JsonObject -> JsonObject(value.entries.associate { (key, item) ->
            text(key) to if (sensitiveKey.matches(key)) JsonPrimitive(MASK) else redactJson(item, maskStreamStrings)
        })
        is JsonArray -> JsonArray(value.map { redactJson(it, maskStreamStrings) })
        is JsonPrimitive -> if (maskStreamStrings && value.isString) {
            JsonPrimitive(MASK)
        } else {
            text(value.content).let { if (it == value.content) value else JsonPrimitive(it) }
        }
    }
}
