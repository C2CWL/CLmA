package com.clma.app.data.botmode.routine
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/** Compatibility with WorkManager records from releases that shipped Bot mode. */
class CheckBackWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = Result.success()
}
