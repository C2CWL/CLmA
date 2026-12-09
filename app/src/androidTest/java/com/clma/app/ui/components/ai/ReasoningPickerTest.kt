package com.clma.app.ui.components.ai

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.clma.ai.core.ReasoningLevel
import com.clma.app.R
import com.clma.app.data.datastore.ReasoningRailMotion
import com.clma.app.data.datastore.Settings
import com.clma.app.ui.context.LocalSettings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ReasoningPickerTest {
    @get:Rule val compose = createComposeRule()

    @Test fun floatingPickerStaysOpenForAnotherSelection() {
        val selected = mutableListOf<ReasoningLevel>()
        var dismissals = 0
        compose.setContent {
            MaterialTheme {
                val settings = Settings.dummy()
                val display = settings.displaySetting
                val still = settings.copy(displaySetting = display.copy(
                    reasoningRailFx = display.reasoningRailFx.copy(motion = ReasoningRailMotion.NONE),
                ))
                CompositionLocalProvider(LocalSettings provides still) {
                    ReasoningPicker(
                        reasoningLevel = ReasoningLevel.LOW,
                        onDismissRequest = { dismissals++ },
                        onUpdateReasoningLevel = { selected += it },
                        supportedLevels = listOf(ReasoningLevel.LOW, ReasoningLevel.HIGH),
                        floating = true,
                    )
                }
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val high = context.getString(R.string.reasoning_picker_level_high)
        val low = context.getString(R.string.reasoning_picker_level_low)
        compose.onNode(hasText(high) and hasClickAction()).assertIsDisplayed().performClick()
        compose.onNode(hasText(low) and hasClickAction()).assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(listOf(ReasoningLevel.HIGH, ReasoningLevel.LOW), selected)
            assertEquals(0, dismissals)
        }
    }
}
