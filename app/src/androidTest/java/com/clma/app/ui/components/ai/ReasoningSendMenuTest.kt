package com.clma.app.ui.components.ai

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.clma.ai.core.ReasoningLevel
import com.clma.app.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ReasoningSendMenuTest {
    @get:Rule val compose = createComposeRule()

    @Test fun tapSendsButHoldingAndReleasingOverTheButtonDoesNot() {
        var sends = 0
        val overrides = mutableListOf<ReasoningLevel>()
        showMenu(onSend = { sends++ }, onReasoning = { overrides += it })

        compose.onNodeWithTag("send").performTouchInput { click() }
        compose.onNodeWithTag("send").performTouchInput { longClick() }

        compose.runOnIdle {
            assertEquals(1, sends)
            assertEquals(emptyList<ReasoningLevel>(), overrides)
        }
    }

    @Test fun accessibleMenuCanSelectALevelAndClosesAfterSelection() {
        val overrides = mutableListOf<ReasoningLevel>()
        showMenu(onReasoning = { overrides += it })

        compose.onNodeWithTag("send").performSemanticsAction(SemanticsActions.OnLongClick)
        val label = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.reasoning_picker_level_high)
        compose.onNodeWithText(label).performClick()

        compose.onNodeWithText(label).assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(ReasoningLevel.HIGH), overrides) }
    }

    @Test fun accessibleMenuCancelRowClosesWithoutSending() {
        var sends = 0
        val overrides = mutableListOf<ReasoningLevel>()
        showMenu(onSend = { sends++ }, onReasoning = { overrides += it })

        compose.onNodeWithTag("send").performSemanticsAction(SemanticsActions.OnLongClick)
        val cancel = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.reasoning_send_cancel)
        compose.onNodeWithText(cancel).performClick()

        compose.onNodeWithText(cancel).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(0, sends)
            assertEquals(emptyList<ReasoningLevel>(), overrides)
        }
    }

    private fun showMenu(onSend: () -> Unit = {}, onReasoning: (ReasoningLevel) -> Unit) {
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.BottomEnd) {
                    ReasoningSendMenu(
                        modelId = null,
                        levels = listOf(ReasoningLevel.LOW, ReasoningLevel.HIGH),
                        currentLevel = ReasoningLevel.LOW,
                        useMinimalLabel = false,
                        onSend = onSend,
                        onSendWithoutAnswer = {},
                        onSendWithReasoning = onReasoning,
                        modifier = Modifier.size(36.dp).testTag("send"),
                        content = {},
                    )
                }
            }
        }
    }
}
