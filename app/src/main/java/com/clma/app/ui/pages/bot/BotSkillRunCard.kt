// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/skill-burger/RunBurger.tsx
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE).
// Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.botmode.actions.BotSkillRuns
import com.clma.app.data.botmode.actions.BotSkillRuns.Status

@Composable
internal fun BotSkillRunCard(progress: BotSkillRuns.Progress) {
    OutlinedCard(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(progress.run.name, style = MaterialTheme.typography.titleSmall)
            progress.run.steps.forEachIndexed { index, step ->
                val status = progress.statuses[index]
                val label = when (status) {
                    Status.PENDING -> R.string.bot_skill_run_pending
                    Status.RUNNING -> R.string.bot_skill_run_running
                    Status.DONE -> R.string.bot_skill_run_done
                    Status.FAILED -> R.string.bot_skill_run_failed
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${index + 1}. $step", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text(
                        stringResource(label),
                        style = MaterialTheme.typography.labelSmall,
                        color = when (status) {
                            Status.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant
                            Status.RUNNING, Status.DONE -> MaterialTheme.colorScheme.primary
                            Status.FAILED -> MaterialTheme.colorScheme.error
                        },
                    )
                }
            }
        }
    }
}
