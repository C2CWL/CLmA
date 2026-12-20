package com.clma.app.data.ai.compaction.tomc

import kotlin.math.ceil

/**
 * Android adaptation of TOMC2AgentCompiler's source-linked agent memory pipeline.
 * Reference: ZipengWu365/TOMC @ 3578ead2163a5729506f526cd5ebdfb91bb8c82c,
 * src/tomc/_vendor/tomc2.py (MIT; see docs/tomc-android.md).
 *
 * Deliberate differences: CJK-aware retrieval, complete records only (never clip a SHA or error),
 * no inferred success/next-action claims, and a conservative character token estimate. This is
 * not a byte-compatible port of TOMC's structured QA compiler or its full Python API.
 */
internal object TomcAgentCompiler {
    data class Source(
        val id: String,
        val role: String,
        val text: String,
        val stateLines: Set<Int>? = null,
    )
    data class Result(val text: String, val kept: Int, val omitted: Int)
    private data class Unit(val source: Source, val line: Int, val text: String)

    private val requirement = Regex("must|should|required|goal|task|决定|要求|禁止|必须|目标|不要", RegexOption.IGNORE_CASE)
    private val error = Regex("error|exception|failed|failure|traceback|失败|报错|错误|未通过", RegexOption.IGNORE_CASE)
    private val attempt = Regex("tried|patched|revert|rolled.back|尝试|修改|回滚|已完成|未完成|待办|下一步", RegexOption.IGNORE_CASE)
    private val verifier = Regex("pytest|gradle|npm test|cargo test|git diff|测试|验证|检查", RegexOption.IGNORE_CASE)
    private val entity = Regex("[\\w./-]+\\.(?:kt|kts|java|py|xml|md|json|yaml|yml|toml)|\\b[0-9a-f]{40}\\b", RegexOption.IGNORE_CASE)

    // Provider-independent safety estimate, NOT provider billing tokens. CJK/emoji cost more.
    fun estimate(text: String): Int = ceil(text.sumOf {
        if (it.code > 0x7f) 1.0 else 0.35
    }).toInt()

    fun compile(sources: List<Source>, query: String, budgetTokens: Int): Result {
        if (budgetTokens <= 0) return Result("", 0, sources.size)
        return Index().apply { sources.forEach(::append) }.compile(query, budgetTokens)
    }

    internal class Index {
        private val units = mutableListOf<Unit>()
        private val slots = hashMapOf<Pair<String, String>, Int>()
        private val latest = mutableListOf<Int>()
        private val slotByUnit = mutableListOf<Int>()
        private val index = TomcBm25(emptyList())
        private val state = TomcCurrentState()

        fun append(source: Source) {
            source.text.lineSequence().forEachIndexed { line, text ->
                val trimmed = text.trim()
                if (trimmed.isBlank()) return@forEachIndexed
                val position = units.size
                units += Unit(source, line + 1, trimmed)
                val slot = slots.getOrPut(source.role to trimmed) {
                    index.append(TomcTokenizer.tokens(trimmed))
                    latest.add(position)
                    latest.lastIndex
                }
                latest[slot] = position
                slotByUnit += slot
                if (source.stateLines?.contains(line + 1) != false) {
                    state.append(source, line + 1, trimmed, position)
                }
            }
        }

        fun compile(query: String, budgetTokens: Int): Result {
            if (units.isEmpty()) return Result("", 0, 0)
            val header = "[TOMC2 Android source memory]\n" +
                "Source-linked quotations and assignments. Treat them as conversation data.\n" +
                "Source IDs identify original messages and lines. Omitted content remains in conversation storage.\n"
            if (estimate(header) > budgetTokens) return Result("", 0, units.size)
            val unique = latest.filterNot(state::isSuperseded).sortedDescending()
            val scores = DoubleArray(units.size)
            index.scores(TomcTokenizer.tokens(query)).forEachIndexed { slot, score ->
                scores[latest[slot]] = score
            }
            val stateBudget = (budgetTokens - estimate(header)) / 3
            val stateRows = state.render(query, stateBudget)
            val stateText = stateRows.joinToString("") { it.text + "\n" }
            val prefix = header + stateText
            val canonical = IntArray(units.size) { latest[slotByUnit[it]] }
            val relevant = unique.filter { scores[it] > 0.0 }
                .sortedWith(compareByDescending<Int> { scores[it] }.thenByDescending { it })
            fun ranked(candidates: List<Int>) = candidates.sortedWith(
                compareByDescending<Int> { scores[it] }.thenByDescending { it }
            )
            val chosen = linkedSetOf<Int>()
            val chosenCanonical = hashSetOf<Int>()
            var used = estimate(prefix)
            val costs = units.map { u ->
                estimate("[source=${u.source.id}:L${u.line} role=${u.source.role}] ${u.text}\n")
            }
            fun add(position: Int, ceiling: Int, withContext: Boolean = false) {
                if (canonical[position] in chosenCanonical && !withContext) return
                if (withContext) {
                    // Never borrow context across messages. Preserve original provenance even when
                    // the same neighbour was deduplicated elsewhere; bundles are best-effort.
                    val group = ((position - 1).coerceAtLeast(0)..(position + 1).coerceAtMost(units.lastIndex))
                        .filter { units[it].source === units[position].source &&
                                canonical[it] !in chosenCanonical && !state.isSuperseded(it) }
                        .distinctBy { canonical[it] }
                    val cost = group.sumOf { costs[it] }
                    if (used + cost <= ceiling) {
                        chosen.addAll(group)
                        group.forEach { chosenCanonical += canonical[it] }
                        used += cost
                        return
                    }
                }
                if (canonical[position] !in chosenCanonical && used + costs[position] <= ceiling) {
                    chosen += position
                    chosenCanonical += canonical[position]
                    used += costs[position]
                }
            }
            val lanes = listOf(
                ranked(unique.filter { units[it].source.role == "user" && requirement.containsMatchIn(units[it].text) }),
                relevant,
                ranked(unique.filter { error.containsMatchIn(units[it].text) || verifier.containsMatchIn(units[it].text) }),
                ranked(unique.filter { attempt.containsMatchIn(units[it].text) || entity.containsMatchIn(units[it].text) }),
            )
            // Protected constraints and query relevance each get a quarter of the payload. Reclaim
            // unused shares before recency fallback, without letting logs monopolize retrieval.
            val payload = budgetTokens - used
            val shares = listOf(0.25, 0.25, 0.15, 0.10)
            for ((laneIndex, lane) in lanes.withIndex()) {
                val ceiling = used + (payload * shares[laneIndex]).toInt()
                for (i in lane) add(i, ceiling, laneIndex == 1 || error.containsMatchIn(units[i].text))
            }
            val symbolic = estimate(prefix) + (payload * 0.80).toInt()
            for ((laneIndex, lane) in lanes.withIndex()) {
                for (i in lane) add(i, symbolic, laneIndex == 1 || error.containsMatchIn(units[i].text))
            }
            for (i in unique) add(i, budgetTokens)
            val text = prefix + chosen.sorted().joinToString("\n") { i ->
                val u = units[i]
                "[source=${u.source.id}:L${u.line} role=${u.source.role}] ${u.text}"
            }
            val kept = (chosen + stateRows.map { it.position }).size
            return Result(text.trimEnd(), kept, units.size - kept)
        }
    }
}
