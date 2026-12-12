package com.clma.app.data.providercompat

import android.content.Context
import android.util.AtomicFile
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.clma.ai.util.AppNetwork
import com.clma.app.BuildConfig
import okhttp3.Request
import okio.Buffer
import okio.Source
import okio.source
import java.io.File
import java.util.concurrent.TimeUnit

internal object ProviderCompatVersions {
    @Volatile
    var current: ProviderCompatManifest? = null
        private set

    private var loaded = false
    private val key by lazy { ProviderCompatProtocol.publicKey(BuildConfig.PROVIDER_COMPAT_PUBLIC_KEY) }

    fun schedule(context: Context) {
        // Local and third-party builds without a trusted key do not make any update requests.
        if (BuildConfig.PROVIDER_COMPAT_PUBLIC_KEY.isBlank()) return
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "provider-compat-config",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ProviderCompatWorker>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }

    private fun cache(context: Context) = AtomicFile(File(context.noBackupFilesDir, "provider-compat-v1"))

    @Synchronized
    fun restore(context: Context) {
        if (loaded) return
        val publicKey = key ?: return
        current = runCatching {
            cache(context).openRead().source().use { source ->
                readBounded(source)?.let { ProviderCompatProtocol.verify(it, publicKey) }
            }
        }.getOrNull()
        loaded = true
    }

    @Synchronized
    fun accept(context: Context, bytes: ByteArray) {
        val publicKey = key ?: return
        restore(context)
        val next = ProviderCompatProtocol.verify(bytes, publicKey, current?.revision ?: 0) ?: return
        val cache = cache(context)
        val output = cache.startWrite()
        try {
            output.write(bytes)
            cache.finishWrite(output)
        } catch (failure: Exception) {
            cache.failWrite(output)
            throw failure
        }
        current = next
    }
}

class ProviderCompatWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        if (BuildConfig.PROVIDER_COMPAT_PUBLIC_KEY.isBlank()) return Result.success()
        ProviderCompatVersions.restore(applicationContext)
        return try {
            // Same app proxy as other downloads, but never send provider credentials or follow redirects.
            val client = AppNetwork.client.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .callTimeout(15, TimeUnit.SECONDS)
                .build()
            val request = Request.Builder()
                .url("https://raw.githubusercontent.com/C2CWL/CLmA/provider-compat/v1.txt")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body ?: return@use
                    readBounded(body.source())?.let { ProviderCompatVersions.accept(applicationContext, it) }
                }
            }
            Result.success()
        } catch (_: java.io.IOException) {
            if (runAttemptCount < 2) Result.retry() else Result.success()
        }
    }
}

private fun readBounded(source: Source): ByteArray? {
    val max = ProviderCompatProtocol.MAX_BYTES.toLong()
    val bytes = Buffer()
    while (bytes.size <= max) {
        if (source.read(bytes, max + 1 - bytes.size) == -1L) return bytes.readByteArray()
    }
    return null
}
