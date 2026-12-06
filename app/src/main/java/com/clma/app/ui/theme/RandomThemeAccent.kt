package com.clma.app.ui.theme

import kotlin.random.Random

/** Same seed palette as CDyDownload; CLmA builds its own light/dark schemes from the seed. */
internal val RandomThemeAccents = listOf(
    0xFF3B6FE0, 0xFF00897B, 0xFF43A047, 0xFF7E57C2,
    0xFFD81B60, 0xFF1E88E5, 0xFF5C6BC0, 0xFF00ACC1, 0xFFEC407A, 0xFF607D8B,
)

internal fun pickRandomThemeAccent(previous: Long?, random: Random = Random.Default): Long {
    val candidates = RandomThemeAccents.filterNot { it == previous }
    return candidates.random(random)
}

/** Create one instance per process, shared across activities, windows and recompositions. */
internal class RandomThemeAccentSession(private val random: Random = Random.Default) {
    private var selected: Long? = null

    @Synchronized
    fun resolve(previous: () -> Long?, persist: (Long) -> Unit): Long =
        selected ?: pickRandomThemeAccent(previous(), random).also {
            selected = it
            persist(it)
        }
}
