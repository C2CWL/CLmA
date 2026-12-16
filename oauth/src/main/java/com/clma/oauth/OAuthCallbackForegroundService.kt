package com.clma.oauth

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * Foreground service that keeps the process (and the loopback callback server) alive while the
 * user is in the browser authorizing. It runs as long as at least one session holds it; sessions
 * are reference-counted by id through [acquire] and [release].
 */
class OAuthCallbackForegroundService : Service() {
    private var inForeground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Holders.anyActive()) {
            leaveForegroundAndStop()
            return START_NOT_STICKY
        }
        val ok = tryEnterForeground()
        Holders.onForegroundResult(ok)
        if (!ok) leaveForegroundAndStop()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        dropForeground()
        Holders.onServiceGone()
        super.onDestroy()
    }

    private fun tryEnterForeground(): Boolean = try {
        ensureChannel()
        val notification = ongoingNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        inForeground = true
        true
    } catch (t: Throwable) {
        Log.e(LOG_TAG, "could not enter foreground", t)
        false
    }

    private fun dropForeground() {
        if (!inForeground) return
        stopForeground(STOP_FOREGROUND_REMOVE)
        inForeground = false
    }

    private fun leaveForegroundAndStop() {
        dropForeground()
        stopSelf()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.oauth_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        )
        channel.setShowBadge(false)
        channel.enableVibration(false)
        manager.createNotificationChannel(channel)
    }

    private fun ongoingNotification(): Notification {
        val openApp = packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
            PendingIntent.getActivity(
                this,
                NOTIFICATION_ID,
                launch,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.oauth_ic_notification)
            .setContentTitle(getString(R.string.oauth_notification_title))
            .setContentText(getString(R.string.oauth_notification_text))
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (openApp != null) builder.setContentIntent(openApp)
        return builder.build()
    }

    /** Process-wide bookkeeping of which sessions currently need the service. */
    private object Holders {
        private val lock = Any()
        private val ids = HashSet<String>()
        private val waiting = HashMap<String, CompletableDeferred<Boolean>>()
        private var running = false

        /** Returns null if [id] is already held, otherwise the signal to wait on and whether to start. */
        fun register(id: String): Pair<CompletableDeferred<Boolean>, Boolean>? = synchronized(lock) {
            if (!ids.add(id)) return null
            val signal = CompletableDeferred<Boolean>()
            if (running) {
                signal.complete(true)
                signal to false
            } else {
                waiting[id] = signal
                signal to true
            }
        }

        fun failStart(id: String) {
            synchronized(lock) { waiting.remove(id)?.complete(false) }
        }

        /** Returns true when this was the last holder and the service should stop. */
        fun unregister(id: String): Boolean = synchronized(lock) {
            if (!ids.remove(id)) return false
            waiting.remove(id)?.cancel()
            if (ids.isEmpty()) {
                running = false
                true
            } else {
                false
            }
        }

        fun anyActive(): Boolean = synchronized(lock) { ids.isNotEmpty() }

        fun onForegroundResult(ok: Boolean) {
            synchronized(lock) {
                running = ok
                waiting.values.forEach { it.complete(ok) }
                waiting.clear()
                if (!ok) ids.clear()
            }
        }

        fun onServiceGone() {
            synchronized(lock) { running = false }
        }
    }

    companion object {
        private const val LOG_TAG = "OAuthCallbackFgs"
        private const val ACTION_HOLD = "com.clma.oauth.action.HOLD_CALLBACK_SERVER"
        // Channel id and notification id are visible to the system; keep them stable.
        private const val CHANNEL_ID = "oauth_callback"
        private const val NOTIFICATION_ID = 24_001
        private val START_DEADLINE = 5.seconds

        /**
         * Holds the service for [sessionId]. Suspends until the service is in the foreground
         * (true) or failed / timed out (false; the hold is dropped again). Re-acquiring an id that
         * is already held returns true immediately.
         */
        internal suspend fun acquire(context: Context, sessionId: String): Boolean {
            val app = context.applicationContext
            val (signal, mustStart) = Holders.register(sessionId) ?: return true
            if (mustStart) {
                try {
                    val intent = Intent(app, OAuthCallbackForegroundService::class.java).setAction(ACTION_HOLD)
                    ContextCompat.startForegroundService(app, intent)
                } catch (t: Throwable) {
                    Log.e(LOG_TAG, "could not start service", t)
                    Holders.failStart(sessionId)
                }
            }
            val ok = withTimeoutOrNull(START_DEADLINE) { signal.await() } ?: false
            if (!ok) release(app, sessionId)
            return ok
        }

        /** Drops the hold for [sessionId]; stops the service when nobody holds it any more. */
        internal fun release(context: Context, sessionId: String) {
            val app = context.applicationContext
            if (Holders.unregister(sessionId)) {
                app.stopService(Intent(app, OAuthCallbackForegroundService::class.java))
            }
        }
    }
}
