package com.clma.common.android

import android.content.Context
import java.io.File

private fun File.existingDir(): File = apply { if (!isDirectory) mkdirs() }

/** Folder for temporary files inside the app cache: <cacheDir>/temp. Created on first access. */
val Context.appTempFolder: File
    get() = File(cacheDir, "temp").existingDir()

/** Folder for a named disk cache inside the app cache: <cacheDir>/disk_cache/<namespace>. Created on first access. */
fun Context.getCacheDirectory(namespace: String): File =
    File(File(cacheDir, "disk_cache"), namespace).existingDir()
