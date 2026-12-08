package com.clma.app.reliability

import android.util.AtomicFile
import com.clma.common.http.await
import com.clma.app.utils.Version
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer

@Serializable
internal data class ReleaseNote(
    val tag_name: String,
    val name: String? = null,
    val body: String? = null,
    val published_at: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
)

@Serializable
internal data class ReleaseHistory(
    val notes: List<ReleaseNote> = emptyList(),
    val lastRefresh: Long? = null,
    val nextPage: Int? = 1,
) {
    val latestStable: ReleaseNote?
        get() = notes.filterNot { it.prerelease }.maxByOrNull { it.published_at.orEmpty() }

    fun withPage(page: Int, result: ReleaseNotePage, now: Long): ReleaseHistory = copy(
        notes = ((if (page == 1) emptyList() else notes) + result.notes)
            .distinctBy { it.tag_name }
            .sortedByDescending { it.published_at.orEmpty() },
        lastRefresh = if (page == 1) now else lastRefresh,
        nextPage = if (result.hasMore) page + 1 else null,
    )
}

internal data class ReleaseNotePage(val notes: List<ReleaseNote>, val hasMore: Boolean)

internal fun isInstalledRelease(tag: String, installed: String): Boolean =
    tag.trim().removePrefix("v") == installed.trim().removePrefix("v")

/** Bundled text is authoritative for matching versions; the server only adds missing entries and metadata. */
internal fun displayReleaseHistory(bundled: List<ReleaseNote>, remote: List<ReleaseNote>): List<ReleaseNote> {
    val byVersion = linkedMapOf<String, ReleaseNote>()
    remote.forEach { byVersion[it.tag_name.removePrefix("v")] = it }
    bundled.forEach { note ->
        val version = note.tag_name.removePrefix("v")
        val published = byVersion[version]
        byVersion[version] = published?.copy(body = note.body) ?: note
    }
    return byVersion.values.sortedWith(
        compareByDescending<ReleaseNote> { Version(it.tag_name.removePrefix("v")) }
            .thenByDescending { it.published_at.orEmpty() },
    )
}

internal class ReleaseHistoryRepository(cacheDirectory: File) {
    private val cache = AtomicFile(File(cacheDirectory, "clma_release_notes_v1.json"))
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun readCache(): ReleaseHistory = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString<ReleaseHistory>(cache.readFully().decodeToString()) }
            .getOrDefault(ReleaseHistory())
    }

    suspend fun writeCache(history: ReleaseHistory): Unit = withContext(Dispatchers.IO) {
        // Cache is disposable and the prior snapshot stays intact if an atomic write fails.
        val stream = try { cache.startWrite() } catch (_: IOException) { return@withContext }
        try {
            stream.write(json.encodeToString(ReleaseHistory.serializer(), history).encodeToByteArray())
            cache.finishWrite(stream)
        } catch (_: IOException) {
            cache.failWrite(stream)
        }
    }

    suspend fun fetchPage(page: Int): ReleaseNotePage = withContext(Dispatchers.IO) {
        require(page >= 1)
        val request = Request.Builder()
            .url("https://api.github.com/repos/C2CWL/CLmA/releases?per_page=20&page=$page")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "CLmA-Release-History")
            .build()
        client.newCall(request).await().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub releases HTTP ${response.code}")
            val reader = response.body.source()
            val bytes = Buffer()
            while (bytes.size <= MAX_PAGE_BYTES) {
                if (reader.read(bytes, minOf(8192L, MAX_PAGE_BYTES + 1L - bytes.size)) == -1L) break
            }
            if (bytes.size > MAX_PAGE_BYTES) throw IOException("GitHub releases response too large")
            ReleaseNotePage(
                notes = json.decodeFromString<List<ReleaseNote>>(bytes.readUtf8())
                    .filter { !it.draft && it.tag_name.isNotBlank() }
                    .map { it.copy(body = it.body?.take(64_000)) },
                hasMore = response.headers("Link").any {
                    it.split(',').any { link -> link.substringAfter('>').contains("rel=\"next\"") }
                },
            )
        }
    }

    private companion object {
        const val MAX_PAGE_BYTES = 8L * 1024 * 1024
        // Unlike the model HTTP client this has no user interceptors, credentials or redirects.
        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .callTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }
}
