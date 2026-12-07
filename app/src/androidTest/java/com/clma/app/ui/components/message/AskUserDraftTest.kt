package com.clma.app.ui.components.message

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.test.platform.app.InstrumentationRegistry
import com.clma.ai.core.MessageRole
import com.clma.ai.ui.ToolApprovalState
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.R
import com.clma.app.data.datastore.Settings
import com.clma.app.data.model.Conversation
import com.clma.app.data.model.toMessageNode
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.context.LocalToaster
import com.dokar.sonner.rememberToasterState
import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class AskUserDraftTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun laterAndReopenKeepTypedAnswerAndSelectedOptionsWithoutSubmitting() {
        val tool = UIMessagePart.Tool(
            toolCallId = "ask-draft-1",
            toolName = "ask_user",
            input = """
                {"questions":[{"id":"q1","question":"Which items?","options":["First","Second"],"selection_type":"multi"}]}
            """.trimIndent(),
            approvalState = ToolApprovalState.Pending,
        )
        val conversation = Conversation.ofId(
            id = Uuid.random(),
            messages = listOf(UIMessage(role = MessageRole.ASSISTANT, parts = listOf(tool)).toMessageNode()),
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var submitted: String? = null
        compose.setContent {
            CompositionLocalProvider(
                LocalSettings provides Settings(),
                LocalToaster provides rememberToasterState(),
            ) {
                MaterialTheme {
                    ToolInteractionDialogHost(
                        conversation = conversation,
                        onToolApproval = null,
                        onToolAnswer = { _, payload -> submitted = payload },
                    ) {}
                }
            }
        }

        compose.onNodeWithText("First").performClick()
        compose.onNodeWithText("Second").performClick()
        compose.onNode(hasSetTextAction()).performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("A typed draft"))
        }
        compose.onNodeWithText(context.getString(R.string.chat_interaction_later))
            .performScrollTo().performClick()
        compose.onNodeWithText("Which items?").assertDoesNotExist()
        compose.runOnIdle { assertNull(submitted) }

        compose.onNodeWithText(context.getString(R.string.chat_interactive_card_waiting))
            .performClick()
        compose.onNodeWithText("A typed draft").assertIsDisplayed()
        compose.onNodeWithText("First").assertIsSelected()
        compose.onNodeWithText("Second").assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.chat_message_tool_submit))
            .performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(
                Json.parseToJsonElement("""{"answers":{"q1":"First, Second, A typed draft"}}"""),
                Json.parseToJsonElement(checkNotNull(submitted)),
            )
        }
    }
}
