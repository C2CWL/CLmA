package com.clma.app.data.retrieval

/** One JNI call per batch. No native handles, persisted data or cross-assistant cache. */
internal object Retrieval {
    private val loaded by lazy {
        try {
            System.loadLibrary("clma_retrieval")
            true
        } catch (_: LinkageError) {
            false
        }
    }

    // Avoid the JNI setup on short conversations and bound the extra native copy.
    fun eligible(chars: Long): Boolean = chars in 8192L..2_097_152L && loaded

    fun scores(
        bodies: Array<String>,
        terms: List<String>,
        names: Array<String> = emptyArray(),
        stopwords: Array<String> = emptyArray(),
    ): DoubleArray? {
        if (!loaded || terms.isEmpty() || bodies.size > 8192 || terms.size > 16384) return null
        return try {
            nativeScores(bodies, names, terms.distinct().toTypedArray(), stopwords)
                ?.takeIf { it.size == bodies.size && it.all { value -> value.isFinite() && value >= 0 } }
        } catch (_: LinkageError) {
            null
        }
    }

    @JvmStatic
    private external fun nativeScores(
        bodies: Array<String>,
        names: Array<String>,
        query: Array<String>,
        stopwords: Array<String>,
    ): DoubleArray?
}
