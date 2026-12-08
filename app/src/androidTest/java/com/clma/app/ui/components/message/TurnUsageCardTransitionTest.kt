package com.clma.app.ui.components.message

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.clma.app.R
import com.clma.app.data.datastore.Settings
import com.clma.app.data.usage.TurnFooter
import com.clma.app.data.usage.TurnUsageView
import com.clma.app.ui.context.LocalSettings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TurnUsageCardTransitionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun tapOnUsageChipRevealsStableCardAndTraceWaitsForDismissAnimation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val title = context.getString(R.string.chat_message_turn_usage_title)
        val trace = context.getString(R.string.bot_doctor_trace)
        val footer = TurnFooter(
            usage = TurnUsageView(emptyList(), 100, 20, 0, 0, false, null, null),
            startedAtMs = 0L,
            finishedAtMs = 1_000L,
            running = false,
        )
        var traceOpens = 0
        compose.setContent {
            CompositionLocalProvider(LocalSettings provides Settings()) {
                MaterialTheme {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
                        ModernTurnUsageChip(footer, finishTime = "12:34", onShowTrace = { traceOpens++ })
                    }
                }
            }
        }

        compose.onNodeWithText(title).assertDoesNotExist()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("12:34").performClick()
        compose.mainClock.advanceTimeBy(80)
        val openingSize = compose.onNodeWithText(title).fetchSemanticsNode().size
        compose.mainClock.advanceTimeBy(200)
        assertEquals(openingSize, compose.onNodeWithText(title).fetchSemanticsNode().size)

        compose.onNodeWithText(trace).performClick()
        compose.mainClock.advanceTimeBy(32)
        compose.onNodeWithText(trace).assertExists()
        compose.runOnIdle { assertEquals(0, traceOpens) }
        compose.mainClock.advanceTimeBy(150)
        compose.onNodeWithText(trace).assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, traceOpens) }
    }
}
