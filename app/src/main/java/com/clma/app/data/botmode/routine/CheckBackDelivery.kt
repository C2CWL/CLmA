package com.clma.app.data.botmode.routine
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.time.ZoneId

internal fun routineZone(timezone: String?): ZoneId =
    timezone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()

/** Archived check-back data is retained without scheduling or mutating it. */
@Suppress("UNUSED_PARAMETER")
object CheckBackDelivery {
    suspend fun cancel(context: Context, store: RoutineStore, id: String, conversationId: String): Boolean = false
    suspend fun recover(context: Context, store: RoutineStore) = Unit
}

class CheckBackWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = Result.success()
}
