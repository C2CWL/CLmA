package com.clma.app.ui.components.message

import org.junit.Assert.assertEquals
import org.junit.Test

class TranslationChoicesTest {
    @Test fun languageTagsStayInPickerOrder() {
        assertEquals(
            listOf("zh-CN", "en", "zh-TW", "ja", "ko", "fr", "de", "es-ES", "it", "ar", "fa", "ur"),
            translationChoices().map { it.first.toLanguageTag() },
        )
    }
}
