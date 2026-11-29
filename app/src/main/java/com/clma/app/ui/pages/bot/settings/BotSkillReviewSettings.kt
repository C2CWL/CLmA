// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/SkillReviewSettings.tsx
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE).
// Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot.settings

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.clma.app.R
import com.clma.app.data.botmode.actions.BotSkillReview
import com.clma.app.data.botmode.settings.BotModeSettings
import com.clma.app.ui.pages.bot.BotCollapsibleGroup

@Composable
internal fun BotSkillReviewSettings(
    settings: BotModeSettings,
    onUpdate: ((BotModeSettings) -> BotModeSettings) -> Unit,
) {
    val counts = BotSkillReview.MIN_STEPS..BotSkillReview.MAX_STEPS
    val count = settings.autoSkillReviewSteps.coerceIn(counts)
    var editCount by rememberSaveable { mutableStateOf<String?>(null) }

    BotCollapsibleGroup(key = "skill_review", title = stringResource(R.string.bot_skills_title)) {
        BotSwitchRow(R.string.bot_skill_review_title, settings.autoSkillReview) { enabled ->
            onUpdate { it.copy(autoSkillReview = enabled) }
        }
        Text(stringResource(R.string.bot_skill_review_detail), style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { editCount = count.toString() }) {
            Text(stringResource(R.string.bot_skill_review_steps_value, count))
        }
    }

    editCount?.let { text ->
        val parsed = text.toIntOrNull()?.takeIf { it in counts }
        AlertDialog(
            onDismissRequest = { editCount = null },
            title = { Text(stringResource(R.string.bot_skill_review_steps)) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= 3) editCount = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = {
                        Text(stringResource(R.string.bot_skill_review_range, counts.first, counts.last))
                    },
                )
            },
            confirmButton = {
                TextButton(enabled = parsed != null, onClick = {
                    parsed?.let { steps -> onUpdate { it.copy(autoSkillReviewSteps = steps) } }
                    editCount = null
                }) { Text(stringResource(R.string.bot_settings_save)) }
            },
            dismissButton = {
                TextButton(onClick = { editCount = null }) { Text(stringResource(R.string.bot_home_cancel)) }
            },
        )
    }
}
