package com.clma.common.http

import com.clma.common.http.AcceptLanguageBuilder.Options
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class AcceptLanguageBuilderTest {
    private val preferences = listOf(Locale.CHINA, Locale.US)

    private fun header(locales: List<Locale>, options: Options = Options()): String =
        AcceptLanguageBuilder.withLocales(locales, options).build()

    @Test
    fun genericTagsFollowTheirRegionalTags() {
        assertEquals("zh-CN, zh;q=0.9, en-US;q=0.8, en;q=0.7", header(preferences))
        assertEquals("zh-Hans-CN, zh;q=0.9", header(listOf(Locale.forLanguageTag("zh-Hans-CN"))))
    }

    @Test
    fun firstOccurrenceWinsBeforeApplyingLimit() {
        val locales = listOf(Locale.US, Locale.ENGLISH, Locale.US, Locale.UK)
        assertEquals("en-US, en;q=0.9, en-GB;q=0.8", header(locales, Options(maxLanguages = 3)))
        assertEquals(
            "en-US, en;q=0.9, en;q=0.8, en-US;q=0.7, en;q=0.6, en-GB;q=0.5",
            header(locales, Options(deduplicate = false)),
        )
    }

    @Test
    fun genericTagsCanBeDisabled() {
        assertEquals("zh-CN, en-US;q=0.9", header(preferences, Options(includeGenericLanguage = false)))
    }

    @Test
    fun limitCountsGenericEntriesAndHasMinimumOne() {
        assertEquals("zh-CN, zh;q=0.9", header(preferences, Options(maxLanguages = 2)))
        assertEquals("zh-CN", header(preferences, Options(maxLanguages = 0)))
        assertEquals("zh-CN", header(preferences, Options(maxLanguages = -1)))
        assertEquals("", header(emptyList()))
    }

    @Test
    fun weightsRespectFloorAndTrimZeros() {
        assertEquals(
            "zh-CN, zh;q=0.5, en-US;q=0.25, en;q=0.25",
            header(preferences, Options(qStep = 0.5, minQ = 0.25)),
        )
        assertEquals("en-US, en;q=1", header(listOf(Locale.US), Options(qStep = 0.0)))
        assertEquals("en-US, en;q=0.877", header(listOf(Locale.US), Options(qStep = 0.1234)))
    }

    @Test
    fun jvmFactoryUsesDefaultLocaleAndWeightsUseDecimalPoint() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("de-DE, de;q=0.9", AcceptLanguageBuilder.fromJvmSystem().build())
        } finally {
            Locale.setDefault(previous)
        }
    }
}
