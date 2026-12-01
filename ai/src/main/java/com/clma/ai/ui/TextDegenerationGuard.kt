package com.clma.ai.ui

/**
 * Detects degenerate streamed text: a model stuck repeating a tiny token forever
 * (seen in the wild as a wall of `**` lines that ran for tens of thousands of
 * tokens and had to be stopped by hand). The tool-call loop guard cannot catch
 * this because no tool is involved, so plain text needs its own cost/UX net.
 *
 * The detector is intentionally narrow: it only looks at the *tail* of the
 * accumulated text, so a legitimate markdown document (which may contain a
 * horizontal rule or a bullet list) is never flagged. Two shapes are treated as
 * degeneration:
 *
 * 1. [REPEATED_LINE_THRESHOLD] identical short lines at the very end, e.g.
 *    `**`, `*`, `-`, `---`. Short here means at most [SHORT_LINE_MAX_LENGTH]
 *    non-blank characters; long prose lines never match.
 * 2. One tail line that is a run of a single character at least
 *    [SINGLE_CHAR_RUN_THRESHOLD] long, e.g. a single `************` line.
 *
 * Pure JVM/Kotlin, no Android dependency, so it is unit-testable in :ai.
 */
internal class TextDegenerationGuard {
    private val tail = StringBuilder()
    private var tripped = false
    // Char offset in the accumulated tail where the degenerate run begins.
    // Set at the moment of detection so trimming stays stable as later deltas land.
    private var tripCutOffset = -1

    /** Feed the next text delta. Returns true once degeneration is detected. */
    fun observe(delta: String): Boolean {
        if (tripped) return true
        tail.append(delta)
        // Bound memory: only the last window can ever form a degenerate tail.
        if (tail.length > TAIL_WINDOW_CHARS) {
            val drop = tail.length - TAIL_WINDOW_CHARS
            tail.delete(0, drop)
            if (tripCutOffset >= 0) tripCutOffset -= drop
        }
        val cut = degenerateTailCutOffset(tail)
        if (cut >= 0) {
            tripped = true
            tripCutOffset = cut
        }
        return tripped
    }

    fun hasTripped(): Boolean = tripped

    /**
     * Number of trailing chars belonging to the degenerate run, or -1 when the
     * guard has not tripped. The caller can drop this many chars off the end of
     * the merged text part.
     */
    fun degenerateTailLength(): Int =
        if (tripped && tripCutOffset >= 0) tail.length - tripCutOffset else -1

    fun reset() {
        tail.setLength(0)
        tripped = false
        tripCutOffset = -1
    }

    companion object {
        internal const val REPEATED_LINE_THRESHOLD = 8
        internal const val SHORT_LINE_MAX_LENGTH = 8
        internal const val SINGLE_CHAR_RUN_THRESHOLD = 64
        private const val TAIL_WINDOW_CHARS = 4096

        /**
         * Returns the char offset in [text] where the degenerate tail starts,
         * or -1 when the tail is healthy.
         */
        internal fun degenerateTailCutOffset(text: CharSequence): Int {
            if (text.isEmpty()) return -1
            val flat = text.toString()
            var end = flat.length
            var previous: String? = null
            var consecutive = 0
            var runStart = end

            // Walk lines from the end using explicit separators so CRLF and LF
            // both give exact offsets for the trim cut.
            while (end > 0) {
                val newline = flat.lastIndexOf('\n', end - 1)
                val lineStart = if (newline >= 0) newline + 1 else 0
                val line = flat.substring(lineStart, end).trim()
                if (line.isEmpty()) {
                    end = if (newline >= 0) {
                        if (newline > 0 && flat[newline - 1] == '\r') newline - 1 else newline
                    } else 0
                    continue
                }
                if (isSingleCharRun(line)) return lineStart
                if (line.length <= SHORT_LINE_MAX_LENGTH) {
                    if (previous != null && line == previous) {
                        consecutive++
                    } else {
                        consecutive = 1
                        previous = line
                        runStart = lineStart
                    }
                    if (consecutive >= REPEATED_LINE_THRESHOLD) return runStart
                } else {
                    // A long, non-degenerate line ends the tail run.
                    break
                }
                end = if (newline >= 0) {
                    if (newline > 0 && flat[newline - 1] == '\r') newline - 1 else newline
                } else 0
            }
            return -1
        }

        private fun isSingleCharRun(line: String): Boolean {
            if (line.length < SINGLE_CHAR_RUN_THRESHOLD) return false
            val first = line[0]
            return line.all { it == first }
        }
    }
}
