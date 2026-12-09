package com.clma.app.ui.theme

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test

class SettingsControlsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun updateSwitchKeepsStateAndDependencyDisabled() {
        val checked = mutableStateOf(false)
        compose.setContent {
            Column {
                SettingsSwitch(checked.value, { checked.value = it }, Modifier.testTag("update"))
                SettingsSwitch(false, {}, Modifier.testTag("download"), enabled = checked.value)
            }
        }

        compose.onNodeWithTag("download").assertIsNotEnabled()
        compose.onNodeWithTag("update").assertHeightIsAtLeast(48.dp).assertIsOff().performClick()
        compose.onNodeWithTag("update").assertIsOn()
    }

    @Test
    fun standaloneChoiceKeepsSelectionAndATouchTarget() {
        val selected = mutableStateOf(false)
        compose.setContent {
            SettingsChoiceMark(
                selected = selected.value,
                modifier = Modifier.testTag("voice"),
                onClick = { selected.value = true },
            )
        }

        compose.onNodeWithTag("voice").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithTag("voice").assertIsSelected()
    }

    @Test
    fun scrollingTabsTransferSelection() {
        val index = mutableStateOf(0)
        compose.setContent {
            SettingsScrollingTabs {
                repeat(2) { tab ->
                    SettingsScrollingTab(
                        selected = index.value == tab,
                        onClick = { index.value = tab },
                        modifier = Modifier.testTag("tab-$tab"),
                        text = { BasicText("Tab $tab") },
                    )
                }
            }
        }

        compose.onNodeWithTag("tab-0").assertIsSelected()
        compose.onNodeWithTag("tab-1").assertIsNotSelected().performClick()
        compose.onNodeWithTag("tab-0").assertIsNotSelected()
        compose.onNodeWithTag("tab-1").assertIsSelected()
    }
}
