package com.clma.common.cache

import java.io.File
import java.io.IOException

/** Creates the directory that will contain [file] when it does not exist yet. */
internal fun ensureParentDir(file: File) {
    val folder = file.absoluteFile.parentFile ?: return
    if (folder.isDirectory) return
    if (!folder.mkdirs() && !folder.isDirectory) {
        throw IOException("Failed to create directory: $folder")
    }
}

/**
 * Writes [content] to "<name>.tmp" next to [file] and then renames it over [file].
 * If the platform refuses to rename over an existing file, the old file is deleted first and the rename retried.
 */
internal fun atomicWrite(file: File, content: String) {
    ensureParentDir(file)
    val staging = File(file.absoluteFile.parentFile, file.name + ".tmp")
    staging.writeText(content)

    if (staging.renameTo(file)) return
    if (file.exists()) {
        if (!file.delete()) throw IOException("Failed to delete $file for atomic write")
        if (!staging.renameTo(file)) throw IOException("Failed to replace $file with temp file")
    } else {
        throw IOException("Failed to move temp file to $file")
    }
}
