package com.clma.common.http

import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources

/** Events emitted by [sseFlow] during the lifetime of a server-sent events connection. */
sealed class SseEvent {
    /** The connection was established. */
    data object Open : SseEvent()

    /** One event from the server. */
    data class Event(val id: String?, val type: String?, val data: String) : SseEvent()

    /** The server closed the stream normally. */
    data object Closed : SseEvent()

    /** The connection failed. */
    data class Failure(val throwable: Throwable?, val response: Response?) : SseEvent()
}

/**
 * Opens an SSE connection for [request] with this client and exposes its callbacks as a cold Flow.
 * The flow completes after Closed, fails after Failure (with the failure cause), and cancels the
 * connection when the collector stops.
 */
fun OkHttpClient.sseFlow(request: Request): Flow<SseEvent> = callbackFlow {
    val callbacks = object : EventSourceListener() {
        override fun onOpen(eventSource: EventSource, response: Response) {
            trySend(SseEvent.Open)
        }

        override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
            trySend(SseEvent.Event(id, type, data))
        }

        override fun onClosed(eventSource: EventSource) {
            trySend(SseEvent.Closed)
            channel.close()
        }

        override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
            trySend(SseEvent.Failure(t, response))
            channel.close(t)
        }
    }

    val source = EventSources.createFactory(this@sseFlow).newEventSource(request, callbacks)
    awaitClose { source.cancel() }
}
