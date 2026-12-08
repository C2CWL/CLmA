package com.clma.app.reliability.appupdate

import java.net.URL
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OfficialUpdatesTest {
    private val digest = "a".repeat(64)
    private fun release(
        tag: String = "v7.5",
        url: String = "https://github.com/C2CWL/CLmA/releases/download/v7.5/CLmA-v7.5.apk",
        hash: String = "sha256:$digest",
        size: Long = 49_176_553,
        draft: Boolean = false,
        preview: Boolean = false,
    ) = JSONObject("""{"tag_name":"$tag","draft":$draft,"prerelease":$preview,"assets":[
        {"name":"CLmA-v7.5.apk","state":"uploaded","digest":"$hash","size":$size,"browser_download_url":"$url"}
    ]}""")

    @Test fun readsOnlyNewerOfficialStableUniversalApk() {
        assertEquals(digest, OfficialUpdates.read(release(), "7.4")?.sha256)
        assertEquals("v7.5", OfficialUpdates.read(release(), "7.4")?.tag)
        assertNull(OfficialUpdates.read(release(), "7.5.0"))
        assertNull(OfficialUpdates.read(release(), "7.10"))
        assertNull(OfficialUpdates.read(release(draft = true), "7.4"))
        assertNull(OfficialUpdates.read(release(preview = true), "7.4"))
        assertNull(OfficialUpdates.read(release(tag = "v7.5-rc1"), "7.4"))
    }

    @Test fun rejectsMissingDigestWrongUrlAndOversize() {
        assertNull(OfficialUpdates.read(release(hash = ""), "7.4"))
        assertNull(OfficialUpdates.read(release(hash = "sha1:$digest"), "7.4"))
        assertNull(OfficialUpdates.read(release(url = "https://github.com/other/CLmA/releases/download/v7.5/CLmA-v7.5.apk"), "7.4"))
        assertNull(OfficialUpdates.read(release(size = 500_000_000), "7.4"))
        assertNull(OfficialUpdates.read(release().apply { remove("draft") }, "7.4"))
    }

    @Test fun allowsOnlyGithubAssetCdnRedirects() {
        assertTrue(OfficialUpdates.safeAssetRedirect(URL("https://release-assets.githubusercontent.com/github-production-release-asset/123?signature=token")))
        assertFalse(OfficialUpdates.safeAssetRedirect(URL("https://release-assets.githubusercontent.com.bad.test/github-production-release-asset/123")))
        assertFalse(OfficialUpdates.safeAssetRedirect(URL("https://evil@release-assets.githubusercontent.com/github-production-release-asset/123")))
        assertFalse(OfficialUpdates.safeAssetRedirect(URL("http://release-assets.githubusercontent.com/github-production-release-asset/123")))
    }

    @Test fun downloadAllowsATransientRetryButNeverFetchesStagedVersionAgain() {
        assertTrue(OfficialUpdates.mayDownload("v7.5", null, 0, null))
        assertTrue(OfficialUpdates.mayDownload("v7.5", "v7.5", 1, null))
        assertFalse(OfficialUpdates.mayDownload("v7.5", "v7.5", 2, null))
        assertFalse(OfficialUpdates.mayDownload("v7.5", "v7.5", 1, "v7.5"))
        assertFalse(OfficialUpdates.mayDownload("v7.5", "v7.6", 1, null))
        assertTrue(OfficialUpdates.mayDownload("v7.6", "v7.5", 2, null))
    }

    @Test fun requiresSamePackageNewerCodeAndExactSigners() {
        val packageName = "com.clma.app"
        val installed = setOf("key1", "key2")
        assertTrue(OfficialUpdates.mayReplace(packageName, 110, installed, packageName, 111, installed))
        assertFalse(OfficialUpdates.mayReplace(packageName, 110, installed, packageName, 110, installed))
        assertFalse(OfficialUpdates.mayReplace(packageName, 110, installed, packageName, 109, installed))
        assertFalse(OfficialUpdates.mayReplace(packageName, 110, installed, "com.clma.other", 111, installed))
        assertFalse(OfficialUpdates.mayReplace(packageName, 110, installed, packageName, 111, setOf("key1")))
        assertFalse(OfficialUpdates.mayReplace(packageName, 110, emptySet(), packageName, 111, emptySet()))
    }
}
