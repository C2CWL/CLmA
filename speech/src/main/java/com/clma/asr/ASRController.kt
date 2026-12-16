package com.clma.asr

import kotlinx.coroutines.flow.StateFlow

/** A live speech-recognition session bound to one configured engine. */
interface ASRController {
    val state: StateFlow<ASRState>

    /** Starts listening; [onTranscriptChange] receives the full transcript so far on every update. */
    fun start(onTranscriptChange: (String) -> Unit)

    /** Ends the session, letting the engine deliver whatever it still has. */
    fun stop()

    /** Turns the microphone off but keeps the connection so the final transcript can still arrive. */
    fun pauseCapture() {}

    /** Releases everything; the controller is unusable afterwards. */
    fun dispose()
}
