package com.clma.app.diagnostics

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.clma.common.android.LogLevel
import com.clma.common.android.Logging
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight main-thread stall detector.
 *
 * A daemon thread posts a heartbeat to the main looper roughly every [BEAT_INTERVAL_MS]. When the
 * main thread has not processed it within [STALL_THRESHOLD_MS], the main thread's stack (frames
 * only, no arguments, no message content) is written to the app log under the "MainStall" tag,
 * and the total delay is logged once the main thread recovers.
 *
 * Output is bounded: one stack per distinct stall position, at most [MAX_LINES_PER_STALL] lines per
 * stall and [MAX_STALLS_LOGGED] stalls per process. The thread sleeps between ticks, so it costs
 * almost nothing while the app is healthy.
 */
object MainThreadWatchdog {
    private const val TAG = "MainStall"
    private const val BEAT_INTERVAL_MS = 500L
    private const val TICK_MS = 250L
    private const val STALL_THRESHOLD_MS = 1_500L
    private const val REPEAT_AFTER_MS = 3_000L
    private const val MAX_LINES_PER_STALL = 8
    private const val MAX_STALLS_LOGGED = 40
    private const val MAX_FRAMES = 40

    // If the watchdog itself was not scheduled for this long (process frozen / device asleep),
    // the measurement is meaningless, so the beat is restarted instead of reported.
    private const val SELF_PAUSE_MS = 2_000L

    private val started = AtomicBoolean(false)

    @Volatile private var ackedSeq = 0L
    @Volatile private var ackedAtMs = 0L

    fun start() {
        if (!started.compareAndSet(false, true)) return
        val looper = Looper.getMainLooper() ?: return
        val handler = Handler(looper)
        Thread({ loop(handler, looper) }, "clma-main-watchdog").apply {
            isDaemon = true
            start()
        }
        Logging.log(TAG, "watchdog_started threshold_ms=${STALL_THRESHOLD_MS} beat_ms=${BEAT_INTERVAL_MS}")
    }

    private fun loop(handler: Handler, looper: Looper) {
        val mainThread = looper.thread
        var seq = 0L
        var stallsLogged = 0
        var lastTickAt = SystemClock.uptimeMillis()
        try {
            while (true) {
                val beat = ++seq
                var postedAt = SystemClock.uptimeMillis()
                handler.post {
                    ackedAtMs = SystemClock.uptimeMillis()
                    ackedSeq = beat
                }

                var stalled = false
                var lines = 0
                var lastStack: String? = null
                var lastDumpAt = 0L

                while (ackedSeq < beat) {
                    Thread.sleep(TICK_MS)
                    val now = SystemClock.uptimeMillis()
                    if (now - lastTickAt > SELF_PAUSE_MS) {
                        // The watchdog thread was not running; start measuring again.
                        lastTickAt = now
                        postedAt = now
                        continue
                    }
                    lastTickAt = now
                    val waitedMs = now - postedAt
                    if (waitedMs < STALL_THRESHOLD_MS) continue
                    if (!stalled) {
                        if (stallsLogged >= MAX_STALLS_LOGGED) continue
                        stalled = true
                        stallsLogged++
                    }
                    if (lines >= MAX_LINES_PER_STALL) continue
                    val state = mainThread.state
                    val stack = formatStack(mainThread.stackTrace)
                    if (stack == lastStack) {
                        if (now - lastDumpAt < REPEAT_AFTER_MS) continue
                        lines++
                        lastDumpAt = now
                        report("still_stalled stalled_ms=${waitedMs} main_state=${state} same_stack=true")
                    } else {
                        val event = if (lastStack == null) "stall_begin" else "stack_changed"
                        lines++
                        lastDumpAt = now
                        lastStack = stack
                        report("${event} stalled_ms=${waitedMs} main_state=${state} stack=${stack}")
                    }
                }

                if (stalled) {
                    val totalMs = (ackedAtMs - postedAt).coerceAtLeast(0L)
                    report("stall_end total_ms=${totalMs}")
                }
                lastTickAt = SystemClock.uptimeMillis()
                Thread.sleep(BEAT_INTERVAL_MS)
            }
        } catch (_: InterruptedException) {
            // Process is shutting down.
        }
    }

    // Frames only (class.method(File:line)); never arguments, locals or message content.
    private fun formatStack(frames: Array<StackTraceElement>): String =
        frames.take(MAX_FRAMES).joinToString(" | ") { it.toString() }

    private fun report(message: String) {
        // Plain logcat first: it cannot block on the app log's file lock.
        Log.w(TAG, message)
        Logging.log(TAG, message, LogLevel.WARN)
    }
}
