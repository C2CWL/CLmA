package com.clma.asr

/**
 * Tracks the first utterance detected by a server-side voice activity detector.
 *
 * The first non-blank id seen claims the turn; events for other ids are ignored. The turn is
 * complete only once the speech has ended and its final text has arrived; an end event alone
 * carries no text.
 */
data class ASRVoiceTurn(
    val itemId: String? = null,
    val speechEnded: Boolean = false,
    val finalText: String? = null,
) {
    val isComplete: Boolean get() = speechEnded && finalText != null

    fun started(id: String): ASRVoiceTurn =
        if (itemId == null && id.isNotBlank()) copy(itemId = id) else this

    fun stopped(id: String): ASRVoiceTurn =
        started(id).let { turn -> if (turn.belongsTo(id)) turn.copy(speechEnded = true) else turn }

    fun completed(id: String, text: String): ASRVoiceTurn =
        started(id).let { turn -> if (turn.belongsTo(id)) turn.copy(finalText = text.trim()) else turn }

    private fun belongsTo(id: String): Boolean = id.isNotBlank() && itemId == id
}
