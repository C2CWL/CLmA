package com.clma.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmojiUtilsSpecTest {
    private val wave = Emoji("wave", "👋", listOf("1F44B"))
    private val dark = wave.copy(code = wave.code + "1F3FF")
    private val light = wave.copy(code = wave.code + "1F3FB")
    private val smile = Emoji("smile", "😀", listOf("1F600"))

    @Test
    fun joinsCodePointsInOrder() {
        assertEquals("A👋🏻", EmojiUtils.codeToEmoji(listOf("41", "1f44b", "1F3FB")))
        assertEquals("", EmojiUtils.codeToEmoji(emptyList()))
    }

    @Test
    fun comparisonRequiresNonemptyOrderedBase() {
        assertTrue(EmojiUtils.areEmojiVariants(dark, light))
        assertFalse(EmojiUtils.areEmojiVariants(wave, dark.copy(code = wave.code + "1f3ff")))
        val tone = wave.copy(code = listOf("1F3FC"))
        assertFalse(EmojiUtils.areEmojiVariants(tone, tone))
        assertFalse(EmojiUtils.areEmojiVariants(
            wave.copy(code = listOf("41", "42")), wave.copy(code = listOf("42", "41"))
        ))
    }

    @Test
    fun firstToneControlsStableSortAndBaseBecomesKey() {
        val mixed = dark.copy(code = dark.code + "1F3FB")
        val groups = EmojiUtils.groupEmojisByVariants(
            listOf(mixed, smile, dark, wave, light, mixed.copy(), light.copy())
        )
        assertEquals(listOf(wave, smile), groups.keys.toList())
        assertEquals(listOf(wave, light, light, mixed, dark), groups[wave])
        assertEquals(listOf(smile), groups[smile])
    }

    @Test
    fun groupingCrossesSectionAndCategoryBoundaries() {
        val first = EmojiCategory("one", listOf(
            EmojiSubCategory("a", listOf(dark)),
            EmojiSubCategory("b", listOf(light)),
        ))
        val second = EmojiCategory("two", listOf(EmojiSubCategory("c", listOf(wave))))
        assertEquals(mapOf(light to listOf(light, dark)), first.getEmojiVariants())
        val data = EmojiData("1", listOf(first, second))
        assertEquals(mapOf(wave to listOf(wave, light, dark)), data.getAllEmojiVariants())
    }
}
