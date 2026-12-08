package com.clma.app.reliability.appupdate

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.clma.app.BuildConfig
import com.clma.app.R
import com.clma.app.service.ChatService
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext

internal object AppUpdatePrefs {
    const val CHECK = "check"
    const val CELLULAR = "allow_cellular"
    const val DOWNLOAD = "download"
    const val INSTALL = "install"
    const val AVAILABLE = "available"
    const val ATTEMPTED_DOWNLOAD = "download_attempt"
    const val DOWNLOAD_ATTEMPTS = "download_attempts"
    const val STAGED = "staged"
    const val STAGED_HASH = "staged_hash"
    const val ATTEMPTED_INSTALL = "install_attempt"
    const val SESSION = "session"
    const val RESULT = "result"
    private const val WORK = "official-app-updates-v1"

    fun get(context: Context) = context.getSharedPreferences("official_app_updates", Context.MODE_PRIVATE)
    fun apk(context: Context) = File(context.noBackupFilesDir, "official-update.apk")

    fun configure(context: Context, key: String, enabled: Boolean) {
        val p = get(context)
        val editor = p.edit().putBoolean(key, enabled)
        if (!enabled && key == CHECK) editor.putBoolean(DOWNLOAD, false)
        if (!enabled && (key == CHECK || key == DOWNLOAD)) editor.putBoolean(INSTALL, false)
        editor.apply()
        val manager = WorkManager.getInstance(context)
        if (!p.getBoolean(CHECK, false)) {
            manager.cancelUniqueWork(WORK)
        } else if (key == CHECK) {
            manager.enqueueUniquePeriodicWork(
                WORK, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<OfficialUpdateWorker>(24, TimeUnit.HOURS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build(),
            )
        }
        if (!p.getBoolean(INSTALL, false)) {
            val session = p.getInt(SESSION, -1)
            if (session >= 0) runCatching { context.packageManager.packageInstaller.abandonSession(session) }
            p.edit().remove(SESSION).remove(RESULT).apply()
            context.getSystemService(NotificationManager::class.java).cancel(UpdateInstallReceiver.NOTICE)
        }
    }
}

class OfficialUpdateWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        val p = AppUpdatePrefs.get(context)
        val apk = AppUpdatePrefs.apk(context)
        val partial = File(apk.parentFile, "official-update-part.apk")
        partial.delete()
        val staged = p.getString(AppUpdatePrefs.STAGED, null)
        if (staged != null && !OfficialUpdates.isNewer(staged, BuildConfig.VERSION_NAME)) {
            apk.delete()
            p.edit().remove(AppUpdatePrefs.STAGED).remove(AppUpdatePrefs.STAGED_HASH).apply()
        }
        if (!p.getBoolean(AppUpdatePrefs.CHECK, false)) return@withContext Result.success()
        if (busy()) return@withContext Result.retry()
        val knownSession = p.getInt(AppUpdatePrefs.SESSION, -1)
        if (knownSession >= 0 && context.packageManager.packageInstaller.getSessionInfo(knownSession) == null) {
            p.edit().remove(AppUpdatePrefs.SESSION).remove(AppUpdatePrefs.RESULT).apply()
            context.getSystemService(NotificationManager::class.java)?.cancel(UpdateInstallReceiver.NOTICE)
        }
        try {
            val network = allowedNetwork(context) ?: return@withContext Result.success()
            val asset = OfficialUpdates.fetch(BuildConfig.VERSION_NAME) {
                check(allowedNetwork(context) == network)
                network.openConnection(it) as HttpURLConnection
            }
            p.edit().putString(AppUpdatePrefs.AVAILABLE, asset?.tag).apply()
            if (asset == null || !p.getBoolean(AppUpdatePrefs.DOWNLOAD, false) || busy()) {
                return@withContext Result.success()
            }
            val previousDownload = p.getString(AppUpdatePrefs.ATTEMPTED_DOWNLOAD, null)
            val attempts = p.getInt(AppUpdatePrefs.DOWNLOAD_ATTEMPTS, 0)
            if (OfficialUpdates.mayDownload(asset.tag, previousDownload, attempts, staged)) {
                if (allowedNetwork(context) != network) return@withContext Result.success()
                // Bound repeat traffic even if download fails or the process dies mid-write.
                val attempt = if (previousDownload == asset.tag) attempts + 1 else 1
                if (!p.edit().putString(AppUpdatePrefs.ATTEMPTED_DOWNLOAD, asset.tag)
                        .putInt(AppUpdatePrefs.DOWNLOAD_ATTEMPTS, attempt).commit()
                ) {
                    return@withContext Result.failure()
                }
                download(context, asset, network, partial)
                check(verifyApk(context, partial))
                if (!p.getBoolean(AppUpdatePrefs.DOWNLOAD, false)) return@withContext Result.success()
                check(partial.renameTo(apk))
                check(p.edit().putString(AppUpdatePrefs.STAGED, asset.tag)
                    .putString(AppUpdatePrefs.STAGED_HASH, asset.sha256).commit())
            }
            val previousInstall = p.getString(AppUpdatePrefs.ATTEMPTED_INSTALL, null)
            if (p.getBoolean(AppUpdatePrefs.INSTALL, false) && canRequestInstall(context) && !busy() && screenOff(context) &&
                p.getInt(AppUpdatePrefs.SESSION, -1) == -1 &&
                p.getString(AppUpdatePrefs.STAGED, null) == asset.tag &&
                p.getString(AppUpdatePrefs.STAGED_HASH, null) == asset.sha256 &&
                (previousInstall == null || OfficialUpdates.isNewer(asset.tag, previousInstall))
            ) {
                check(apk.length() == asset.size && sha256(apk) == asset.sha256 && verifyApk(context, apk))
                commitInstall(context, asset, apk)
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.failure()
        } finally {
            partial.delete()
        }
    }

    private suspend fun commitInstall(context: Context, asset: OfficialApk, apk: File) {
        val p = AppUpdatePrefs.get(context)
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(asset.size)
            // Ask Android whether its ordinary self-update policy permits unattended installation.
            // The OS may still enforce user confirmation or reject it.
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        var committed = false
        try {
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, asset.size).use { output ->
                    apk.inputStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buffer)
                            if (n == -1) break
                            output.write(buffer, 0, n)
                        }
                    }
                    session.fsync(output)
                }
                if (busy() || !p.getBoolean(AppUpdatePrefs.INSTALL, false) || !canRequestInstall(context)) return
                val callback = PendingIntent.getBroadcast(
                    context, id, Intent(context, UpdateInstallReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or
                        (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0),
                )
                check(p.edit().putInt(AppUpdatePrefs.SESSION, id)
                    .putString(AppUpdatePrefs.ATTEMPTED_INSTALL, asset.tag)
                    .remove(AppUpdatePrefs.RESULT).commit())
                // Final recheck and commit on main so lifecycle events cannot interleave.
                withContext(Dispatchers.Main.immediate) {
                    if (!busy() && screenOff(context) && p.getBoolean(AppUpdatePrefs.CHECK, false) &&
                        p.getBoolean(AppUpdatePrefs.DOWNLOAD, false) &&
                        p.getBoolean(AppUpdatePrefs.INSTALL, false) && canRequestInstall(context)
                    ) {
                        session.commit(callback.intentSender)
                        committed = true
                    } else {
                        p.edit().remove(AppUpdatePrefs.ATTEMPTED_INSTALL).commit()
                    }
                }
            }
        } finally {
            if (!committed) {
                runCatching { installer.abandonSession(id) }
                if (p.getInt(AppUpdatePrefs.SESSION, -1) == id) {
                    p.edit().remove(AppUpdatePrefs.SESSION).apply()
                }
            }
        }
    }

    private fun screenOff(context: Context): Boolean = !context.getSystemService(PowerManager::class.java).isInteractive

    private suspend fun busy(): Boolean = withContext(Dispatchers.Main.immediate) {
        ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) ||
            runCatching { GlobalContext.get().get<ChatService>().hasActiveUpdateBlockingWork() }.getOrDefault(true)
    }

    private fun allowedNetwork(context: Context): Network? {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val network = manager.activeNetwork ?: return null
        val caps = manager.getNetworkCapabilities(network) ?: return null
        return network.takeIf {
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
                (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    (AppUpdatePrefs.get(context).getBoolean(AppUpdatePrefs.CELLULAR, false) &&
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)))
        }
    }

    private suspend fun download(context: Context, asset: OfficialApk, network: Network, file: File) {
        val hash = MessageDigest.getInstance("SHA-256")
        var url = URL(asset.url)
        val deadline = SystemClock.elapsedRealtime() + TimeUnit.MINUTES.toMillis(4)
        repeat(3) {
            check(allowedNetwork(context) == network)
            val connection = OfficialUpdates.newConnection(url) { network.openConnection(it) as HttpURLConnection }
            try {
                when (connection.responseCode) {
                    301, 302, 303, 307, 308 -> {
                        url = URL(connection.getHeaderField("Location") ?: error("Missing redirect"))
                        check(OfficialUpdates.safeAssetRedirect(url))
                    }
                    200 -> {
                        val contentLength = connection.contentLengthLong
                        check(contentLength == -1L || contentLength == asset.size)
                        check(checkNotNull(file.parentFile).usableSpace >= asset.size * 2)
                        var size = 0L
                        connection.inputStream.buffered().use { input ->
                            file.outputStream().buffered().use { out ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    check(SystemClock.elapsedRealtime() < deadline)
                                    check(allowedNetwork(context) == network && AppUpdatePrefs.get(context)
                                        .getBoolean(AppUpdatePrefs.DOWNLOAD, false))
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    size += read
                                    check(size <= asset.size)
                                    hash.update(buffer, 0, read)
                                    out.write(buffer, 0, read)
                                }
                            }
                        }
                        check(size == asset.size && hex(hash.digest()) == asset.sha256)
                        return
                    }
                    else -> error("Unexpected APK response")
                }
            } finally {
                connection.disconnect()
            }
        }
        error("Too many redirects")
    }

    private fun sha256(file: File): String {
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val bytes = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(bytes)
                if (read == -1) break
                hash.update(bytes, 0, read)
            }
        }
        return hex(hash.digest())
    }

    @Suppress("DEPRECATION")
    private fun verifyApk(context: Context, file: File): Boolean {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val installed = pm.getPackageInfo(context.packageName, flags)
        val candidate = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: return false
        fun PackageInfo.code() = if (Build.VERSION.SDK_INT >= 28) longVersionCode else versionCode.toLong()
        fun PackageInfo.signers() =
            (if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures)?.map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }?.toSet().orEmpty()
        return OfficialUpdates.mayReplace(
            context.packageName, installed.code(), installed.signers(),
            candidate.packageName, candidate.code(), candidate.signers(),
        )
    }

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
}

internal fun canRequestInstall(context: Context): Boolean =
    context.packageManager.canRequestPackageInstalls() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED) &&
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        context.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(UpdateInstallReceiver.CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val p = AppUpdatePrefs.get(context)
        val session = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        if (session < 0 || session != p.getInt(AppUpdatePrefs.SESSION, -1)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirmation = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (confirmation == null || !p.getBoolean(AppUpdatePrefs.INSTALL, false) || !canRequestInstall(context)) {
                    runCatching { context.packageManager.packageInstaller.abandonSession(session) }
                    p.edit().remove(AppUpdatePrefs.SESSION).putInt(AppUpdatePrefs.RESULT, PackageInstaller.STATUS_FAILURE).apply()
                    return
                }
                manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.app_update_title), NotificationManager.IMPORTANCE_DEFAULT))
                val click = PendingIntent.getActivity(context, session, confirmation, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                manager.notify(NOTICE, NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(context.getString(R.string.app_update_confirm_title))
                    .setContentText(context.getString(R.string.app_update_confirm_text))
                    .setContentIntent(click).setAutoCancel(true).build())
                p.edit().putInt(AppUpdatePrefs.RESULT, status).apply()
            }
            else -> {
                manager.cancel(NOTICE)
                AppUpdatePrefs.apk(context).delete()
                p.edit().remove(AppUpdatePrefs.SESSION).remove(AppUpdatePrefs.STAGED)
                    .remove(AppUpdatePrefs.STAGED_HASH).putInt(AppUpdatePrefs.RESULT, status).apply()
            }
        }
    }

    companion object {
        const val CHANNEL = "official_app_updates"
        const val NOTICE = 83155
    }
}
