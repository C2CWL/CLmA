package com.clma.app.ui.components.message

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.datastore.Settings
import com.clma.app.ui.components.richtext.MarkdownBlock
import com.clma.app.ui.components.ui.ChainOfThought
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.context.LocalToaster
import com.dokar.sonner.rememberToasterState
import org.junit.Rule
import org.junit.Test

class StreamingSelectionTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun streamingContentSupportsSelectionAndSurvivesDeltasAndNodeRecreation() {
        var text by mutableStateOf("Initial streaming answer about Snapshot repositories.")
        compose.setContent {
            CompositionLocalProvider(
                LocalSettings provides Settings(),
                LocalToaster provides rememberToasterState(),
            ) {
                MaterialTheme {
                    StreamingSelectionContainer(text) {
                        Column {
                            MarkdownBlock(content = text)
                        }
                    }
                }
            }
        }

        compose.onNodeWithText("Initial streaming answer about Snapshot repositories.").assertIsDisplayed()
        compose.onNodeWithText("Initial streaming answer about Snapshot repositories.")
            .performTouchInput { longClick() }

        // Deltas: plain growth, list/structure churn (unsubscribes selectables), and shorter text.
        repeat(20) { step ->
            text = buildString {
                append("Delta $step: answer with *markdown* and [link](https://example.com).\n\n")
                append("- item one\n- item two\n\n")
                append("Trailing paragraph ".repeat((step % 5) + 1))
            }
            compose.waitForIdle()
        }
        compose.onNodeWithText("Trailing paragraph", substring = true).assertIsDisplayed()
    }

    @Test
    fun narrationStepIsSelectableWhileStreaming() {
        var text by mutableStateOf("我查一下 Snapshot 这个包具体是从哪个仓库进来的。")
        compose.setContent {
            CompositionLocalProvider(
                LocalSettings provides Settings(),
                LocalToaster provides rememberToasterState(),
            ) {
                MaterialTheme {
                    val part = UIMessagePart.Text(text)
                    ChainOfThought(
                        steps = listOf(ThinkingStep.NarrationStep(part, 0)),
                        collapsedVisibleCount = 1,
                        collapsedAdaptiveWidth = false,
                        forceExpanded = false,
                        showTimeline = true,
                        maskIcons = false,
                    ) { step ->
                        ChatMessageNarrationStep(
                            text = step.text,
                            assistant = null,
                            selectable = true,
                        )
                    }
                }
            }
        }

        compose.onNodeWithText(text).assertIsDisplayed()
        compose.onNodeWithText(text).performTouchInput { longClick() }
        text = "我查一下 Snapshot 这个包具体是从哪个仓库进来的（F-Droid 官方主仓），继续补充说明。"
        compose.waitForIdle()
        compose.onNodeWithText(text).assertIsDisplayed()
    }
}
