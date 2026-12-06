package com.clma.app.data.ai.document

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.clma.common.cache.SingleFileCacheStore
import kotlinx.serialization.builtins.serializer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files

@RunWith(AndroidJUnit4::class)
class ProtectedOcrCacheTest {
    @Test fun migratesAndReloadsTheExactOcrTextWithAndroidKeystore() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "protected-ocr-test-").toFile()
        try {
            val oldFile = File(directory, "ocr_cache.json").apply { writeText("""{"key":"旧缓存 😀"}""") }
            val protected = File(directory, "ocr_cache.enc")
            fun open() = SingleFileCacheStore(
                protected, String.serializer(), String.serializer(),
                encoding = OcrCacheEncoding.androidKeyStore(), legacyPlaintextFile = oldFile,
            )
            val expected = "旧缓存 😀".encodeToByteArray()
            assertArrayEquals(expected, requireNotNull(open().loadEntry("key")).value.encodeToByteArray())
            assertFalse(oldFile.exists())
            assertFalse(protected.readBytes().decodeToString().contains("旧缓存"))
            assertArrayEquals(expected, requireNotNull(open().loadEntry("key")).value.encodeToByteArray())
        } finally {
            directory.deleteRecursively()
        }
    }
}
