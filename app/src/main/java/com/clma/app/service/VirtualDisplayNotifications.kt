package com.clma.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.clma.app.R
import com.clma.app.RouteActivity
import com.clma.app.data.ai.tools.local.VirtualDisplayController
import com.clma.app.utils.NotificationUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.util.UUID

internal object VirtualDisplayNotifications {
    const val ACTION_MANAGE = "com.clma.app.action.MANAGE_VIRTUAL_DISPLAYS"
    private const val CHANNEL = "virtual_displays"
    private const val ID = 17430
    private const val EXTRA_SESSION = "virtual_display_session"
    private val session = UUID.randomUUID().toString()

    fun observe(context: Context, scope: CoroutineScope) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.virtual_display_manage_title), NotificationManager.IMPORTANCE_LOW),
        )
        scope.launch {
            VirtualDisplayController.activeDisplays.collect { update(context, it.size) }
        }
    }

    fun refresh(context: Context) = update(context, VirtualDisplayController.activeDisplays.value.size)

    fun accepts(intent: Intent): Boolean = intent.getStringExtra(EXTRA_SESSION) == session

    private fun update(context: Context, count: Int) {
        if (!shouldShowDisplayNotification(count) ||
            (Build.VERSION.SDK_INT >= 33 && !NotificationUtil.hasNotificationPermission(context))
        ) {
            NotificationUtil.cancel(context, ID)
            return
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val manage = PendingIntent.getActivity(
            context,
            ID,
            Intent(context, RouteActivity::class.java).setAction(ACTION_MANAGE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            flags,
        )
        val close = PendingIntent.getBroadcast(
            context,
            ID,
            Intent(context, CloseVirtualDisplaysReceiver::class.java).putExtra(EXTRA_SESSION, session),
            flags,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.small_icon)
            .setContentTitle(context.getString(R.string.virtual_display_manage_title))
            .setContentText(context.resources.getQuantityString(R.plurals.virtual_display_running_count, count, count))
            .setContentIntent(manage)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .addAction(0, context.getString(R.string.virtual_display_close_all), close)
            .build()
        try {
            context.getSystemService(NotificationManager::class.java)?.notify(ID, notification)
        } catch (_: SecurityException) {
            // The notification permission can change between the check and notify().
        }
    }
}

internal fun shouldShowDisplayNotification(count: Int): Boolean = count > 0

class CloseVirtualDisplaysReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!VirtualDisplayNotifications.accepts(intent)) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                VirtualDisplayController.destroyAll()
            } finally {
                pending.finish()
            }
        }
    }
}
