// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/SkillReviewSettings.tsx
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE).
// Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot.settings

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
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
import com.clma.app.ui.pages.bot.BotButton
import com.clma.app.ui.pages.bot.BotCollapsibleGroup
import com.clma.app.ui.pages.bot.BotDialog
import com.clma.app.ui.pages.bot.BotTextField
import top.yukonga.miuix.kmp.basic.Text as MiuixText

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
        MiuixText(stringResource(R.string.bot_skill_review_detail), style = MaterialTheme.typography.bodySmall)
        BotButton(onClick = { editCount = count.toString() }) {
            MiuixText(stringResource(R.string.bot_skill_review_steps_value, count))
        }
    }

    editCount?.let { text ->
        val parsed = text.toIntOrNull()?.takeIf { it in counts }
        BotDialog(
            onDismissRequest = { editCount = null },
            title = stringResource(R.string.bot_skill_review_steps),
            text = {
                BotTextField(
                    value = text,
                    onValueChange = { if (it.length <= 3) editCount = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = {
                        MiuixText(stringResource(R.string.bot_skill_review_range, counts.first, counts.last))
                    },
                )
            },
            confirmButton = {
                BotButton(enabled = parsed != null, onClick = {
                    parsed?.let { steps -> onUpdate { it.copy(autoSkillReviewSteps = steps) } }
                    editCount = null
                }) { MiuixText(stringResource(R.string.bot_settings_save)) }
            },
            dismissButton = {
                BotButton(onClick = { editCount = null }) { MiuixText(stringResource(R.string.bot_home_cancel)) }
            },
        )
    }
}
