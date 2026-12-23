package com.clma.app.ui.components.ai

import com.clma.ai.provider.Modality
import com.clma.ai.provider.Model
import com.clma.ai.provider.ModelType
import com.clma.ai.provider.ProviderSetting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelPickerLogicTest {
    @Test
    fun mediaPickersUseOutputsInAdditionToDeclaredType() {
        val model = Model(
            inputModalities = listOf(Modality.VIDEO),
            outputModalities = listOf(Modality.IMAGE),
        )
        assertTrue(model.matchesPickerType(ModelType.CHAT))
        assertTrue(model.matchesPickerType(ModelType.IMAGE))
        assertFalse(model.matchesPickerType(ModelType.VIDEO))
        assertFalse(model.matchesPickerType(ModelType.EMBEDDING))
        assertTrue(model.copy(outputModalities = listOf(Modality.VIDEO)).matchesPickerType(ModelType.VIDEO))
        assertFalse(Model(type = ModelType.IMAGE).matchesPickerType(ModelType.CHAT))
    }

    @Test
    fun selectionPrefersFavoritesAndCountsHeadersAndEmptyNotice() {
        val a = Model()
        val b = Model()
        val groups = listOf(emptyList(), listOf(a, b))
        assertEquals(1, pickerSelectionIndex(a.id, listOf(a), groups))
        assertEquals(5, pickerSelectionIndex(b.id, listOf(a), groups))
        assertEquals(3, pickerSelectionIndex(b.id, listOf(a, b), emptyList()))
        assertEquals(0, pickerSelectionIndex(null, listOf(a), groups))
        assertEquals(0, pickerSelectionIndex(b.id, listOf(a), emptyList()))
    }

    @Test
    fun dragOnlyAcceptsVisibleFavoriteRows() {
        assertEquals(0 to 1, favoriteMove(1, 2, 2, false))
        assertEquals(1 to 0, favoriteMove(3, 2, 2, true))
        assertNull(favoriteMove(1, 2, 2, true))
        assertNull(favoriteMove(2, 3, 2, false))
        assertNull(favoriteMove(0, 0, 0, false))
    }

    @Test
    fun draggingAcrossFilteredFavoritesPreservesHiddenSlots() {
        val (hidden, a, b, c) = List(4) { Model().id }
        val stored = listOf(a, hidden, b, c)
        val moved = reorderFavorites(stored, listOf(a, b, c), 0, 2)
        assertEquals(listOf(b, hidden, c, a), moved)
        assertEquals(stored, reorderFavorites(moved, listOf(b, c, a), 2, 0))
        assertEquals(moved, reorderFavorites(moved, listOf(a, b, c), 0, 2))
    }

    @Test
    fun searchMatchesAliasesIdsAndProvidersButSkipsEmptySectionsAndOtherTypes() {
        val a = Model(displayName = "Fast", modelId = "family/v1")
        val b = Model(displayName = "Fast", modelId = "family/v2")
        val image = Model(displayName = "Fast", type = ModelType.IMAGE)
        val one = ProviderSetting.OpenAI(name = "First", models = listOf(a, image))
        val two = ProviderSetting.OpenAI(name = "Second", models = listOf(b))
        val providers = listOf(one, two)
        assertEquals(listOf(one.id, two.id), providers.pickerGroups(ModelType.CHAT, "fast").keys.toList())
        assertEquals(mapOf(one.id to listOf(a)), providers.pickerGroups(ModelType.CHAT, "FIRST"))
        assertEquals(mapOf(two.id to listOf(b)), providers.pickerGroups(ModelType.CHAT, "V2"))
        assertTrue(providers.pickerGroups(ModelType.CHAT, "none").isEmpty())
        assertTrue(a.matchesPickerQuery(one.name, ""))
    }

    @Test
    fun summaryShowsEachNonTextCapabilityOnceWithoutChangingFullMetadata() {
        val model = Model(
            inputModalities = listOf(Modality.TEXT, Modality.AUDIO, Modality.IMAGE),
            outputModalities = listOf(Modality.IMAGE, Modality.VIDEO),
        )
        assertEquals(listOf(Modality.AUDIO, Modality.IMAGE, Modality.VIDEO), model.summaryMedia())
        assertTrue(Model().summaryMedia().isEmpty())
        assertTrue(model.matchesPickerType(ModelType.IMAGE))
    }
}
