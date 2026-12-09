package com.clma.app.data.ai.tools

import java.io.File
import java.util.concurrent.TimeUnit

/** Keep persisted chat references alive; only expire old, unreferenced spill files. */
internal object ToolOutputRetention {
    private val orphanGraceMs = TimeUnit.DAYS.toMillis(7)

    suspend fun pruneUnreferenced(
        directory: File,
        nowMs: Long = System.currentTimeMillis(),
        hasReference: suspend (String) -> Boolean,
    ) {
        val olderThan = nowMs - orphanGraceMs
        for (file in directory.listFiles().orEmpty()) {
            if (!file.isFile || file.lastModified() >= olderThan) continue
            if (!hasReference(file.name) && file.lastModified() < olderThan) file.delete()
        }
    }
}
