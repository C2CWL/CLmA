package com.clma.app.ui.pages.setting

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.clma.ai.provider.Model
import com.clma.app.R
import com.clma.app.data.datastore.ModelCompactionOverride
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ModelCompactionSettingsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun editorAppliesPresetThenSavesExplicitTriggerAndTarget() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val model = Model(modelId = "gpt-6.2-sol")
        var saved: ModelCompactionOverride? = null
        compose.setContent {
            MaterialTheme {
                ModelCompactionEditor(model, "Test provider", ModelCompactionOverride(), {}, { saved = it })
            }
        }
        compose.onNodeWithText(context.getString(R.string.model_compaction_use_preset, 120)).performClick()
        compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("model-compaction-trigger")), useUnmergedTree = true)
            .performTextReplacement("180")
        compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("model-compaction-target")), useUnmergedTree = true)
            .performTextReplacement("80")
        compose.onNodeWithText(context.getString(R.string.common_save)).performClick()

        compose.runOnIdle {
            assertEquals(ModelCompactionOverride(thresholdTokensK = 180, targetTokensK = 80), saved)
        }
    }
}
