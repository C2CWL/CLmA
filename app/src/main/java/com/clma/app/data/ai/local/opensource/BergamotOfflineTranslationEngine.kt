package com.clma.app.data.ai.local.opensource

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Process
import com.clma.app.data.ai.local.OfflineTranslationEngine
import com.clma.app.data.ai.local.OfflineTranslationError
import com.clma.app.data.ai.local.OfflineTranslationException
import com.duckduckgo.translatekit.ModelSpec
import com.duckduckgo.translatekit.TranslateKit
import com.duckduckgo.translatekit.TranslationModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/** Apache-2.0 TranslateKit/Bergamot, executing only on-device with a verified model. */
internal class BergamotOfflineTranslationEngine(context: Context) : OfflineTranslationEngine {
    private val app = context.applicationContext
    private val root get() = File(app.noBackupFilesDir, "offline-translation/bergamot")
    // No user cookies, API headers, request logs, user text, or network redirect.
    private val downloader = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val verified = mutableMapOf<String, List<BergamotModelStamp>>()

    override fun supports(source: String, target: String): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && Process.is64Bit() &&
            Build.SUPPORTED_ABIS.any { it == "arm64-v8a" || it == "x86_64" } &&
            BergamotPacks.route(source, target) != null

    override suspend fun isReady(source: String, target: String): Boolean =
        if (!supports(source, target)) false
        else withContext(Dispatchers.IO) {
            operations.withLock { requireRoute(source, target).all { installed(it) } }
        }

    /** Bytes still needed for this direction; installed legs shared by other directions are not re-downloaded. */
    override suspend fun downloadBytes(source: String, target: String): Long? =
        if (!supports(source, target)) null
        else withContext(Dispatchers.IO) {
            operations.withLock {
                requireRoute(source, target).filterNot { installed(it) }.sumOf { it.packedBytes }
            }
        }

    override suspend fun download(source: String, target: String, wifiOnly: Boolean) {
        val route = requireRoute(source, target)
        withContext(Dispatchers.IO) {
            mapError(OfflineTranslationError.DOWNLOAD_FAILED) {
                operations.withLock {
                    route.forEach { pack -> if (!installed(pack)) downloadPack(pack, wifiOnly) }
                }
            }
        }
    }

    private suspend fun downloadPack(pack: BergamotPack, wifiOnly: Boolean) {
        if (wifiOnly) requireWifi()
        val base = root.apply { mkdirs() }
        val destination = installedDirectory(pack)
        val stage = File(base, "${pack.localId}.pending")
        check(!stage.exists() || stage.deleteRecursively()) { "Cannot clear incomplete model download" }
        check(stage.mkdir()) { "Cannot create model download directory" }
        try {
            for (artifact in pack.artifacts) {
                downloadArtifact(pack, artifact, File(stage, artifact.fileName), wifiOnly)
            }
            // A complete verified leg can be reused even if the next leg fails.
            check(!destination.exists() || destination.deleteRecursively()) { "Cannot replace invalid model" }
            Files.move(stage.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE)
            verified[pack.localId] = requireNotNull(stamps(pack, destination))
        } finally {
            if (stage.exists()) stage.deleteRecursively()
        }
    }

    override suspend fun translate(source: String, target: String, text: String): String {
        if (text.isBlank()) {
            requireRoute(source, target)
            return text
        }
        return withTranslator(source, target) { it(text) }
    }

    override suspend fun <T> withTranslator(
        source: String,
        target: String,
        block: suspend (suspend (String) -> String) -> T,
    ): T {
        val route = requireRoute(source, target)
        return withContext(Dispatchers.IO) {
            mapError(OfflineTranslationError.TRANSLATION_FAILED) {
                operations.withLock {
                    if (!route.all { installed(it) }) {
                        throw OfflineTranslationException(OfflineTranslationError.MODEL_NOT_DOWNLOADED)
                    }
                    TranslateKit.init(app)
                    check(TranslateKit.isInitialized()) { "Bergamot native runtime did not initialize" }
                    val first = openModel(route.first())
                    try {
                        val second = route.getOrNull(1)?.let(::openModel)
                        try {
                            block { text ->
                                if (text.isBlank()) text
                                else {
                                    val intermediate = first.translateNonBlank(text)
                                    currentCoroutineContext().ensureActive()
                                    second?.translateNonBlank(intermediate) ?: intermediate
                                }
                            }
                        } finally {
                            second?.close()
                        }
                    } finally {
                        first.close()
                    }
                }
            }
        }
    }

    private fun TranslationModel.translateNonBlank(input: String): String =
        translate(input, isHtml = false).text.also {
            check(it.isNotBlank()) { "Bergamot produced no text" }
        }

    private fun openModel(pack: BergamotPack): TranslationModel {
        val dir = installedDirectory(pack)
        return TranslateKit.loadModel(
            ModelSpec(
                sourceLang = pack.source,
                targetLang = pack.target,
                modelPath = File(dir, pack.weights.fileName).absolutePath,
                vocabPaths = pack.vocabs.map { File(dir, it.fileName).absolutePath },
                shortlistPath = File(dir, pack.shortlist.fileName).absolutePath,
                numWorkers = 1,
            ),
        )
    }

    private fun requireRoute(source: String, target: String): List<BergamotPack> {
        if (!supports(source, target)) throw OfflineTranslationException(OfflineTranslationError.UNSUPPORTED_LANGUAGE)
        return requireNotNull(BergamotPacks.route(source, target))
    }

    private fun installedDirectory(pack: BergamotPack) = File(root, pack.localId)

    private fun stamps(pack: BergamotPack, dir: File): List<BergamotModelStamp>? =
        pack.artifacts.map { BergamotModelStamp.of(it, File(dir, it.fileName)) ?: return null }

    private suspend fun installed(pack: BergamotPack): Boolean {
        val dir = installedDirectory(pack)
        val before = stamps(pack, dir) ?: return false
        if (verified[pack.localId] == before) return true
        try {
            for (artifact in pack.artifacts) {
                File(dir, artifact.fileName).inputStream().buffered().use { verifyBergamotBytes(it, artifact) }
            }
        } catch (_: IOException) {
            return false
        } catch (_: IllegalStateException) {
            return false
        }
        if (before != stamps(pack, dir)) return false
        verified[pack.localId] = before
        return true
    }

    private suspend fun downloadArtifact(pack: BergamotPack, artifact: BergamotArtifact, file: File, wifiOnly: Boolean) {
        if (wifiOnly) requireWifi()
        val request = Request.Builder()
            .url(pack.url(artifact))
            .header("Accept-Encoding", "identity")
            .get()
            .build()
        downloader.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Mozilla model download failed: HTTP ${response.code}")
            val body = response.body ?: throw IOException("Mozilla model response was empty")
            val length = body.contentLength()
            if (length >= 0 && length != artifact.packedBytes) throw IOException("Unexpected archive length")
            GZIPInputStream(body.byteStream().buffered()).use { source ->
                file.outputStream().buffered().use { output ->
                    verifyBergamotBytes(source, artifact, output) { if (wifiOnly) requireWifi() }
                }
            }
        }
    }

    private fun requireWifi() {
        val network = app.getSystemService(ConnectivityManager::class.java)
        val cap = network?.getNetworkCapabilities(network.activeNetwork)
        if (cap == null || !cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            !cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        ) {
            throw IOException("An unmetered Wi-Fi connection is required to download this model")
        }
    }

    private suspend fun <T> mapError(reason: OfflineTranslationError, action: suspend () -> T): T =
        try {
            action()
        } catch (e: CancellationException) {
            throw e
        } catch (e: OfflineTranslationException) {
            throw e
        } catch (e: LinkageError) {
            throw OfflineTranslationException(reason, e)
        } catch (e: Exception) {
            throw OfflineTranslationException(reason, e)
        }

    // TranslateKit 0.1.0 native API isn't thread-safe. Serialize both
    // offline inference and model operations across app instances in this process.
    private companion object {
        val operations = Mutex()
    }
}
