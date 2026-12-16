package com.clma.asr.providers

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

internal const val MIC_PERMISSION_MESSAGE = "Microphone permission is required"

/** Socket send queue above which live audio frames are dropped instead of piling up. */
internal const val SEND_QUEUE_LIMIT_BYTES = 100_000L

internal fun Context.canRecordAudio(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
