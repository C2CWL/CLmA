package com.clma.app.data.ai.tools

import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ToolOutputRetentionTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `startup cleanup keeps referenced and recently written outputs`() = runBlocking {
        val now = System.currentTimeMillis()
        val old = now - TimeUnit.DAYS.toMillis(10)
        fun file(name: String, timestamp: Long): File = folder.newFile(name).apply {
            writeText("result")
            check(setLastModified(timestamp))
        }
        val referenced = file("referenced.txt", old)
        val orphan = file("orphan.txt", old)
        val inFlight = file("fresh.txt", now)
        ToolOutputRetention.pruneUnreferenced(folder.root, now) { it == referenced.name }

        assertTrue(referenced.isFile)
        assertTrue(inFlight.isFile)
        assertFalse(orphan.exists())
    }
}
