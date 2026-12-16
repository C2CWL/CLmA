package com.clma.asr

enum class ASRStatus { Idle, Connecting, Listening, Stopping, Error }

/** What the UI shows for a recognition session; [amplitudes] holds recent mic levels in 0..1. */
data class ASRState(
    val status: ASRStatus = ASRStatus.Idle,
    val isAvailable: Boolean = false,
    val transcript: String = "",
    val errorMessage: String? = null,
    val amplitudes: List<Float> = emptyList(),
    val voiceTurn: ASRVoiceTurn = ASRVoiceTurn(),
) {
    /** True from connecting until the session has fully wound down. */
    val isRecording: Boolean
        get() = when (status) {
            ASRStatus.Connecting, ASRStatus.Listening, ASRStatus.Stopping -> true
            ASRStatus.Idle, ASRStatus.Error -> false
        }
}
