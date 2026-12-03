package com.clma.app.data.ai.privacy

import com.google.re2j.Pattern
import com.google.re2j.PatternSyntaxException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.DateTimeException
import java.time.LocalDate

@Serializable
enum class CloudMaskCategory {
    CREDENTIAL,
    EMAIL,
    PHONE,
    ID,
    BANK_CARD,
    LANDLINE,
    INTL_PHONE,
    US_SSN,
    PASSPORT,
    IBAN,
    IP_ADDRESS,
    ;

    companion object {
        val defaults = setOf(CREDENTIAL, EMAIL, PHONE)
    }
}

@Serializable
data class CloudTextMaskingRules(
    @Serializable(with = CloudMaskCategoriesSerializer::class)
    val categories: Set<CloudMaskCategory> = CloudMaskCategory.defaults,
    val customPatterns: String = "",
    val showContactsInChat: Boolean = true,
)

private object CloudMaskCategoriesSerializer : KSerializer<Set<CloudMaskCategory>> {
    private val names = SetSerializer(String.serializer())
    override val descriptor = names.descriptor

    override fun deserialize(decoder: Decoder): Set<CloudMaskCategory> =
        decoder.decodeSerializableValue(names).mapTo(mutableSetOf()) { name ->
            CloudMaskCategory.entries.firstOrNull { it.name == name } ?: return CloudMaskCategory.defaults
        }

    override fun serialize(encoder: Encoder, value: Set<CloudMaskCategory>) {
        encoder.encodeSerializableValue(names, value.mapTo(mutableSetOf()) { it.name })
    }
}

internal val internationalMaskCategories =
    setOf(
        CloudMaskCategory.INTL_PHONE,
        CloudMaskCategory.US_SSN,
        CloudMaskCategory.PASSPORT,
        CloudMaskCategory.IBAN,
        CloudMaskCategory.IP_ADDRESS,
    )

internal val chatRestorableMaskCategories = internationalMaskCategories + setOf(CloudMaskCategory.EMAIL, CloudMaskCategory.PHONE)

internal const val MAX_CUSTOM_PATTERN_CHARS = 4_096

internal class InvalidCloudMaskPattern(
    val line: Int,
) : IllegalArgumentException("Invalid masking rule on line $line; request not sent")

/** RE2/J avoids unbounded backtracking on large or untrusted tool output. */
internal fun compileCloudMaskPatterns(source: String): List<Pattern> {
    if (source.length > MAX_CUSTOM_PATTERN_CHARS) throw InvalidCloudMaskPattern(1)
    return buildList {
        source.lineSequence().forEachIndexed { index, raw ->
            val expression = raw.trim()
            if (expression.isEmpty()) return@forEachIndexed
            if (size == 12 || expression.length > 256) throw InvalidCloudMaskPattern(index + 1)
            try {
                add(Pattern.compile(expression))
            } catch (_: PatternSyntaxException) {
                throw InvalidCloudMaskPattern(index + 1)
            }
        }
    }
}

internal fun isMainlandId(value: String): Boolean {
    val birth = value.substring(6, 14)
    try {
        LocalDate.of(birth.substring(0, 4).toInt(), birth.substring(4, 6).toInt(), birth.substring(6, 8).toInt())
    } catch (_: DateTimeException) {
        return false
    }
    val sum = idWeights.indices.sumOf { (value[it] - '0') * idWeights[it] }
    return value.last().uppercaseChar() == "10X98765432"[sum % 11]
}

private val idWeights = intArrayOf(7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2)

internal fun isCardNumber(value: String): Boolean {
    if (value.first() == '0') return false
    val sum =
        value
            .reversed()
            .mapIndexed { index, ch ->
                val n = (ch - '0') * if (index % 2 == 0) 1 else 2
                if (n > 9) n - 9 else n
            }.sum()
    return sum % 10 == 0
}

internal fun isUsSsn(value: String): Boolean {
    val area = value.take(3).toInt()
    return area in 1..899 && area != 666 && value.substring(4, 6) != "00" && !value.endsWith("0000")
}

internal fun isIban(value: String): Boolean {
    val compact = value.replace(" ", "").uppercase()
    if (compact.length !in 15..34) return false
    if (compact.substring(2, 4).toInt() !in 2..98) return false
    var remainder = 0
    for (ch in compact.drop(4) + compact.take(4)) {
        remainder = if (ch in '0'..'9') (remainder * 10 + (ch - '0')) % 97 else (remainder * 100 + (ch - 'A' + 10)) % 97
    }
    return remainder == 1
}

internal fun isIpAddress(value: String): Boolean {
    if (':' !in value) return isIpv4(value)
    val compression = value.indexOf("::")
    val groups =
        if (compression < 0) {
            value.split(':')
        } else {
            val left = value.substring(0, compression)
            val right = value.substring(compression + 2)
            if ('.' in left) return false
            val before = if (left.isEmpty()) emptyList() else left.split(':')
            val after = if (right.isEmpty()) emptyList() else right.split(':')
            before + after
        }
    val hasIpv4Tail = groups.lastOrNull()?.contains('.') == true
    if (hasIpv4Tail && !isIpv4(groups.last())) return false
    val hexGroups = if (hasIpv4Tail) groups.dropLast(1) else groups
    if (hexGroups.any { it.length !in 1..4 || !it.all { ch -> ch in '0'..'9' || ch.lowercaseChar() in 'a'..'f' } }) return false
    val units = hexGroups.size + if (hasIpv4Tail) 2 else 0
    return if (compression < 0) units == 8 else units < 8
}

private fun isIpv4(value: String): Boolean =
    value.split('.').let { octets -> octets.size == 4 && octets.all { (it.toIntOrNull() ?: -1) in 0..255 } }
