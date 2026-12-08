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
        for (tag in listOf("zh-Hant", "zh-TW", "zh-HK", "zh-MO", "und", "fr")) {
            assertNull(BergamotPacks.forPair("en", tag))
        }
        assertNull(BergamotPacks.forPair("fr", "zh"))
    }

    @Test fun checksPublishedAndroidPackMetadata() {
        val expected = mapOf(
            "en-ja" to (36_229_257L to 49_601_566L),
            "ja-en" to (38_143_661L to 54_769_181L),
            "en-ko" to (38_024_406L to 51_906_032L),
            "ko-en" to (37_241_532L to 54_005_366L),
            "en-de" to (25_720_702L to 36_719_532L),
            "de-en" to (25_444_292L to 37_317_656L),
        )
        assertEquals(expected.keys, bergamotAdditionalPacks.map { "${it.source}-${it.target}" }.toSet())
        bergamotAdditionalPacks.forEach { pack ->
            assertEquals(expected["${pack.source}-${pack.target}"], pack.packedBytes to pack.unpackedBytes)
            check(pack.artifacts.all { it.sha256.matches(Regex("[a-f0-9]{64}")) })
            assertEquals(listOf(pack), BergamotPacks.route(pack.source, pack.target))
        }
    }

    @Test fun suppliesOnlyDirectOrEnglishPivotRoutesAcrossTheFiveLanguages() {
        val languages = listOf("en-US", "zh-Hans", "ja-JP", "ko-KR", "de-DE")
        val normalized = listOf("en", "zh", "ja", "ko", "de")
        for (i in languages.indices) for (j in languages.indices) {
            val route = BergamotPacks.route(languages[i], languages[j])
            when {
                i == j -> assertNull(route)
                i == 0 || j == 0 -> assertEquals(
                    listOf(normalized[i] to normalized[j]),
                    requireNotNull(route).map { it.source to it.target },
                )
                else -> assertEquals(
                    listOf(normalized[i] to "en", "en" to normalized[j]),
                    requireNotNull(route).map { it.source to it.target },
                )
            }
        }
        val chineseToJapanese = requireNotNull(BergamotPacks.route("zh-CN", "ja"))
        assertEquals(74_517_083L, chineseToJapanese.sumOf { it.packedBytes })
        assertNull(BergamotPacks.route("zh-TW", "ja"))
        assertNull(BergamotPacks.route("de", "fr"))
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
