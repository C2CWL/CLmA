// Adapted from the Bot mode upstream project, server/routine-recovery.ts,
// Copyright 2026 Milind Soni and upstream contributors, Apache License 2.0
// (see the license and attribution in third_party/). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class BotQuotaResumeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    // WorkManager persists the worker class name across upgrades. Retired Bot work is inert.
    override suspend fun doWork(): Result = Result.success()
}
