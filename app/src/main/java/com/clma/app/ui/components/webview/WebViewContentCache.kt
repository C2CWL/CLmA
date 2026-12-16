package com.clma.app.ui.components.webview

import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Disk cache for large WebView HTML, stored under <cacheDir>/webview_content/<sha256>.
 * The id is the lowercase hex SHA-256 of the content, so identical content shares one file.
 * Entries not written or read for 7 days are removed on the next store.
 */
internal object WebViewContentCache {
    private const val FOLDER = "webview_content"
    private const val ID_LENGTH = 64
    private val MAX_AGE_MS = TimeUnit.DAYS.toMillis(7)

    fun store(cacheDir: File, content: String): String {
        val id = sha256Hex(content)
        val folder = File(cacheDir, FOLDER)
        check(folder.isDirectory || folder.mkdirs()) {
            "Unable to create WebView content cache directory"
        }
        val target = File(folder, id)
        if (!target.isFile) {
            target.writeText(content)
        }
        target.setLastModified(System.currentTimeMillis())
        purgeExpired(folder, System.currentTimeMillis())
        return id
    }

    fun load(cacheDir: File, id: String): String? {
        if (!isValidId(id)) return null
        val target = File(File(cacheDir, FOLDER), id)
        if (!target.isFile) return null
        return runCatching {
            val text = target.readText()
            target.setLastModified(System.currentTimeMillis())
            text
        }.getOrNull()
    }

    internal fun isValidId(id: String): Boolean =
        id.length == ID_LENGTH && id.all { c -> c in '0'..'9' || c in 'a'..'f' }

    internal fun sha256Hex(content: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(content.toByteArray())
        return buildString(digest.size * 2) {
            for (b in digest) append(String.format(Locale.ROOT, "%02x", b.toInt() and 0xff))
        }
    }

    private fun purgeExpired(folder: File, now: Long) {
        val cutoff = now - MAX_AGE_MS
        folder.listFiles()?.forEach { entry ->
            if (entry.isFile && entry.lastModified() < cutoff) entry.delete()
        }
    }
}
