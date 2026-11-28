// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/host/person-waits.ts, server/routes/waits.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE).
// Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import androidx.work.workDataOf
import com.clma.app.R
import com.clma.app.RouteActivity
import com.clma.app.data.botmode.inbox.BotInboxStore
import com.clma.app.data.botmode.inbox.PersonFollowUp
import com.clma.app.data.botmode.inbox.inboxLastUserMessage
import com.clma.app.data.botmode.settings.BotModeSettingsStore
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.model.isBot
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.utils.sendNotification
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.uuid.Uuid
import org.koin.java.KoinJavaComponent

class BotFollowUpWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        checkFollowUp()
        Result.success()
    } catch (_: IOException) {
        Result.retry()
    }

    private suspend fun checkFollowUp() {
        val threadId = inputData.getString(THREAD_ID) ?: return
        val followUpId = inputData.getString(FOLLOW_UP_ID) ?: return
        val store = BotInboxStore(applicationContext)
        val item = store.state.first().followUps[threadId]?.takeIf { it.id == followUpId && !it.reminded } ?: return
        val koin = KoinJavaComponent.getKoin()
        val settings = koin.get<SettingsStore>().settingsFlow.first { !it.init }
        val bot = settings.assistants.firstOrNull { it.isBot && it.id.toString() == item.assistantId }
        val thread = if (bot != null) koin.get<ConversationRepository>().getConversationById(Uuid.parse(threadId)) else null
        if (thread == null || thread.assistantId != bot?.id || !item.isWaiting(thread.inboxLastUserMessage())) {
            store.update { state ->
                if (state.followUps[threadId]?.id == item.id) state.copy(followUps = state.followUps - threadId)
                else state
            }
            return
        }

        val notifications = koin.get<BotModeSettingsStore>().settings.first()
        if (notifications.notifyFollowUps &&
            store.state.first().followUps[threadId]?.id == item.id
        ) postReminder(threadId, item)
        store.update { state ->
            if (state.followUps[threadId]?.id == item.id) {
                state.copy(followUps = state.followUps + (threadId to item.copy(reminded = true)))
            } else state
        }
    }

    private fun postReminder(threadId: String, item: PersonFollowUp) {
        val context = applicationContext
        val title = context.getString(R.string.bot_inbox_follow_up_reminder)
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, title, NotificationManager.IMPORTANCE_DEFAULT)
        )
        val notificationId = (threadId.hashCode() and 0x0FFFFFFF) or 0x30000000
        val intent = Intent(context, RouteActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("conversationId", threadId)
        }
        context.sendNotification(CHANNEL_ID, notificationId) {
            this.title = title
            content = context.getString(R.string.bot_inbox_waiting_detail, item.person, item.subject)
            autoCancel = true
            onlyAlertOnce = true
            useBigTextStyle = true
            contentIntent = PendingIntent.getActivity(
                context, notificationId, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }

    companion object {
        private const val CHANNEL_ID = "bot_follow_ups"
        private const val THREAD_ID = "thread_id"
        private const val FOLLOW_UP_ID = "follow_up_id"

        internal suspend fun schedule(context: Context, threadId: Uuid, item: PersonFollowUp) {
            val key = threadId.toString()
            val request = OneTimeWorkRequestBuilder<BotFollowUpWorker>()
                .setInputData(workDataOf(THREAD_ID to key, FOLLOW_UP_ID to item.id))
                .setInitialDelay((item.dueAt - System.currentTimeMillis()).coerceAtLeast(0), TimeUnit.MILLISECONDS)
                .build()
            // Commit the durable check before publishing its record. A worker whose record
            // was replaced, cancelled or never published exits without notifying.
            WorkManager.getInstance(context).enqueue(request).await()
            BotInboxStore(context).update { it.copy(followUps = it.followUps + (key to item)) }
        }
    }
}
