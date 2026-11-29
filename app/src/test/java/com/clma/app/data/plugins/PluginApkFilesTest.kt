package com.clma.app.data.plugins

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.InputStream
import java.nio.file.Files

/**
 * #424 — an APK handed to DexClassLoader must be read-only before any bytes are
 * written. These are plain JVM tests of the file rules; loading the plugin itself
 * still needs a device with targetSdk 34+.
 */
class PluginApkFilesTest {
    private val dir = Files.createTempDirectory("clma-plugin-apk-test").toFile()

    @Test
    fun `final APK is read-only as soon as it is created and keeps its bytes`() {
        val apk = File(dir, "plugin.apk")
        val payload = "not a real dex, but byte-for-byte equal".toByteArray()

        payload.inputStream().use { PluginApkFiles.writeReadOnly(apk, it) }

        assertFalse(PluginApkFiles.writable(apk))
        assertArrayEquals(payload, apk.readBytes())
    }

    @Test
    fun `a failed write leaves no partial APK behind`() {
        val apk = File(dir, "broken.apk")
        val failing = object : InputStream() {
            var sent = 0
            override fun read(): Int = if (sent++ < 4) 'x'.code else throw IllegalStateException("read failed")
        }

        try {
            PluginApkFiles.writeReadOnly(apk, failing)
            fail("Expected the copy to fail")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message!!.contains("read failed"))
        }
        assertFalse(apk.exists())
    }

    @Test
    fun `a writable APK from an older install is migrated in place`() {
        val apk = File(dir, "legacy.apk")
        val payload = "plugin bytes from an older CLmA".toByteArray()
        apk.writeBytes(payload)
        assertTrue(PluginApkFiles.writable(apk))

        PluginApkFiles.ensureReadOnly(apk)

        assertFalse(PluginApkFiles.writable(apk))
        assertArrayEquals(payload, apk.readBytes())
    }

    @Test
    fun `a read-only APK needs no rewrite`() {
        val apk = File(dir, "current.apk")
        apk.writeBytes("ok".toByteArray())
        assertTrue(apk.setReadOnly())

        PluginApkFiles.ensureReadOnly(apk)

        assertArrayEquals("ok".toByteArray(), apk.readBytes())
    }

    @Test
    fun `a sibling directory with the same prefix is not inside the plugin root`() {
        val root = File(dir, "native-plugins")
        assertTrue(PluginApkFiles.isUnder(root, File(root, "plugin.apk")))
        assertFalse(PluginApkFiles.isUnder(root, File(dir, "native-plugins-evil/plugin.apk")))
    }
}
