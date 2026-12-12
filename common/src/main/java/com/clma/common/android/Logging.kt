package com.clma.common.android

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import okio.Buffer
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.uuid.Uuid

private const val MAX_RECENT_LOGS = 300
private const val MAX_PENDING_RESPONSE_PREVIEWS = 8
internal const val MAX_RESPONSE_PREVIEW_BYTES = 32 * 1024L

/**
 * Upper bound (in chars) on request bodies kept by the in-memory ring buffer, summed over all
 * entries. Agent turns resend the whole history on every step, so 300 full prompts near the
 * model's context limit add up to hundreds of MB and ran the app out of memory. Once the
 * budget is spent, older entries keep their metadata but lose the body.
 */
internal const val MAX_IN_MEMORY_BODY_CHARS = 2_000_000

/** How loud a log line is. Kept small on purpose — users only ever see three colours. */
enum class LogLevel { DEBUG, INFO, WARN, ERROR }

@Serializable
data class LogCorrelation(
    val sessionId: Uuid,
    val requestId: Uuid = Uuid.random(),
)

private val processSessionId = Uuid.random()
private val activeCorrelation = ThreadLocal<LogCorrelation>()

@Serializable
sealed class LogEntry {
    abstract val id: Uuid
    abstract val timestamp: Long
    abstract val tag: String
    abstract val level: LogLevel
    abstract val correlation: LogCorrelation
    abstract val category: LogCategory

    @Serializable
    data class TextLog(
        override val id: Uuid = Uuid.random(),
        override val timestamp: Long = System.currentTimeMillis(),
        override val tag: String,
        val message: String,
        override val level: LogLevel = LogLevel.INFO,
        override val correlation: LogCorrelation = Logging.currentCorrelation(),
    ) : LogEntry() {
        override val category: LogCategory get() = logCategory(tag, message.substringBefore(' '))
    }

    @Serializable
    data class RequestLog(
        override val id: Uuid = Uuid.random(),
        override val timestamp: Long = System.currentTimeMillis(),
        override val tag: String,
        val url: String,
        val method: String,
        val requestHeaders: Map<String, String> = emptyMap(),
        val requestBody: String? = null,
        val requestBytes: Long? = null,
        val responseCode: Int? = null,
        val responseHeaders: Map<String, String> = emptyMap(),
        val durationMs: Long? = null,
        val error: String? = null,
        override val level: LogLevel = LogLevel.INFO,
        override val correlation: LogCorrelation = Logging.currentCorrelation(),
        val responseBody: String? = null,
    ) : LogEntry() {
        override val category: LogCategory get() = LogCategory.HTTP
    }
}

/**
 * In-memory log ring buffer plus an optional rolling on-disk copy.
 *
 * Why both: the in-memory list is what the Logs screen renders (cheap, no I/O), while the file
 * is what survives a process kill — the usual reason a user opens the Logs screen is that the
 * app just died or a request failed, and by then the ring buffer is already gone.
 *
 * Call [init] once from `Application.onCreate`. Without it the object behaves exactly as before
 * (memory only), so unit tests and other modules keep working.
 */
object Logging {
    private val recentLogs = arrayListOf<LogEntry>()
    private val responsePreviews = mutableMapOf<Uuid, Buffer>()
    private val contentMode = TemporaryLogContent { System.nanoTime() / 1_000_000 }
    private val contentExpiryScope = CoroutineScope(Dispatchers.Default)
    private var contentExpiryJob: Job? = null
    private val _fullContent = MutableStateFlow<Long?>(null)
    val fullContent: StateFlow<Long?> = _fullContent.asStateFlow()

    fun remainingFullContentMs(): Long = synchronized(recentLogs) { contentMode.remainingMs() }

    fun currentCorrelation(sessionId: Uuid? = null): LogCorrelation =
        activeCorrelation.get() ?: LogCorrelation(sessionId ?: processSessionId)

    fun correlationContext(correlation: LogCorrelation) = activeCorrelation.asContextElement(correlation)

    fun setFullContentEnabled(enabled: Boolean) {
        synchronized(recentLogs) {
            expireFullContent()
            if (enabled == contentMode.isEnabled()) return
            contentMode.setEnabled(enabled)
            if (!enabled) stripBodies()
            _fullContent.value = contentMode.expiresAtMs
            contentExpiryJob?.cancel()
            contentExpiryJob = if (enabled) {
                contentExpiryScope.launch {
                    while (true) {
                        val remaining = synchronized(recentLogs) {
                            expireFullContent()
                            contentMode.remainingMs()
                        }
                        if (remaining == 0L) break
                        delay(remaining)
                    }
                }
            } else {
                null
            }
        }
        _version.update { it + 1 }
    }

    fun isFullContentEnabled(): Boolean = synchronized(recentLogs) {
        expireFullContent()
        contentMode.isEnabled()
    }

    private fun expireFullContent() {
        if (contentMode.expiresAtMs != null && !contentMode.isEnabled()) {
            stripBodies()
            contentMode.setEnabled(false)
            _fullContent.value = null
            _version.update { it + 1 }
        }
    }

    private fun stripBodies() {
        responsePreviews.clear()
        recentLogs.replaceAll { if (it is LogEntry.RequestLog) it.copy(requestBody = null, responseBody = null) else it }
    }

    private val _version = MutableStateFlow(0L)

    /**
     * Bumped every time the in-memory list changes (new entry or [clear]). The Logs screen
     * collects this and re-reads [getRecentLogs], so it updates live. A counter instead of a
     * `StateFlow<List<LogEntry>>` keeps [addLog] cheap: no list copy per log line, and the
     * copy only happens when someone is actually looking.
     */
    val version: StateFlow<Long> = _version.asStateFlow()

    // "Record requests" switch. Defaults to true to match Settings.recordRequests; :app
    // restores the user's saved value from SettingsStore at startup (ClmaApp.onCreate),
    // so this initial value only applies until settings have loaded.
    @Volatile
    private var requestLoggingEnabled = true

    /** Minimum level written to disk. DEBUG lines are dropped in release builds. */
    @Volatile
    private var fileLogLevel = LogLevel.INFO

    @Volatile
    private var logDir: File? = null

    private const val LOG_FILE_NAME = "app.log"
    private const val MAX_CRASH_CHARS = 8_000
    private const val MAX_FILE_ENTRY_CHARS = 64_000
    private const val MAX_FILE_BYTES = 1_000_000L
    private const val MAX_ROTATED_FILES = 2

    private val timeFormat = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    private val writeLock = Any()

    // Where this process's log lines start on disk, so the Logs screen can show older sessions
    // without repeating what is already in memory. Both guarded by [writeLock].
    // - sessionStartOffset: length of app.log when [init] ran; bytes before it are older.
    // - rotationsThisSession: how often app.log was rotated since then, i.e. which file now
    //   holds the session start (0 = app.log, 1 = app.log.1, ...).
    private var sessionStartOffset = 0L
    private var rotationsThisSession = 0

    /** Point the rolling file log at [dir]. Safe to call more than once. */
    fun init(dir: File, minLevel: LogLevel = LogLevel.INFO) {
        logDir = dir
        fileLogLevel = minLevel
        try {
            if (!dir.exists()) dir.mkdirs()
        } catch (_: IOException) {
            // Storage problems must never crash logging itself.
        }
        synchronized(writeLock) {
            // Only a stat, no read: init runs on the main thread in Application.onCreate.
            sessionStartOffset = File(dir, LOG_FILE_NAME).length()
            rotationsThisSession = 0
        }
    }

    fun log(
        tag: String,
        message: String,
        level: LogLevel = LogLevel.INFO,
        correlation: LogCorrelation = currentCorrelation(),
    ) {
        addLog(LogEntry.TextLog(tag = tag, message = message, level = level, correlation = correlation))
    }

    /**
     * [force] bypasses the "record requests" switch. Failed requests always pass through it:
     * the switch exists to avoid hoarding every successful call, not to hide the one that broke.
     */
    fun logRequest(
        entry: LogEntry.RequestLog,
        force: Boolean = false,
        captureUntilMs: Long? = fullContent.value,
    ) {
        if (!force && !requestLoggingEnabled) return
        val capture = captureUntilMs != null && fullContent.value == captureUntilMs && isFullContentEnabled()
        addLog(
            entry.copy(
                url = DiagnosticRedactor.url(entry.url),
                requestHeaders = DiagnosticRedactor.headers(entry.requestHeaders),
                responseHeaders = DiagnosticRedactor.headers(entry.responseHeaders),
                requestBytes = entry.requestBytes ?: entry.requestBody?.encodeToByteArray()?.size?.toLong(),
                requestBody = if (capture) entry.requestBody?.let(DiagnosticRedactor::body) else null,
                responseBody = if (capture) entry.responseBody?.let(DiagnosticRedactor::body) else null,
                error = entry.error?.let { DiagnosticRedactor.text(it).take(2048) },
            ),
            captureUntilMs = captureUntilMs,
        )
    }

    fun isRequestLoggingEnabled(): Boolean = requestLoggingEnabled

    fun setRequestLoggingEnabled(enabled: Boolean) {
        requestLoggingEnabled = enabled
    }

    private fun addLog(entry: LogEntry, captureUntilMs: Long? = null) {
        val safeEntry = when (entry) {
            is LogEntry.TextLog -> entry.copy(tag = DiagnosticRedactor.text(entry.tag), message = DiagnosticRedactor.text(entry.message))
            is LogEntry.RequestLog -> entry
        }
        synchronized(recentLogs) {
            expireFullContent()
            val retained = if (safeEntry is LogEntry.RequestLog && contentMode.expiresAtMs != captureUntilMs) {
                safeEntry.copy(requestBody = null, responseBody = null)
            } else {
                safeEntry
            }
            recentLogs.add(0, retained)
            if (recentLogs.size > MAX_RECENT_LOGS) {
                recentLogs.removeLastOrNull()?.let { responsePreviews.remove(it.id) }
            }
            enforceBodyBudget()
        }
        _version.update { it + 1 }
        if (safeEntry.level >= fileLogLevel) {
            appendToFile(safeEntry)
        }
    }

    /** Strips bodies of older request entries once the newest ones use up the budget. Caller holds the lock. */
    private fun enforceBodyBudget() {
        var remaining = MAX_IN_MEMORY_BODY_CHARS
        fun retain(body: String?): String? {
            if (body == null) return null
            val retained = if (body.length <= remaining) body else omittedBodyPlaceholder(body.length.toLong())
            if (retained.length > remaining) return null
            remaining -= retained.length
            return retained
        }
        for (index in recentLogs.indices) {
            val entry = recentLogs[index] as? LogEntry.RequestLog ?: continue
            val requestBody = retain(entry.requestBody)
            val responseBody = retain(entry.responseBody)
            if (requestBody != entry.requestBody || responseBody != entry.responseBody) {
                recentLogs[index] = entry.copy(requestBody = requestBody, responseBody = responseBody)
            }
        }
    }

    fun startResponsePreview(id: Uuid, expiresAtMs: Long): Boolean = synchronized(recentLogs) {
        expireFullContent()
        if (contentMode.expiresAtMs != expiresAtMs || responsePreviews.size >= MAX_PENDING_RESPONSE_PREVIEWS ||
            recentLogs.none { it.id == id }
        ) {
            return false
        }
        responsePreviews[id] = Buffer()
        true
    }

    /** Observe only bytes the caller reads. Each of the eight pending previews is capped at 32 KiB. */
    fun captureResponseBytes(
        id: Uuid,
        source: Buffer,
        offset: Long,
        count: Long,
        complete: Boolean,
        eventStream: Boolean,
    ): Boolean {
        synchronized(recentLogs) {
            expireFullContent()
            val preview = responsePreviews[id] ?: return false
            val remaining = MAX_RESPONSE_PREVIEW_BYTES - preview.size
            if (count > 0) source.copyTo(preview, offset, minOf(count, remaining))
            if (!complete && count <= remaining && (!eventStream || preview.size < MAX_RESPONSE_PREVIEW_BYTES)) return true
            responsePreviews.remove(id)
            val index = recentLogs.indexOfFirst { it.id == id }
            val entry = recentLogs.getOrNull(index) as? LogEntry.RequestLog ?: return false
            val body = when {
                eventStream -> DiagnosticRedactor.eventStream(preview.readUtf8())
                complete -> DiagnosticRedactor.body(preview.readUtf8())
                else -> "[Incomplete or oversized response omitted]"
            }
            recentLogs[index] = entry.copy(responseBody = body)
            enforceBodyBudget()
        }
        _version.update { it + 1 }
        return false
    }

    fun discardResponsePreview(id: Uuid) {
        synchronized(recentLogs) { responsePreviews.remove(id) }
    }

    /** Placeholder stored instead of a body that was too large to keep. */
    fun omittedBodyPlaceholder(size: Long): String = "<omitted $size bytes>"

    /**
     * Records an uncaught crash in both the ring buffer and the on-disk log, so "copy all logs"
     * still carries the stack after the process dies. Called from the uncaught-exception
     * handler, possibly while out of memory: bounded, synchronous, and never throws.
     */
    fun logCrash(tag: String, stackTrace: String) {
        try {
            addLog(
                LogEntry.TextLog(
                    tag = tag,
                    message = "CRASH\n" + stackTrace.take(MAX_CRASH_CHARS),
                    level = LogLevel.ERROR,
                )
            )
        } catch (_: Throwable) {
            // Logging must never mask the original crash.
        }
    }

    fun getRecentLogs(): List<LogEntry> {
        synchronized(recentLogs) {
            expireFullContent()
            return recentLogs.toList()
        }
    }

    fun getTextLogs(): List<LogEntry.TextLog> {
        synchronized(recentLogs) {
            expireFullContent()
            return recentLogs.filterIsInstance<LogEntry.TextLog>()
        }
    }

    fun getRequestLogs(): List<LogEntry.RequestLog> {
        synchronized(recentLogs) {
            expireFullContent()
            return recentLogs.filterIsInstance<LogEntry.RequestLog>()
        }
    }

    /** All retained sessions plus memory-only entries. Call off the main thread. */
    fun exportAsText(filter: LogFilter = LogFilter()): String = buildString {
        // Snapshot under the short write lock, then redact outside it. Redaction scans the whole
        // text with several regexes; doing that while holding writeLock blocks appendToFile()
        // on the main thread and can trigger an ANR. The snapshot keeps the file set consistent
        // with concurrent rotation while the expensive work no longer holds the lock.
        val disk = synchronized(writeLock) {
            buildList {
                logDir?.let { dir ->
                    for (index in MAX_ROTATED_FILES downTo 0) {
                        val file = logFile(dir, index)
                        if (file.exists()) add(file.name to file.readText())
                    }
                }
            }
        }
        disk.forEach { (name, text) ->
            appendLine("# $name (oldest first)")
            DiagnosticRedactor.text(text).lineSequence()
                .filter { it.isNotBlank() && filter.matches(it) }.forEach { appendLine(it) }
        }
        appendLine("# In-memory log (newest first; may overlap disk)")
        getRecentLogs().filter(filter::matches).forEach { appendLine(format(it)) }
    }

    /** Writes a redacted archive and closes the destination stream. */
    fun writeLogZip(output: OutputStream, name: String, filter: LogFilter) {
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(exportAsText(filter).encodeToByteArray())
            zip.closeEntry()
        }
    }

    /**
     * On-disk lines written by earlier app sessions (before the last [init]), newest first.
     * Lines from the current session are left out: they are already in [getRecentLogs].
     * Apply current redaction rules when reading too, including logs from older versions.
     *
     * Does file I/O (up to a few MB): call it off the main thread.
     */
    fun readEarlierSessionLogs(): List<String> {
        val dir = logDir ?: return emptyList()
        val text = StringBuilder()
        synchronized(writeLock) {
            // Oldest file first, so the text ends up oldest-to-newest.
            for (index in MAX_ROTATED_FILES downTo 0) {
                if (index < rotationsThisSession) break // whole file is from this session
                val file = logFile(dir, index)
                if (!file.exists()) continue
                val limit = if (index == rotationsThisSession) sessionStartOffset else Long.MAX_VALUE
                runCatching { text.append(readPrefix(file, limit)) }
            }
        }
        return DiagnosticRedactor.text(text.toString()).lineSequence().filter { it.isNotBlank() }.toList().asReversed()
    }

    fun clear() {
        synchronized(recentLogs) {
            responsePreviews.clear()
            recentLogs.clear()
        }
        synchronized(writeLock) {
            runCatching {
                logDir?.let { dir ->
                    for (index in 0..MAX_ROTATED_FILES) {
                        logFile(dir, index).takeIf(File::exists)?.delete()
                    }
                }
            }
            sessionStartOffset = 0L
            rotationsThisSession = 0
        }
        _version.update { it + 1 }
    }

    /** Test hook: forget the log directory so other tests see the memory-only default. */
    internal fun resetFileLogForTest() {
        synchronized(writeLock) {
            logDir = null
            fileLogLevel = LogLevel.INFO
            sessionStartOffset = 0L
            rotationsThisSession = 0
        }
    }

    private fun logFile(dir: File, index: Int): File =
        if (index == 0) File(dir, LOG_FILE_NAME) else File(dir, "$LOG_FILE_NAME.$index")

    private fun readPrefix(file: File, limit: Long): String {
        RandomAccessFile(file, "r").use { raf ->
            val size = minOf(raf.length(), limit).toInt()
            val bytes = ByteArray(size)
            raf.readFully(bytes)
            return String(bytes, Charsets.UTF_8)
        }
    }

    fun format(entry: LogEntry): String {
        // SimpleDateFormat is not thread-safe and log calls come from arbitrary threads.
        val time = synchronized(timeFormat) { timeFormat.format(Date(entry.timestamp)) }
        val prefix = "$time ${entry.level} [${entry.tag}] session_id=${entry.correlation.sessionId} " +
            "request_id=${entry.correlation.requestId} category=${entry.category.name.lowercase()}"
        return when (entry) {
            is LogEntry.TextLog -> "$prefix ${entry.message}"
            is LogEntry.RequestLog -> buildString {
                append("$prefix ${entry.method} ${entry.url}")
                append(" request_bytes=${entry.requestBytes ?: "unknown"}")
                entry.responseCode?.let { append(" -> $it") }
                entry.durationMs?.let { append(" (${it}ms)") }
                entry.error?.let { append(" error=${DiagnosticRedactor.text(it)}") }
            }
        }
    }

    private fun appendToFile(entry: LogEntry) {
        val dir = logDir ?: return
        try {
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, LOG_FILE_NAME)
            synchronized(writeLock) {
                val line = (format(entry).replace("\r", "\\r").replace("\n", "\\n").take(MAX_FILE_ENTRY_CHARS) + "\n").encodeToByteArray()
                if (file.length() + line.size > MAX_FILE_BYTES && !rotate(dir, file)) return
                file.appendBytes(line)
            }
        } catch (_: IOException) {
            // Never let logging break the caller.
        }
    }

    private fun rotate(dir: File, file: File): Boolean {
        for (index in MAX_ROTATED_FILES downTo 1) {
            val older = File(dir, "$LOG_FILE_NAME.$index")
            if (index == MAX_ROTATED_FILES) {
                if (older.exists() && !older.delete()) return false
            } else {
                val newer = File(dir, "$LOG_FILE_NAME.${index + 1}")
                if (older.exists() && !older.renameTo(newer)) return false
            }
        }
        if (!file.renameTo(File(dir, "$LOG_FILE_NAME.1"))) return false
        rotationsThisSession++
        return true
    }
}
