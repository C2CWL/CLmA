package com.clma.app.ui.components.ai

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class WrappedUrlCaretTest {
    @get:Rule val compose = createComposeRule()

    @Test fun softWrapKeepsTypingOnUrlLine() = checkInsertion("reference text ", "\n")
    @Test fun explicitBreakIsNotDuplicated() = checkInsertion("reference text\n", "")
    @Test fun inlineUrlStaysInline() = checkInsertion("a ", "")

    private fun checkInsertion(prefix: String, visualBreak: String) {
        val url = "https://example.org/long/path"
        val field = TextFieldState(prefix + url, TextRange(prefix.length))
        val caret = WrappedUrlCaret()
        compose.setContent {
            BasicTextField(
                state = field,
                modifier = Modifier.width(190.dp).testTag("draft"),
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 16.sp),
                inputTransformation = caret.input,
                outputTransformation = caret.output,
                onTextLayout = { caret.layout = it },
            )
        }
        val node = compose.onNodeWithTag("draft")
        node.performTextInput("吗")
        compose.waitForIdle()
        node.performTextInput("？")
        compose.runOnIdle {
            assertEquals(prefix + "吗？" + url, field.text.toString())
            assertEquals(TextRange(prefix.length + 2), field.selection)
            assertEquals(prefix + visualBreak + "吗？" + url, caret.layout()!!.layoutInput.text.text)
        }
    }
}
