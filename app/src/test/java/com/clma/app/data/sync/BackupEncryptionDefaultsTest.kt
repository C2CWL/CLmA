package com.clma.app.data.sync

import com.clma.app.data.datastore.WebDavConfig
import com.clma.app.data.sync.s3.S3Config
import com.clma.app.utils.JsonInstant
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupEncryptionDefaultsTest {
    @Test
    fun newAndUnspecifiedCloudConfigsEncryptTheWholeArchive() {
        assertTrue(WebDavConfig().encryptEntireArchive)
        assertTrue(S3Config().encryptEntireArchive)
        assertTrue(JsonInstant.decodeFromString<WebDavConfig>("{}").encryptEntireArchive)
        assertTrue(JsonInstant.decodeFromString<S3Config>("{}").encryptEntireArchive)
    }

    @Test
    fun retainsExplicitPlainZipChoiceFromExistingSettings() {
        val existing = """{"encryptEntireArchive":false}"""
        assertFalse(JsonInstant.decodeFromString<WebDavConfig>(existing).encryptEntireArchive)
        assertFalse(JsonInstant.decodeFromString<S3Config>(existing).encryptEntireArchive)
    }
}
