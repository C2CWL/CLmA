package com.clma.app.ui.pages.setting

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.data.agentdef.LocalToolGroups
import com.clma.app.data.ai.tools.ApprovalMode
import com.clma.app.data.ai.tools.LocalToolInventory
import com.clma.app.data.ai.tools.LocalToolPalette
import com.clma.app.data.ai.tools.LocalToolPaletteHit
import com.clma.app.data.ai.tools.LocalTools
import com.clma.app.data.ai.tools.ToolApprovalDefaults
import com.clma.app.data.ai.tools.ToolApprovalPolicy
import com.clma.app.data.preferences.ToolApprovalPreferences
import com.clma.app.ui.components.ai.ToolDisplayHeadline
import com.clma.app.ui.components.ai.ToolDisplaySupporting
import com.clma.app.ui.components.ai.rememberToolDisplaySearchText
import com.clma.app.ui.components.ai.toolNameWithId
import com.clma.app.ui.components.nav.BackButton
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.components.ui.CardGroupScope
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.ui.theme.SettingsChoiceMark
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.SettingsSegment
import com.clma.app.ui.theme.SettingsSegmentedRow
import com.clma.app.ui.theme.SettingsSwitch as Switch
import com.clma.app.ui.theme.SettingsTopBar
import com.clma.app.ui.theme.settingsFieldColors
import com.clma.app.utils.plus
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

internal const val MCP_WAIVER_TARGET = "<mcp relayed tools>"

@Composable
fun SettingToolApprovalsPage() {
    val store = koinInject<ToolApprovalPreferences>()
    val blocked by store.blacklistFlow.collectAsStateWithLifecycle(initialValue = emptySet())
    val mode by store.modeFlow.collectAsStateWithLifecycle(initialValue = ApprovalMode.MANUAL)
    val waived by store.floorWaivedFlow.collectAsStateWithLifecycle(initialValue = emptySet())
    val requireMcp by store.mcpRequireApprovalFlow.collectAsStateWithLifecycle(initialValue = true)
    val scope = rememberCoroutineScope()
    var showAuto by remember { mutableStateOf(false) }
    var waiver by remember { mutableStateOf<String?>(null) }

    fun save(action: suspend ToolApprovalPreferences.() -> Unit) {
        scope.launch { store.action() }
    }

    fun changeTool(name: String, required: Boolean) {
        when {
            name !in ToolApprovalDefaults.NO_ALWAYS_ALLOW -> save { setBlacklisted(name, required) }
            required -> save { setFloorWaived(name, false) }
            else -> waiver = name
        }
    }

    waiver?.let { name ->
        WaiverPrompt(name, dismiss = { waiver = null }) {
            waiver = null
            save {
                when (name) {
                    MCP_WAIVER_TARGET -> setMcpRequireApproval(false)
                    else -> setFloorWaived(name, true)
                }
            }
        }
    }
    if (showAuto) {
        AutoPrompt(dismiss = { showAuto = false }) {
            showAuto = false
            save { setMode(ApprovalMode.AUTO) }
        }
    }

    val factory = koinInject<LocalTools>()
    val palette = remember { loadApprovalTools(factory) }
    var search by rememberSaveable { mutableStateOf("") }
    val localized = rememberToolDisplaySearchText()

    Scaffold(
        containerColor = settingsPageContainerColor(),
        topBar = {
            SettingsTopBar(
                navigationIcon = { BackButton() },
                title = { Text(stringResource(R.string.setting_page_tool_approvals)) },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = padding + PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                ModeCard(mode) { next ->
                    if (next == ApprovalMode.AUTO) {
                        if (mode != next) showAuto = true
                    } else {
                        save { setMode(next) }
                    }
                }
            }
            item { ApprovalSummary(mode, blocked.size) { save { clearBlacklist() } } }
            item {
                TextField(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    singleLine = true,
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text(stringResource(R.string.setting_page_tool_approvals_search)) },
                    shape = SettingsDesign.SearchShape,
                    colors = settingsFieldColors(search = true),
                )
            }
            if (palette == null) {
                item { DirectoryMessage(failed = true) }
            } else {
                val matches = palette.approvalMatches(search, localized)
                if (matches.isEmpty()) {
                    item { DirectoryMessage(failed = false) }
                } else {
                    val sections = matches.groupBy { it.group }
                    for (group in palette.groups) {
                        val tools = sections[group] ?: continue
                        item(key = "group:${group}") {
                            ApprovalGroup(localToolTitleRes(group)) {
                                for (tool in tools) {
                                    localApproval(tool.name, waived, blocked, ::changeTool)
                                }
                            }
                        }
                    }
                }
                item {
                    TextButton(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        onClick = {
                            val recommended = palette.hits.map { it.name }
                                .filter(ToolApprovalDefaults.DANGEROUS_TOOLS::contains)
                            save { restoreRecommended(recommended) }
                        },
                    ) {
                        Text(stringResource(R.string.setting_page_tool_approvals_add_recommended))
                    }
                }
            }
            item(key = "mcp-approval-card") {
                ApprovalGroup(R.string.setting_page_tool_approvals_mcp_group) {
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_page_tool_approvals_mcp_switch)) },
                        trailingContent = {
                            Switch(checked = requireMcp, onCheckedChange = { required ->
                                if (required) save { setMcpRequireApproval(true) }
                                else waiver = MCP_WAIVER_TARGET
                            })
                        },
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (!requireMcp) WaiverNotice()
                                ApprovalHint(R.string.setting_page_tool_approvals_mcp_switch_desc)
                            }
                        },
                    )
                }
            }
            item {
                ApprovalHint(R.string.setting_page_tool_approvals_mcp_note, Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

private fun loadApprovalTools(factory: LocalTools): LocalToolPalette? = runCatching {
    val inventories = LocalToolGroups.all.map { option ->
        val tools = factory.getTools(listOf(option), filterUnavailable = false)
        LocalToolInventory(group = option, tools = tools)
    }
    LocalToolPalette.build(inventories)
}.getOrNull()

private fun LocalToolPalette.approvalMatches(
    query: String,
    localized: Map<String, String>,
): List<LocalToolPaletteHit> {
    val candidates = if (query.isBlank()) hits else buildList {
        val ranked = matchAll(query)
        addAll(ranked)
        val known = ranked.mapTo(hashSetOf()) { it.name }
        val term = query.trim()
        for (hit in hits) {
            if (hit.name in known) continue
            if (localized[hit.name]?.contains(term, ignoreCase = true) == true) add(hit)
        }
    }
    return candidates.filterNot { it.name == ToolApprovalPolicy.ASK_USER_TOOL_NAME }
}

@Composable
private fun DirectoryMessage(failed: Boolean) {
    val label = if (failed) R.string.setting_page_tool_approvals_load_failed
        else R.string.setting_page_tool_approvals_no_match
    val colors = MaterialTheme.colorScheme
    Text(
        stringResource(label),
        modifier = Modifier.padding(horizontal = 16.dp),
        color = if (failed) colors.error else colors.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun ApprovalGroup(title: Int, rows: CardGroupScope.() -> Unit) {
    CardGroup(
        title = { Text(stringResource(title)) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        content = rows,
    )
}

private fun CardGroupScope.localApproval(
    name: String,
    waivers: Set<String>,
    blacklist: Set<String>,
    change: (String, Boolean) -> Unit,
) {
    val highRisk = name in ToolApprovalDefaults.NO_ALWAYS_ALLOW
    val waived = highRisk && name in waivers
    val required = if (highRisk) !waived else name in blacklist
    item(
        headlineContent = {
            ToolDisplayHeadline(toolName = name, tag = if (highRisk) ({ HighRiskTag() }) else null)
        },
        trailingContent = { Switch(checked = required, onCheckedChange = { change(name, it) }) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                ToolDisplaySupporting(toolName = name)
                when {
                    waived -> WaiverNotice()
                    highRisk -> ApprovalHint(R.string.setting_page_tool_approvals_floor_badge)
                    else -> ApprovalHint(R.string.setting_page_tool_approvals_switch_desc)
                }
            }
        },
    )
}

@Composable
private fun ApprovalHint(label: Int, modifier: Modifier = Modifier) {
    Text(
        stringResource(label),
        modifier = modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun WaiverNotice() {
    Text(
        stringResource(R.string.setting_page_tool_approvals_floor_waived),
        color = MaterialTheme.colorScheme.error,
        fontWeight = FontWeight.Medium,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
internal fun HighRiskTag() {
    val colors = MaterialTheme.colorScheme
    val badge = Modifier.clip(RoundedCornerShape(4.dp))
        .background(colors.errorContainer).padding(horizontal = 6.dp, vertical = 1.dp)
    Text(
        stringResource(R.string.setting_page_tool_approvals_high_risk_tag),
        modifier = badge,
        color = colors.onErrorContainer,
        style = MaterialTheme.typography.labelSmall,
    )
}

private val modeLabels = listOf(
    ApprovalMode.AUTO to R.string.setting_page_tool_approvals_mode_auto,
    ApprovalMode.SEMI to R.string.setting_page_tool_approvals_mode_semi,
    ApprovalMode.MANUAL to R.string.setting_page_tool_approvals_mode_manual,
)

@Composable
private fun ModeCard(mode: ApprovalMode, choose: (ApprovalMode) -> Unit) {
    val frame = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
        .clip(SettingsDesign.CardShape).background(SettingsDesign.card())
        .padding(horizontal = 16.dp, vertical = 12.dp)
    Column(frame, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.setting_page_tool_approvals_mode_title),
            color = SettingsDesign.primary(),
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium,
        )
        SettingsSegmentedRow {
            for ((option, label) in modeLabels) {
                SettingsSegment(selected = option == mode, onClick = { choose(option) }) {
                    Text(stringResource(label))
                }
            }
        }
        val description = when (mode) {
            ApprovalMode.AUTO -> R.string.setting_page_tool_approvals_auto_desc
            ApprovalMode.SEMI -> R.string.setting_page_tool_approvals_semi_desc
            ApprovalMode.MANUAL -> R.string.setting_page_tool_approvals_manual_desc
        }
        val warning = mode == ApprovalMode.AUTO
        val error = MaterialTheme.colorScheme.error
        val emphasis = if (warning) {
            Modifier.fillMaxWidth().clip(SettingsDesign.BadgeShape)
                .background(error.copy(alpha = .10f)).padding(horizontal = 10.dp, vertical = 8.dp)
        } else Modifier
        Text(
            stringResource(description),
            modifier = emphasis,
            color = if (warning) error else SettingsDesign.secondary(),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun ApprovalSummary(mode: ApprovalMode, count: Int, clear: () -> Unit) {
    val header = when (mode) {
        ApprovalMode.AUTO -> R.string.setting_page_tool_approvals_blacklist_ignored
        ApprovalMode.SEMI -> R.string.setting_page_tool_approvals_header
        ApprovalMode.MANUAL -> R.string.setting_page_tool_approvals_blacklist_manual
    }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val style = MaterialTheme.typography.bodyMedium
        Text(stringResource(header), color = MaterialTheme.colorScheme.onSurfaceVariant, style = style)
        if (mode == ApprovalMode.SEMI) {
            val summary = when (count) {
                0 -> stringResource(R.string.setting_page_tool_approvals_empty)
                else -> stringResource(R.string.setting_page_tool_approvals_summary, count)
            }
            Text(summary, fontWeight = FontWeight.Medium, style = style)
        }
        if (count > 0) {
            TextButton(onClick = clear) { Text(stringResource(R.string.setting_page_tool_approvals_revoke_all)) }
        }
    }
}

@Composable
private fun AutoPrompt(dismiss: () -> Unit, confirm: () -> Unit) {
    AppAlertDialog(
        onDismissRequest = dismiss,
        title = {
            Text(stringResource(R.string.setting_page_tool_approvals_auto_dialog_title), fontWeight = FontWeight.Bold)
        },
        text = { Text(stringResource(R.string.setting_page_tool_approvals_auto_dialog_body)) },
        dismissButton = {
            DialogSecondaryButton(onClick = dismiss) {
                Text(stringResource(R.string.setting_page_tool_approvals_auto_dialog_cancel))
            }
        },
        confirmButton = {
            DialogPrimaryButton(onClick = confirm, destructive = true) {
                Text(stringResource(R.string.setting_page_tool_approvals_auto_dialog_confirm))
            }
        },
    )
}

private val waiverLabels = mapOf(
    MCP_WAIVER_TARGET to R.string.setting_page_tool_approvals_waiver_risk_mcp_relayed,
    "mcp_add" to R.string.setting_page_tool_approvals_waiver_risk_mcp_install,
    "mcp_update" to R.string.setting_page_tool_approvals_waiver_risk_mcp_install,
    "eval_javascript" to R.string.setting_page_tool_approvals_waiver_risk_eval_js,
    "skill_install_from_url" to R.string.setting_page_tool_approvals_waiver_risk_skill_install,
    "skill_install_from_text" to R.string.setting_page_tool_approvals_waiver_risk_skill_install,
    "browser_eval_js" to R.string.setting_page_tool_approvals_waiver_risk_browser_eval_js,
    "keystore_generate_key" to R.string.setting_page_tool_approvals_waiver_risk_keystore_generate,
    "keystore_decrypt" to R.string.setting_page_tool_approvals_waiver_risk_keystore_decrypt,
    "nfc_write_tag" to R.string.setting_page_tool_approvals_waiver_risk_nfc_write,
    "grant_directory_access" to R.string.setting_page_tool_approvals_waiver_risk_grant_directory,
)

@Composable
internal fun waiverRiskText(target: String): String {
    val risk = waiverLabels[target] ?: R.string.setting_page_tool_approvals_waiver_risk_generic
    return stringResource(risk)
}

@Composable
private fun WaiverPrompt(target: String, dismiss: () -> Unit, confirm: () -> Unit) {
    var accepted by remember(target) { mutableStateOf(false) }
    val name = when (target) {
        MCP_WAIVER_TARGET -> stringResource(R.string.setting_page_tool_approvals_mcp_group)
        else -> toolNameWithId(target)
    }
    val message = stringResource(R.string.setting_page_tool_approvals_waiver_dialog_body, name)
    val introduction = buildAnnotatedString {
        append(message)
        val start = message.indexOf(name)
        if (start >= 0) {
            addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), start, start + name.length)
        }
    }
    val warnings = listOf(
        waiverRiskText(target),
        stringResource(R.string.setting_page_tool_approvals_waiver_risk_remote),
        stringResource(R.string.setting_page_tool_approvals_waiver_risk_injection),
        stringResource(R.string.setting_page_tool_approvals_waiver_risk_unattended),
    )
    AppAlertDialog(
        onDismissRequest = dismiss,
        icon = {
            Text("⚠", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.headlineSmall)
        },
        title = {
            Text(stringResource(R.string.setting_page_tool_approvals_waiver_dialog_title), textAlign = TextAlign.Center)
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text(introduction, style = MaterialTheme.typography.bodyMedium)
                warnings.forEachIndexed { index, warning -> RiskLine(warning, index == 0) }
                Spacer(Modifier.height(4.dp))
                Disclaimer(accepted) { accepted = it }
            }
        },
        dismissButton = {
            DialogSecondaryButton(onClick = dismiss) {
                Text(stringResource(R.string.setting_page_tool_approvals_waiver_cancel))
            }
        },
        confirmButton = {
            DialogPrimaryButton(enabled = accepted, onClick = confirm, destructive = true) {
                Text(stringResource(R.string.setting_page_tool_approvals_waiver_confirm))
            }
        },
    )
}

@Composable
private fun RiskLine(message: String, primary: Boolean) {
    val colors = MaterialTheme.colorScheme
    val ink = if (primary) colors.error else colors.onSurfaceVariant
    val style = MaterialTheme.typography.bodyMedium
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("•", color = ink, style = style)
        Text(message, color = ink, style = style, fontWeight = if (primary) FontWeight.Medium else null)
    }
}

@Composable
private fun Disclaimer(checked: Boolean, change: (Boolean) -> Unit) {
    val tint = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
    val box = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
        .background(tint).heightIn(min = 48.dp)
        .toggleable(value = checked, role = Role.Checkbox, onValueChange = change)
        .padding(horizontal = 12.dp, vertical = 10.dp)
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = box,
    ) {
        SettingsChoiceMark(selected = checked, destructive = true)
        Text(
            stringResource(R.string.setting_page_tool_approvals_waiver_disclaimer),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
