package com.clma.app.data.sync

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class LocalBackupsTest {
    @Test fun plainAndManualRestoresBypassTheSavedPassword() = runBlocking {
        val prompt = LocalRestoreResult.ASK_ARCHIVE_PASSWORD
        val unexpected = { error("Unexpected password lookup") }
        val attempts = mutableListOf<String>()
        assertEquals(LocalRestoreResult.STAGED, stageLocalBackup(null, null, unexpected) { attempts.add(it) })
        assertEquals(LocalRestoreResult.STAGED, stageLocalBackup(prompt, "old", unexpected) { attempts.add(it) })
        assertEquals(listOf("", "old"), attempts)
    }

    @Test fun savedPasswordIsTriedOnceAndOnlyAuthenticationErrorsPrompt() = runBlocking {
        val prompt = LocalRestoreResult.ASK_ARCHIVE_PASSWORD
        val attempts = mutableListOf<String>()
        assertEquals(prompt, stageLocalBackup(prompt, null, { null }) { error("No password") })
        val result = stageLocalBackup(prompt, null, { "saved" }) {
            attempts.add(it)
            throw ArchiveAuthenticationException("wrong", IOException())
        }
        assertEquals(prompt, result)
        assertEquals(listOf("saved"), attempts)
        val failure = IOException("disk full")
        val error = runCatching {
            stageLocalBackup(prompt, null, { "saved" }) { throw failure }
        }.exceptionOrNull()
        assertSame(failure, error)
    }
}
