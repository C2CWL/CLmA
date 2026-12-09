package com.clma.app.reliability

import com.clma.app.utils.Version
import com.clma.common.http.await
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer

internal data class BundledReleaseNote(val version: String, val body: String)

internal fun sortedBundledReleaseNotes(notes: List<BundledReleaseNote>): List<BundledReleaseNote> =
    notes.sortedByDescending { Version(it.version.removePrefix("v")) }

internal fun isInstalledRelease(tag: String, installed: String): Boolean =
    tag.trim().removePrefix("v") == installed.trim().removePrefix("v")

internal fun isOfficialVersionNewer(latest: String, installed: String): Boolean =
    Version.compare(latest.removePrefix("v"), installed.removePrefix("v")) > 0

/** Metadata-only version check for the explicit Settings action; independent of installation. */
internal object OfficialReleaseVersionChecker {
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class LatestRelease(val tag_name: String)

    suspend fun checkLatestTag(): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/C2CWL/CLmA/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "CLmA-Update-Check")
            .build()
        client.newCall(request).await().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub release HTTP ${response.code}")
            val reader = response.body.source()
            val buffer = Buffer()
            val maxBytes = 2L * 1024 * 1024
            while (buffer.size <= maxBytes) {
                if (reader.read(buffer, minOf(8192L, maxBytes + 1L - buffer.size)) == -1L) break
            }
            if (buffer.size > maxBytes) throw IOException("GitHub release response too large")
            json.decodeFromString<LatestRelease>(buffer.readUtf8()).tag_name
                .takeIf { it.matches(Regex("""v?\d+(?:\.\d+){1,2}(?:[+-][\w.+-]+)?""")) }
                ?: throw IOException("Missing or unsupported release version")
        }
    }
}
