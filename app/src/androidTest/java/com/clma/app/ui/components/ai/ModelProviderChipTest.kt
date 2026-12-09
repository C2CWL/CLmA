package com.clma.app.ui.components.ai

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test

class ModelProviderChipTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun selectedTabKeepsItsClickTargetAndDisabledTabsRemainInert() {
        val filter = mutableStateOf("All")
        compose.setContent {
            Column {
                ModelProviderChip(filter.value == "All", { filter.value = "All" }) { Text("All") }
                ModelProviderChip(filter.value == "Local", { filter.value = "Local" }) { Text("Local") }
                ModelProviderChip(false, {}, enabled = false) { Text("Unavailable") }
            }
        }
        compose.onNodeWithText("All").assertIsSelected()
        compose.onNodeWithText("Local").assertHeightIsAtLeast(48.dp).assertIsNotSelected().performClick()
        compose.onNodeWithText("Local").assertIsSelected()
        compose.onNodeWithText("All").assertIsNotSelected()
        compose.onNodeWithText("Unavailable").assertIsNotEnabled()
    }
}
