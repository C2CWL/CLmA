package com.clma.app.data.ai.privacy

import com.google.re2j.Pattern
import com.google.re2j.PatternSyntaxException
import kotlinx.serialization.Serializable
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
    ;

    companion object {
        val defaults = setOf(CREDENTIAL, EMAIL, PHONE)
    }
}

@Serializable
data class CloudTextMaskingRules(
    val categories: Set<CloudMaskCategory> = CloudMaskCategory.defaults,
    val customPatterns: String = "",
    val showContactsInChat: Boolean = true,
)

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
