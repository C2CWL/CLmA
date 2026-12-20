package com.clma.app.data.ai.compaction.tomc

import com.clma.app.data.retrieval.Retrieval
import kotlin.math.ln

/**
 * Tokenizer for the retrieval half of TOMC.
 *
 * Chinese has no spaces, so a single character is often a morpheme and a pair is the smallest
 * unit that carries meaning: CJK text yields unigrams AND bigrams, Latin text yields
 * lowercased words of 2..24 chars. Everything else is a separator. No dictionary, no model,
 * no Android API — the whole thing has to stay a pure function so it can run in a unit test
 * and in a 2ms coroutine on the phone.
 */
internal object TomcTokenizer {

    /** Latin words longer than this are treated as opaque ids (hashes, urls), not vocabulary. */
    private const val MAX_WORD = 24
    private const val MIN_WORD = 2

    private val STOPWORDS: Set<String> = setOf(
        "the", "a", "an", "of", "to", "in", "is", "are", "was", "were", "and", "or", "for",
        "on", "at", "by", "it", "this", "that", "with", "as", "be", "from", "not", "no", "do",
        "的", "了", "是", "在", "和", "与", "也", "就", "都", "而", "及", "或", "我", "你",
    )

    fun nativeScores(texts: List<String>, query: List<String>): DoubleArray? =
        Retrieval.scores(texts.toTypedArray(), query, stopwords = STOPWORDS.toTypedArray())

    fun tokens(text: String): List<String> {
        val out = ArrayList<String>(text.length / 3 + 8)
        val word = StringBuilder()
        var previousCjk: Char? = null

        fun flush() {
            if (word.length in MIN_WORD..MAX_WORD) {
                val w = word.toString().lowercase()
                if (w !in STOPWORDS) out += w
            }
            word.setLength(0)
        }

        for (raw in text) {
            val c = raw.lowercaseChar()
            when {
                c.isCjk() -> {
                    flush()
                    if (c.toString() !in STOPWORDS) out += c.toString()
                    previousCjk?.let { out += "$it$c" }
                    previousCjk = c
                }

                c.isLetterOrDigit() -> {
                    previousCjk = null
                    word.append(c)
                }

                else -> {
                    previousCjk = null
                    flush()
                }
            }
        }
        flush()
        return out
    }

    private fun Char.isCjk(): Boolean =
        this in '\u4e00'..'\u9fff' || this in '\u3400'..'\u4dbf'
}

/**
 * Okapi BM25 over conversation segments, with the three adaptations TOMC actually needs:
 *
 *  1. **No-signal terms are dropped.** A term present in every segment has idf 0 and would only
 *     add noise, so it contributes nothing.
 *  2. **Nothing matched means recency, not arbitrariness.** [rank] falls back to newest-first
 *     instead of returning an empty list — an empty list would let the caller silently drop
 *     the whole conversation.
 *  3. **The caller's budget decides how many survive.** [rank] takes a `limit` rather than
 *     assuming a constant; the compressor computes that limit from characters, so a tight
 *     budget yields few precise hits instead of many truncated ones.
 */
internal class TomcBm25(documents: List<List<String>>) {

    private val lengths = mutableListOf<Int>()
    private var totalLength = 0L
    // One node per (term, document), newest first. The head carries document frequency.
    // Appending a segment never invalidates counts; IDF and average length are query-time values.
    private class Posting(val slot: Int, val count: Int, val older: Posting?) {
        val frequency: Int = (older?.frequency ?: 0) + 1
    }

    private val postings = HashMap<String, Posting>()

    init {
        documents.forEach(::append)
    }

    fun append(tokens: List<String>) {
        val slot = size
        lengths += tokens.size
        totalLength += tokens.size
        for ((term, count) in tokens.groupingBy { it }.eachCount()) {
            postings[term] = Posting(slot, count, postings[term])
        }
    }

    val size: Int get() = lengths.size

    fun scores(query: List<String>): DoubleArray {
        val result = DoubleArray(size)
        if (totalLength == 0L) return result
        val averageLength = totalLength.toDouble() / size
        for (term in query.toSet()) {
            val head = postings[term] ?: continue
            val df = head.frequency
            if (df == size) continue
            val idf = ln(1.0 + (size - df + 0.5) / (df + 0.5))
            var hit: Posting? = head
            while (hit != null) {
                val tf = hit.count.toDouble()
                val norm = K1 * (1.0 - B + B * lengths[hit.slot] / averageLength)
                result[hit.slot] += idf * tf * (K1 + 1.0) / (tf + norm)
                hit = hit.older
            }
        }
        return result
    }

    fun score(query: List<String>, index: Int): Double = scores(query).getOrNull(index) ?: 0.0

    /**
     * Indices, best first. Ties keep document order (older first) so the same input always
     * produces the same selection — a compressor that reshuffles identical context breaks the
     * provider's prompt cache for no benefit.
     */
    fun rankScored(query: List<String>): List<Pair<Int, Double>> = ranked(scores(query))

    fun rank(query: List<String>, limit: Int = size): List<Int> {
        if (size == 0 || limit <= 0) return emptyList()
        val matched = rankScored(query).map { it.first }
        if (matched.isNotEmpty()) return matched.take(limit)
        return lengths.indices.reversed().take(limit)
    }

    companion object {
        /** One-shot retrieval only. The agent compiler retains its incremental JVM index. */
        fun rankTexts(texts: List<String>, query: List<String>): List<Pair<Int, Double>> {
            if (query.isEmpty()) return emptyList()
            if (Retrieval.eligible(texts.sumOf { it.length.toLong() })) {
                TomcTokenizer.nativeScores(texts, query)?.let { return ranked(it) }
            }
            val index = TomcBm25(emptyList())
            for (text in texts) index.append(TomcTokenizer.tokens(text))
            return index.rankScored(query)
        }

        private fun ranked(scores: DoubleArray): List<Pair<Int, Double>> =
            scores.indices.filter { scores[it] > 0.0 }.map { it to scores[it] }
                .sortedWith(compareByDescending<Pair<Int, Double>> { it.second }.thenBy { it.first })

        /** Standard Okapi constants; tuned for short, chat-sized segments. */
        const val K1 = 1.2
        const val B = 0.75
    }
}
