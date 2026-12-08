package com.clma.app.data.ai.local.opensource

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream

class BergamotPacksTest {
    @Test fun resolvesDirectSimplifiedChinesePairsAndSizes() {
        val toChinese = requireNotNull(BergamotPacks.forPair("en-US", "zh-Hans-CN"))
        val toEnglish = requireNotNull(BergamotPacks.forPair("zh_CN", "en-GB"))
        assertEquals("zh", toChinese.target)
        assertEquals(36_745_493L, toChinese.packedBytes)
        assertEquals(49_913_927L, toChinese.unpackedBytes)
        assertEquals(2, toChinese.vocabs.size)
        assertEquals("zh", toEnglish.source)
        assertEquals(38_287_826L, toEnglish.packedBytes)
        assertEquals(54_556_676L, toEnglish.unpackedBytes)
        assertEquals(1, toEnglish.vocabs.size)
        assertNotNull(BergamotPacks.forPair("en", "zh-Hans-HK"))
    }

    @Test fun doesNotTreatTraditionalOrUnreleasedPairsAsSupported() {
        for (tag in listOf("zh-Hant", "zh-TW", "zh-HK", "zh-MO", "und", "ja")) {
            assertNull(BergamotPacks.forPair("en", tag))
        }
        assertNull(BergamotPacks.forPair("fr", "zh"))
    }

    @Test fun rejectsCorruptAndOverlongContent() = runBlocking {
        val good = BergamotArtifact("model.bin", "fixture.gz", 0L, 3L,
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        val destination = ByteArrayOutputStream()
        verifyBergamotBytes("abc".byteInputStream(), good, destination)
        assertEquals("abc", destination.toString(Charsets.UTF_8.name()))
        check(runCatching { verifyBergamotBytes("abd".byteInputStream(), good) }.isFailure)
        check(runCatching { verifyBergamotBytes("abcd".byteInputStream(), good) }.isFailure)
        check(runCatching { verifyBergamotBytes("ab".byteInputStream(), good) }.isFailure)
    }
}
