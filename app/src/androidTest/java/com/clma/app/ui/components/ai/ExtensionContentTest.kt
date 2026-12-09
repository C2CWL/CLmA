package com.clma.app.ui.components.ai

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test

class ExtensionContentTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun rowLabelTogglesExtensionAndExposesSwitchState() {
        val checked = mutableStateOf(false)
        compose.setContent {
            ExtensionToggleRow(
                title = "Extension",
                checked = checked.value,
                onCheckedChange = { checked.value = it },
            )
        }

        val row = compose.onNodeWithText("Extension")
        row.assertHeightIsAtLeast(48.dp).assertIsOff().performClick()
        row.assertIsOn().performClick()
        row.assertIsOff()
    }
}
