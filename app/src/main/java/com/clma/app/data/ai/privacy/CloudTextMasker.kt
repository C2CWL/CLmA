package com.clma.app.data.ai.privacy

import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.ai.util.redactSecrets
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import javax.crypto.Mac
import javax.crypto.SecretKey

/** Generates request-only copies and collects contact aliases separately for chat rendering. */
internal class CloudTextMasker(
    scope: String,
    private val rules: CloudTextMaskingRules = CloudTextMaskingRules(),
    key: () -> SecretKey,
) {
    private val mac by lazy { Mac.getInstance("HmacSHA256").apply { init(key()) } }
    private val scopeBytes = scope.encodeToByteArray()
    private val tokens = mutableMapOf<Pair<CloudMaskCategory, String>, String>()

    private val customPatterns = compileCloudMaskPatterns(rules.customPatterns)
    private val contacts = mutableMapOf<String, String>()

    var maskingHits = 0L
        private set

    fun contactAliases(): Map<String, String> = contacts.toMap()

    fun mask(text: String): String {
        val matches = ArrayList<Hit>()

        fun add(
            start: Int,
            end: Int,
            kind: CloudMaskCategory?,
        ) {
            check(matches.size < 65_536) { "Too many masking matches; request not sent" }
            matches.add(Hit(start, end, kind))
        }
        val existing = placeholder.findAll(text).map { it.range }.toList()
        if (CloudMaskCategory.CREDENTIAL in rules.categories) {
            CloudCredentialFields.findIn(text) { range ->
                if (!existing.containsRange(range)) add(range.first, range.last + 1, CloudMaskCategory.CREDENTIAL)
            }
        }
        for ((category, pattern) in builtInPatterns) {
            if (category !in rules.categories) continue
            pattern.findAll(text).forEach { match ->
                val group = if (category == CloudMaskCategory.PASSPORT || category == CloudMaskCategory.IBAN) 1 else 0
                val candidate = match.groups[group]!!
                val value = candidate.value
                val accepted =
                    when (category) {
                        CloudMaskCategory.ID -> value.takeIf(::isMainlandId)
                        CloudMaskCategory.BANK_CARD -> value.takeIf { isCardNumber(it.filter(Char::isDigit)) }
                        CloudMaskCategory.INTL_PHONE -> value.takeUnless { mainlandMobile.matches(it.filter(Char::isDigit)) }
                        CloudMaskCategory.US_SSN -> value.takeIf(::isUsSsn)
                        CloudMaskCategory.IBAN -> ibanPrefix(value)
                        CloudMaskCategory.IP_ADDRESS -> value.takeIf(::isIpAddress)
                        else -> value
                    }
                if (accepted != null) {
                    val range = candidate.range.first until candidate.range.first + accepted.length
                    if (!existing.containsRange(range)) add(range.first, range.last + 1, category)
                }
            }
        }
        customPatterns.forEach { pattern ->
            val matcher = pattern.matcher(text)
            while (matcher.find()) {
                val range = matcher.start() until matcher.end()
                if (!range.isEmpty() && !existing.containsRange(range)) add(range.first, range.last + 1, null)
            }
        }
        if (matches.isEmpty()) return text
        matches.sortWith(compareBy(Hit::start, Hit::end))
        // Merge overlapping detections, never leaving the tail of a partially masked identifier.
        return buildString(text.length) {
            var cursor = 0
            var index = 0
            while (index < matches.size) {
                val first = matches[index++]
                var end = first.end
                var kind = first.kind
                var enclosing = first
                var hasInternational = first.kind?.let(internationalMaskCategories::contains) == true
                var hasCustom = first.kind == null
                var hasCredential = first.kind == CloudMaskCategory.CREDENTIAL
                while (index < matches.size && matches[index].start < end) {
                    val next = matches[index++]
                    if (next.start != first.start || next.end != end || next.kind != kind) kind = null
                    if (next.start == first.start && next.end > enclosing.end) enclosing = next
                    hasInternational = hasInternational || next.kind?.let(internationalMaskCategories::contains) == true
                    hasCustom = hasCustom || next.kind == null
                    hasCredential = hasCredential || next.kind == CloudMaskCategory.CREDENTIAL
                    end = maxOf(end, next.end)
                }
                // Never create a restorable alias for a credential, even when its value looks like a contact.
                if (hasCredential && !hasCustom) {
                    kind = CloudMaskCategory.CREDENTIAL
                } else if (hasInternational && !hasCustom && enclosing.end == end) {
                    kind = enclosing.kind
                }
                maskingHits++
                append(text, cursor, first.start)
                val original = text.substring(first.start, end)
                append(
                    when (kind) {
                        CloudMaskCategory.CREDENTIAL -> CREDENTIAL
                        null -> if (placeholder.matches(original)) original else CUSTOM
                        else -> token(kind, original)
                    },
                )
                cursor = end
            }
            append(text, cursor, text.length)
        }
    }

    private data class Hit(
        val start: Int,
        val end: Int,
        val kind: CloudMaskCategory?,
    )

    private fun List<IntRange>.containsRange(range: IntRange): Boolean {
        val index = indexOverlapping(range.first..range.first)
        return index >= 0 && this[index].last >= range.last
    }

    private fun List<IntRange>.indexOverlapping(range: IntRange): Int =
        binarySearch { span ->
            when {
                span.last < range.first -> -1
                span.first > range.last -> 1
                else -> 0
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
                val maskedInput = maskJson(redactKeyedSecrets(input))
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
        val masked = maskJson(redactKeyedSecrets(value))
        return if (masked == value) text else masked.toString()
    }

    private fun redactKeyedSecrets(value: JsonElement): JsonElement =
        if (CloudMaskCategory.CREDENTIAL in rules.categories) redactSecrets(value) else value

    private fun maskJson(value: JsonElement): JsonElement =
        when (value) {
            is JsonObject -> {
                // MCP headers can also arrive as a list of {name, value} pairs.
                val field = (value["name"] as? JsonPrimitive)?.content
                val sensitivePair = field != null && CloudCredentialFields.isSensitive(field)
                JsonObject(
                    value.mapValues { (name, item) ->
                        val sensitive = (name == "value" && sensitivePair) || CloudCredentialFields.isSensitive(name)
                        if (CloudMaskCategory.CREDENTIAL in rules.categories && sensitive && item != JsonNull) {
                            JsonPrimitive("***")
                        } else {
                            maskJson(item)
                        }
                    },
                )
            }

            is JsonArray -> {
                JsonArray(value.map(::maskJson))
            }

            is JsonPrimitive -> {
                val original = value.content
                // Keep non-matching JSON values typed; a detected numeric identifier becomes a string placeholder.
                val masked = if (value.isString || original.firstOrNull()?.let { it in '0'..'9' } == true) mask(original) else original
                if (masked == original) value else JsonPrimitive(masked)
            }
        }

    private fun token(
        kind: CloudMaskCategory,
        value: String,
    ): String =
        tokens.getOrPut(kind to value) {
            // A keyed, scoped digest prevents trivial dictionary lookup of phone numbers and
            // keeps old request prefixes stable when the same conversation is sent again.
            mac.update(scopeBytes)
            mac.update(0.toByte())
            mac.update(kind.name.encodeToByteArray())
            mac.update(0.toByte())
            val hex = mac.doFinal(value.encodeToByteArray()).toHexString(endIndex = 12)
            "[CLMA_${kind}_$hex]".also { marker ->
                if (rules.showContactsInChat && kind in chatRestorableMaskCategories) {
                    contacts[marker] = value
                }
            }
        }

    private companion object {
        const val CREDENTIAL = "[CLMA_CREDENTIAL]"
        const val CUSTOM = "[CLMA_CUSTOM]"
        private val tokenKinds = CloudMaskCategory.entries.filter { it != CloudMaskCategory.CREDENTIAL }.joinToString("|")
        private val placeholder = Regex("""\[CLMA_(?:(?:$tokenKinds)_[a-f0-9]{24}|CREDENTIAL|CUSTOM)]""")
        private const val PRIVATE_KEY =
            """-----BEGIN (?:[A-Z0-9]+ )*PRIVATE KEY-----[\s\S]*?""" +
                """(?:-----END (?:[A-Z0-9]+ )*PRIVATE KEY-----|\z)"""
        private const val CREDENTIAL_PREFIXES =
            "sk-[A-Za-z0-9_-]{16,}|xai-[A-Za-z0-9_-]{16,}|gh[pousr]_[A-Za-z0-9]{36,}|github_pat_[A-Za-z0-9_]{30,}|" +
                "xox[baprs]-[A-Za-z0-9-]{10,}|AIza[A-Za-z0-9_-]{35}|" +
                "(?:AKIA|ASIA|AGPA|AIDA|AROA|ANPA|ANVA|AIPA|ABIA|ACCA|A3T[A-Z0-9])[A-Z0-9]{16}|" +
                "xapp-[A-Za-z0-9-]{10,}|(?:[srp]k_(?:live|test)_|whsec_)[A-Za-z0-9]{16,}|" +
                """(?i:https?://)?hooks\.slack\.com/services/[A-Za-z0-9]+/[A-Za-z0-9]+/[A-Za-z0-9_-]+|""" +
                """eyJ[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]{6,}|(?i:Bearer|Basic)[ \t]+[A-Za-z0-9._~+/=-]{8,}"""

        private const val LABELED_CREDENTIALS =
            """(?i:aws(?:_secret_access_key|[ \t]+secret(?:[ \t]+access[ \t]+key)?))["']?(?:[ \t]*[:=][ \t]*|[ \t]+)["']?""" +
                """[A-Za-z0-9/+=]{40}(?![A-Za-z0-9/+=])|""" +
                """(?i:AccountKey)[ \t]*=[ \t]*[A-Za-z0-9+/]{40,}={0,2}(?![A-Za-z0-9+/=])|""" +
                """(?i:SharedAccessSignature)[ \t]*=[ \t]*(?:\?)?""" +
                """(?=(?:[A-Za-z0-9%&=+./:_~-]{0,1024}&)?(?i:sig=)[A-Za-z0-9%+/_~-])[A-Za-z0-9%&=+./:_~-]+"""

        // ASCII boundaries let the rules match identifiers next to Chinese prose.
        private const val EMAIL =
            """(?<![A-Za-z0-9._%+!-])[A-Za-z0-9._%+!-]{1,64}@[A-Za-z0-9.-]{1,253}\.[A-Za-z]{2,63}(?![A-Za-z0-9-])"""
        private const val PHONE =
            """(?<![0-9])(?:\+86[ .-]?1[ .-]?[3-9](?:[ .-]?[0-9]){9}(?![0-9]|[.-][0-9])|""" +
                """(?:86[ .-]?)?1[3-9][0-9][ .-][0-9]{4}[ .-][0-9]{4}(?![0-9]|[.-][0-9])|""" +
                """(?:\+?86[ -]?)?1[3-9][0-9]{9}(?![0-9]))"""
        private const val BANK_CARD =
            """(?<![0-9])[1-9](?:[0-9]{15,18}|[0-9]{3}(?:[ -][0-9]{4}){3}(?:[ -]?[0-9]{3})?)(?![0-9])"""
        private val mainlandMobile = Regex("861[3-9][0-9]{9}")
        private const val INTL_PHONE = """(?<![0-9+])\+[1-9](?:[ .-]?[0-9]){7,14}(?![0-9]|[ .-][0-9])"""
        private const val US_SSN = """(?<![0-9])[0-9]{3}[- ][0-9]{2}[- ][0-9]{4}(?![0-9])"""
        private const val PASSPORT =
            """(?:(?<![A-Za-z0-9_])(?i:passport)(?=[ \t:：#=])(?:[ \t]+(?i:number|no\.?))?|护照(?:号码|号)?)""" +
                """[ \t]{0,16}(?:[:：#=][ \t]{0,16})?((?=[A-Za-z0-9]{0,8}[0-9])[A-Za-z0-9]{6,9})(?![A-Za-z0-9])"""
        // Look ahead so trailing prose or the next IBAN remains available as a separate match.
        private const val IBAN =
            """(?<![A-Za-z0-9])(?=((?i:[A-Z]{2}[0-9]{2}(?:[A-Z0-9]{11,30}|(?: [A-Z0-9]{4}){2,7}""" +
                """(?: [A-Z0-9]{1,4})?)))(?![A-Za-z0-9]))"""
        private const val IPV4 = """[0-9]{1,3}(?:\.[0-9]{1,3}){3}"""
        private const val IPV6 =
            """(?=[0-9A-Fa-f]{0,4}:)(?:[0-9A-Fa-f:]{1,36}:$IPV4|[0-9A-Fa-f:]{2,39})"""
        private const val IP_ADDRESS =
            """(?<![A-Za-z0-9_:])(?<![0-9]\.)(?:$IPV6(?!:)|$IPV4)(?![A-Za-z0-9_]|\.[0-9])"""

        private fun ibanPrefix(value: String): String? {
            var prefix = value
            while (prefix.length >= 15) {
                if (isIban(prefix)) return prefix
                prefix = prefix.substringBeforeLast(' ', "")
            }
            return null
        }

        private val builtInPatterns =
            mapOf(
                CloudMaskCategory.CREDENTIAL to
                    Regex("$PRIVATE_KEY|(?<![A-Za-z0-9_])(?:(?:$CREDENTIAL_PREFIXES)(?![A-Za-z0-9_])|$LABELED_CREDENTIALS)"),
                CloudMaskCategory.IBAN to Regex(IBAN),
                CloudMaskCategory.US_SSN to Regex(US_SSN),
                CloudMaskCategory.PASSPORT to Regex(PASSPORT),
                CloudMaskCategory.EMAIL to Regex(EMAIL),
                CloudMaskCategory.INTL_PHONE to Regex(INTL_PHONE),
                CloudMaskCategory.PHONE to Regex(PHONE),
                CloudMaskCategory.ID to Regex("""(?<![0-9])[1-9][0-9]{5}(?:19|20)[0-9]{9}[0-9Xx](?![0-9Xx])"""),
                CloudMaskCategory.BANK_CARD to Regex(BANK_CARD),
                CloudMaskCategory.LANDLINE to Regex("""(?<![0-9])(?:0[0-9]{2,3}[- ]?[1-9][0-9]{6,7})(?![0-9])"""),
                CloudMaskCategory.IP_ADDRESS to Regex(IP_ADDRESS),
            )
    }
}
