package com.clma.app.ui.components.ai

import com.clma.ai.provider.Modality
import com.clma.ai.provider.Model
import com.clma.ai.provider.ModelType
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
}
