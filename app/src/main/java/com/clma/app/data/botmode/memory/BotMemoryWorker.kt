package com.clma.app.data.botmode.memory

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/** Compatibility with WorkManager records from releases that shipped Bot mode. */
class BotMemoryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = Result.success()

    companion object {
        @Suppress("UNUSED_PARAMETER")
        internal fun schedule(context: Context, id: kotlin.uuid.Uuid, enabled: Boolean) = Unit
    }
}
