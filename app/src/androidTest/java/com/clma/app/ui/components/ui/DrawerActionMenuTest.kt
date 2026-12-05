package com.clma.app.ui.components.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DrawerActionMenuTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun folderPickerOpensOnceAfterTheConversationMenuIsGone() {
        var expanded by mutableStateOf(false)
        var moveSelected = false
        var pickerOpens by mutableStateOf(0)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    Box {
                        Text("Conversation")
                        FeatureActionMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false },
                            onClosed = { if (moveSelected) pickerOpens++ },
                            items = listOf(AppMenuEntry(text = "Move to folder") { moveSelected = true }),
                        )
                    }
                    if (pickerOpens > 0) Text("Folder picker")
                }
            }
        }
        compose.runOnIdle { expanded = true }
        compose.onNodeWithText("Move to folder").assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Move to folder").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("Folder picker").assertDoesNotExist()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithText("Move to folder").assertDoesNotExist()
        compose.onNodeWithText("Folder picker").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, pickerOpens) }
    }
}
