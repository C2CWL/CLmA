package com.clma.ai.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.abs

/** Reasoning effort choices. [budgetTokens] is the token budget sent to providers that use one; [effort] is the name used by providers that take an effort string. */
@Serializable
enum class ReasoningLevel(
    val budgetTokens: Int,
    val effort: String,
) {
    @SerialName("off")
    OFF(budgetTokens = 0, effort = "none"),

    @SerialName("auto")
    AUTO(budgetTokens = -1, effort = "auto"),

    @SerialName("low")
    LOW(budgetTokens = 1_000, effort = "low"),

    @SerialName("medium")
    MEDIUM(budgetTokens = 2_000, effort = "medium"),

    @SerialName("high")
    HIGH(budgetTokens = 8_000, effort = "high"),

    @SerialName("xhigh")
    XHIGH(budgetTokens = 16_000, effort = "xhigh"),

    @SerialName("max")
    MAX(budgetTokens = 32_000, effort = "max"),
    ;

    val isEnabled: Boolean
        get() = this != OFF

    companion object {
        /** Level whose budget is closest to [budgetTokens]; null means AUTO. Ties go to the level declared first. */
        fun fromBudgetTokens(budgetTokens: Int?): ReasoningLevel {
            val target = budgetTokens ?: AUTO.budgetTokens
            return entries.minBy { abs(it.budgetTokens - target) }
        }
    }
}
