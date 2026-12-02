package com.clma.app.data.ai.privacy

import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.ai.util.redactSecrets
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import javax.crypto.Mac
import javax.crypto.SecretKey

/** Generates request-only copies. This feature deliberately has no reverse mapping. */
internal class CloudTextMasker(
    scope: String,
    key: () -> SecretKey,
) {
    private val mac by lazy { Mac.getInstance("HmacSHA256").apply { init(key()) } }
    private val scopeBytes = scope.encodeToByteArray()
    private val tokens = mutableMapOf<Pair<String, String>, String>()

    fun mask(text: String): String =
        sensitiveText.replace(text) { match ->
            when {
                match.groups[1] != null -> match.value
                match.groups[2] != null -> token("EMAIL", match.value)
                match.groups[3] != null -> token("PHONE", match.value)
                else -> CREDENTIAL
            }
        }

    fun messages(messages: List<UIMessage>): List<UIMessage> =
        messages.map { message ->
            val parts = message.parts.map(::part)
            if (parts == message.parts) message else message.copy(parts = parts)
        }

    private fun part(part: UIMessagePart): UIMessagePart =
        when (part) {
            is UIMessagePart.Text -> {
                mask(part.text).let { if (it == part.text) part else part.copy(text = it) }
            }

            is UIMessagePart.Tool -> {
                val input = part.inputAsJsonObject()
                val maskedInput = maskJson(redactSecrets(input))
                val output =
                    part.output.map { item ->
                        if (item !is UIMessagePart.Text) {
                            item
                        } else {
                            val text = maskToolOutput(item.text)
                            if (text == item.text) item else item.copy(text = text)
                        }
                    }
                if (input == maskedInput && output == part.output) {
                    part
                } else {
                    part.copy(
                        input = if (input == maskedInput) part.input else maskedInput.toString(),
                        output = output,
                    )
                }
            }

            // Binary data and protocol-owned parts (signed reasoning, server tool replay, etc.)
            // are not editable text. Rewriting them here would break provider contracts.
            else -> {
                part
            }
        }

    private fun maskToolOutput(text: String): String {
        val first = text.firstOrNull { !it.isWhitespace() }
        if (first != '{' && first != '[') return mask(text)
        val value =
            try {
                Json.parseToJsonElement(text)
            } catch (_: IllegalArgumentException) {
                return mask(text)
            }
        val masked = maskJson(redactSecrets(value))
        return if (masked == value) text else masked.toString()
    }

    private fun maskJson(value: JsonElement): JsonElement =
        when (value) {
            is JsonObject -> JsonObject(value.mapValues { (_, item) -> maskJson(item) })
            is JsonArray -> JsonArray(value.map(::maskJson))
            is JsonPrimitive -> if (value.isString) JsonPrimitive(mask(value.content)) else value
        }

    private fun token(
        kind: String,
        value: String,
    ): String =
        tokens.getOrPut(kind to value) {
            // A keyed, scoped digest prevents trivial dictionary lookup of phone numbers and
            // keeps old request prefixes stable when the same conversation is sent again.
            mac.update(scopeBytes)
            mac.update(0.toByte())
            mac.update(kind.encodeToByteArray())
            mac.update(0.toByte())
            val hex = mac.doFinal(value.encodeToByteArray()).toHexString(endIndex = 12)
            "[CLMA_${kind}_$hex]"
        }

    private companion object {
        const val CREDENTIAL = "[CLMA_CREDENTIAL]"
        private const val PLACEHOLDER = """\[CLMA_(?:(?:EMAIL|PHONE)_[a-f0-9]{24}|CREDENTIAL)]"""
        private const val PRIVATE_KEY =
            """-----BEGIN (?:[A-Z0-9]+ )*PRIVATE KEY-----[\s\S]*?""" +
                """(?:-----END (?:[A-Z0-9]+ )*PRIVATE KEY-----|\z)"""
        private const val CREDENTIAL_PREFIXES =
            "sk-[A-Za-z0-9_-]{16,}|gh[pousr]_[A-Za-z0-9]{36,}|github_pat_[A-Za-z0-9_]{30,}|" +
                "xox[baprs]-[A-Za-z0-9-]{10,}|AIza[A-Za-z0-9_-]{35}|" +
                """eyJ[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]{6,}|(?i:Bearer|Basic)[ \t]+[A-Za-z0-9._~+/=-]{8,}"""

        // ASCII boundaries let the rules match identifiers next to Chinese prose.
        private const val EMAIL =
            """(?<![A-Za-z0-9._%+!-])[A-Za-z0-9._%+!-]{1,64}@[A-Za-z0-9.-]{1,253}\.[A-Za-z]{2,63}(?![A-Za-z0-9-])"""
        private const val PHONE = """(?<![0-9])(?:\+?86[ -]?)?1[3-9][0-9]{9}(?![0-9])"""
        private val sensitiveText =
            Regex(
                "($PLACEHOLDER)|$PRIVATE_KEY|(?<![A-Za-z0-9_])(?:$CREDENTIAL_PREFIXES)(?![A-Za-z0-9_])|" +
                    "($EMAIL)|($PHONE)",
            )
    }
}
