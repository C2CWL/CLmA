package com.clma.app.data.chatgptplan

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException

/** Bound only to the device loopback, before the external browser is launched. */
internal class PlanLoopback : AutoCloseable {
    private val listener = ServerSocket().also { socket ->
        try {
            socket.bind(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), 0), 4)
            socket.soTimeout = 200
        } catch (e: Exception) {
            socket.close()
            throw e
        }
    }
    val port: Int get() = listener.localPort

    suspend fun waitFor(attempt: PlanAttempt): PlanCallback = withContext(Dispatchers.IO) {
        while (true) {
            ensureActive()
            val connection = try { listener.accept() } catch (_: SocketTimeoutException) { continue }
            val result = connection.use { socket ->
                // A slow/malformed loopback connection cannot indefinitely hold the listener.
                socket.soTimeout = 600
                runCatching {
                    val input = socket.getInputStream().buffered()
                    val start = input.readHttpLine(8256) ?: return@runCatching null
                    val segments = start.split(' ')
                    if (segments.size != 3 || segments[0] != "GET" ||
                        segments[2] !in listOf("HTTP/1.0", "HTTP/1.1")
                    ) return@runCatching null
                    val result = attempt.callback(segments[1])
                    val status = if (result is PlanCallback.Code) "200 OK" else "400 Bad Request"
                    val page = if (result is PlanCallback.Code) {
                        "Return to CLmA to finish signing in. You may close this page."
                    } else {
                        "Sign-in was not completed. Return to CLmA."
                    }
                    socket.getOutputStream().write(
                        ("HTTP/1.1 $status\r\nContent-Type: text/plain; charset=utf-8\r\n" +
                            "Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\n" +
                            "X-Content-Type-Options: nosniff\r\nConnection: close\r\n" +
                            "Content-Length: ${page.length}\r\n\r\n$page").toByteArray(Charsets.US_ASCII),
                    )
                    result
                }.getOrNull()
            }
            if (result != null) return@withContext result
        }
        @Suppress("UNREACHABLE_CODE")
        error("No callback")
    }

    private fun InputStream.readHttpLine(limit: Int): String? {
        // A per-read timeout alone doesn't bound a slow connection sending one byte at a time.
        val deadline = System.nanoTime() + 600_000_000L
        val line = StringBuilder()
        repeat(limit) {
            if (System.nanoTime() >= deadline) return null
            when (val c = read()) {
                -1 -> return null
                10 -> return line.toString().removeSuffix("\r")
                in 32..126, 13 -> line.append(c.toChar())
                else -> return null
            }
        }
        return null
    }

    override fun close() = listener.close()
}
