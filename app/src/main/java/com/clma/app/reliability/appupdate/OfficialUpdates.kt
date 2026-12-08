package com.clma.app.reliability.appupdate

import android.os.SystemClock
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

internal data class OfficialApk(val tag: String, val url: String, val sha256: String, val size: Long)

internal object OfficialUpdates {
    const val LATEST = "https://api.github.com/repos/C2CWL/CLmA/releases/latest"
    private val stableTag = Regex("""v?(0|[1-9]\d{0,8})(\.(0|[1-9]\d{0,8})){1,3}""")
    private val digest = Regex("sha256:[A-Fa-f0-9]{64}")
    private const val MAX_RELEASE_JSON = 1_048_576
    private const val MAX_APK = 160L * 1024 * 1024

    fun isNewer(candidate: String, installed: String): Boolean {
        if (!stableTag.matches(candidate) || !stableTag.matches(installed)) return false
        val latest = candidate.removePrefix("v").split('.').map(String::toInt)
        val current = installed.removePrefix("v").split('.').map(String::toInt)
        for (i in 0 until maxOf(latest.size, current.size)) {
            val a = latest.getOrElse(i) { 0 }
            val b = current.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    fun read(json: JSONObject, version: String): OfficialApk? {
        if (json.opt("draft") != false || json.opt("prerelease") != false) return null
        val tag = json.optString("tag_name")
        if (!isNewer(tag, version)) return null
        val name = "CLmA-v${tag.removePrefix("v")}.apk"
        val url = "https://github.com/C2CWL/CLmA/releases/download/$tag/$name"
        val assets = json.optJSONArray("assets") ?: return null
        return (0 until assets.length()).mapNotNull { i ->
            val asset = assets.optJSONObject(i) ?: return@mapNotNull null
            if (asset.optString("name") != name || asset.optString("state") != "uploaded" ||
                asset.optString("browser_download_url") != url
            ) return@mapNotNull null
            val hash = asset.optString("digest")
            val size = asset.optLong("size", -1)
            if (!digest.matches(hash) || size !in 1..MAX_APK) return@mapNotNull null
            OfficialApk(tag, url, hash.substringAfter(':').lowercase(), size)
        }.singleOrNull()
    }

    fun safeAssetRedirect(url: URL): Boolean =
        url.protocol == "https" && url.userInfo == null && url.ref == null && url.port == -1 &&
            url.host in setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com") &&
            url.path.startsWith("/github-production-release-asset")

    fun mayDownload(candidate: String, lastAttempted: String?, attempts: Int, staged: String?): Boolean =
        candidate != staged && (lastAttempted == null ||
            (candidate == lastAttempted && attempts < 2) || isNewer(candidate, lastAttempted))

    fun mayReplace(installedPackage: String, installedCode: Long, installedSigners: Set<String>,
        candidatePackage: String, candidateCode: Long, candidateSigners: Set<String>): Boolean =
        candidatePackage == installedPackage && candidateCode > installedCode &&
            installedSigners.isNotEmpty() && candidateSigners == installedSigners

    fun newConnection(url: URL, opener: (URL) -> HttpURLConnection): HttpURLConnection =
        opener(url).apply {
            connectTimeout = 12_000
            readTimeout = 15_000
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", "CLmA-Official-Updater")
            setRequestProperty("Accept-Encoding", "identity")
        }

    fun fetch(installed: String, opener: (URL) -> HttpURLConnection): OfficialApk? {
        val connection = newConnection(URL(LATEST), opener)
        try {
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            check(connection.responseCode == 200)
            val json = connection.inputStream.buffered().use { stream ->
                val deadline = SystemClock.elapsedRealtime() + 45_000
                val buffer = ByteArray(8192)
                val result = java.io.ByteArrayOutputStream()
                while (true) {
                    check(SystemClock.elapsedRealtime() < deadline)
                    val read = stream.read(buffer)
                    if (read == -1) break
                    check(result.size() + read <= MAX_RELEASE_JSON)
                    result.write(buffer, 0, read)
                }
                result.toString(Charsets.UTF_8.name())
            }
            return read(JSONObject(json), installed)
        } finally {
            connection.disconnect()
        }
    }
}
