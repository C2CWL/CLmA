package com.clma.app.ui.pages.gettingstarted

import androidx.compose.foundation.background
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.ai.tools.LocalToolOption
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.getCurrentAssistant
import com.clma.app.data.permissions.PermissionInventory
import com.clma.app.data.permissions.isAggressive
import com.clma.app.data.permissions.keepAliveVendorOf
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.hooks.writeBooleanPreference
import com.clma.app.ui.theme.CustomColors
import com.clma.app.utils.plus

const val GETTING_STARTED_SEEN_KEY = "getting_started_seen"

enum class GettingStartedStep { Model, Tools, Permissions, Workspace }

fun Settings.hasConfiguredModel(): Boolean {
    for (provider in providers) {
        if (!provider.enabled) continue
        if (provider.models.isNotEmpty()) return true
    }
    return false
}

fun evaluateGettingStartedSteps(settings: Settings, deniedPermissions: Int): Map<GettingStartedStep, Boolean> =
    GettingStartedStep.entries.associateWith { step ->
        when (step) {
            GettingStartedStep.Model -> settings.hasConfiguredModel()
            GettingStartedStep.Tools -> settings.assistants.any { assistant ->
                assistant.localTools.any { tool -> tool != LocalToolOption.TimeInfo }
            }
            GettingStartedStep.Permissions -> deniedPermissions == 0
            GettingStartedStep.Workspace -> settings.assistants.any { assistant -> assistant.workspaceId != null }
        }
    }

private class GuideRow(
    val step: GettingStartedStep,
    val key: String,
    val title: Int,
    val description: Int,
)

private val guideRows = listOf(
    GuideRow(
        GettingStartedStep.Model, "step-model",
        R.string.getting_started_step_model_title, R.string.getting_started_step_model_desc,
    ),
    GuideRow(
        GettingStartedStep.Tools, "step-tools",
        R.string.getting_started_step_tools_title, R.string.getting_started_step_tools_desc,
    ),
    GuideRow(
        GettingStartedStep.Permissions, "step-permissions",
        R.string.getting_started_step_permissions_title, R.string.getting_started_step_permissions_desc,
    ),
    GuideRow(
        GettingStartedStep.Workspace, "step-workspace",
        R.string.getting_started_step_workspace_title, R.string.getting_started_step_workspace_desc,
    ),
)

@Composable
fun GettingStartedPage() {
    val settings = LocalSettings.current
    val nav = LocalNavController.current
    val context = LocalContext.current
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val denied = remember(settings, context) {
        runCatching {
            PermissionInventory.build(context).count {
                it.group == PermissionInventory.Group.ServicesAndIntegrations &&
                    it.status == PermissionInventory.Status.DENIED
            }
        }.getOrElse { 0 }
    }
    val completion = evaluateGettingStartedSteps(settings, denied)
    val completed = completion.values.count { it }
    val assistant = settings.getCurrentAssistant().id.toString()
    val vendor = keepAliveVendorOf(Build.MANUFACTURER, Build.BRAND)

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = CustomColors.topBarColors.containerColor,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.getting_started_title)) },
                colors = CustomColors.topBarColors,
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = padding + PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "intro") {
                GuideNote(
                    R.string.getting_started_intro_title,
                    R.string.getting_started_intro_desc,
                    large = true,
                ) {
                    PrimaryLabel(stringResource(R.string.getting_started_progress, completed, completion.size))
                }
            }
            guideRows.forEachIndexed { index, row ->
                item(key = row.key) {
                    GuideStep(row, index + 1, completion[row.step] == true) {
                        when (row.step) {
                            GettingStartedStep.Model -> nav.navigate(Screen.SettingProvider)
                            GettingStartedStep.Tools -> nav.navigate(Screen.AssistantLocalTool(assistant))
                            GettingStartedStep.Permissions -> nav.navigate(Screen.SettingPermissions)
                            GettingStartedStep.Workspace -> nav.navigate(Screen.AssistantBasic(assistant))
                        }
                    }
                }
                if (row.step == GettingStartedStep.Permissions && vendor.isAggressive) {
                    item(key = "keepalive") {
                        GuideNote(
                            R.string.getting_started_keepalive_title,
                            R.string.getting_started_keepalive_desc,
                            large = false,
                        ) {
                            TextButton(
                                onClick = { nav.navigate(Screen.SettingAccessibility) },
                                contentPadding = PaddingValues(0.dp),
                            ) {
                                Text(stringResource(R.string.getting_started_keepalive_open))
                            }
                        }
                    }
                }
            }
            item(key = "actions") {
                GuideActions {
                    context.writeBooleanPreference(GETTING_STARTED_SEEN_KEY, true)
                    nav.popBackStack()
                }
            }
        }
    }
}

@Composable
private fun guideSurface(): Modifier = Modifier
    .fillMaxWidth()
    .padding(horizontal = 4.dp)
    .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(20.dp))
    .padding(16.dp)

@Composable
private fun GuideText(title: Int, description: Int, large: Boolean) {
    val type = MaterialTheme.typography
    Text(
        text = stringResource(title),
        fontWeight = FontWeight.SemiBold,
        style = if (large) type.titleMedium else type.titleSmall,
    )
    Text(
        text = stringResource(description),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = if (large) type.bodyMedium else type.bodySmall,
    )
}

@Composable
private fun GuideNote(title: Int, description: Int, large: Boolean, footer: @Composable () -> Unit) {
    Column(guideSurface(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GuideText(title, description, large)
        footer()
    }
}

@Composable
private fun PrimaryLabel(label: String) {
    Text(label, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
}

@Composable
private fun StepNumber(number: Int, complete: Boolean) {
    val palette = MaterialTheme.colorScheme
    val fill = if (complete) palette.primary else palette.surfaceContainerHighest
    val ink = if (complete) palette.onPrimary else palette.onSurfaceVariant
    Box(Modifier.size(28.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) {
        Text(
            text = if (complete) "✓" else number.toString(),
            color = ink,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun GuideStep(row: GuideRow, number: Int, complete: Boolean, open: () -> Unit) {
    Row(guideSurface(), verticalAlignment = Alignment.Top) {
        StepNumber(number, complete)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            GuideText(row.title, row.description, large = false)
        }
        Spacer(Modifier.width(8.dp))
        if (complete) {
            PrimaryLabel(stringResource(R.string.getting_started_done))
        } else {
            TextButton(onClick = open) {
                Text(
                    text = stringResource(R.string.getting_started_go),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

@Composable
private fun GuideActions(close: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Button(onClick = close, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.getting_started_finish))
        }
        TextButton(onClick = close) {
            Text(stringResource(R.string.getting_started_later))
        }
    }
}
