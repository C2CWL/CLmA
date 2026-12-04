// Adapted from the Bot mode upstream project, server/routine-recovery.ts,
// Copyright 2026 Milind Soni and upstream contributors, Apache License 2.0
// (see the license and attribution in third_party/). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.service

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.uuid.Uuid
import org.koin.java.KoinJavaComponent

class BotQuotaResumeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    // WorkManager persists the worker class name across upgrades. Retired Bot work is inert.
    override suspend fun doWork(): Result = Result.success()

    companion object {
        private const val CONVERSATION_ID = "conversation_id"

        internal fun request(conversationId: Uuid, retryAt: Long) =
            OneTimeWorkRequestBuilder<BotQuotaResumeWorker>()
                .setInputData(workDataOf(CONVERSATION_ID to conversationId.toString()))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInitialDelay((retryAt - System.currentTimeMillis()).coerceAtLeast(0), TimeUnit.MILLISECONDS)
                .build()
    }
}
