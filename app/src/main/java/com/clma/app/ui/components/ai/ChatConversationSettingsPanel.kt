package com.clma.app.ui.components.ai

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.ai.provider.Model
import com.clma.app.data.ai.HandoffMode
import com.clma.app.data.ai.tools.SearchMode
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.ai.mcp.McpManager
import com.clma.app.data.ai.tools.ApprovalMode
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.datastore.getCurrentAssistant
import com.clma.app.data.datastore.getContextCompactionTargetTokens
import com.clma.app.data.datastore.getEffectiveContextLength
import com.clma.app.data.datastore.resolveChatModel
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.Conversation
import com.clma.app.data.preferences.ToolApprovalPreferences
import com.clma.app.data.repository.WorkspaceRepository
import com.clma.app.subagent.SubAgentDispatchProfile
import com.clma.app.ui.components.ui.AppDropdownMenu
import com.clma.app.ui.components.ui.AppDropdownMenuItem
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.hooks.rememberSharedPreferenceString
import com.clma.app.ui.theme.SettingsChrome
import com.clma.app.ui.theme.SettingsDesign
import com.composables.icons.lucide.Bot
import com.composables.icons.lucide.List
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Package
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.Clock02
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Share01
import me.rerere.hugeicons.stroke.Package01
import me.rerere.hugeicons.stroke.Tick02
import org.koin.compose.koinInject

private val PanelArrivalEasing = CubicBezierEasing(0.2f, 0.78f, 0.22f, 1f)
private val PanelDepartureEasing = CubicBezierEasing(0.4f, 0f, 0.75f, 0.3f)

/**
 * Top-anchored 「本对话设置」 panel: conversation outline/compress, search + workspace,
 * and Agent controls (approval, dispatch, chat grants, MCP, extensions).
 */
@Composable
fun ChatConversationSettingsPanel(
    visible: Boolean,
    onDismiss: () -> Unit,
    conversation: Conversation,
    assistant: Assistant,
    settings: Settings,
    enableSearch: Boolean,
    model: Model?,
    mcpManager: McpManager,
    onUpdateSearchMode: (SearchMode) -> Unit,
    onUpdateSearchService: (Int) -> Unit,
    onUpdateAssistant: (Assistant) -> Unit,
    onUpdateConversation: (Conversation) -> Unit,
    onCompressContext: (additionalPrompt: String, targetTokens: Int, keepRecentMessages: Int) -> Deferred<Result<Unit>>,
    onOpenMessageOutline: () -> Unit,
    onHandoff: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) = SettingsChrome {
    val scope = rememberCoroutineScope()
    val navController = LocalNavController.current
    val approvalPrefs = koinInject<ToolApprovalPreferences>()
    val settingsStore = koinInject<SettingsStore>()
    val workspaceRepository: WorkspaceRepository = koinInject()
    val workspaces by workspaceRepository.listFlow().collectAsState(initial = emptyList())
    val approvalMode by approvalPrefs.modeFlow.collectAsStateWithLifecycle(initialValue = ApprovalMode.MANUAL)
    val liveSettings by settingsStore.settingsFlow.collectAsStateWithLifecycle()
    val dispatchProfile = liveSettings.subAgentDispatchProfile
    val currentModel = model ?: settings.resolveChatModel(conversation.chatModelId, conversation.assistantId)

    var showPresetSheet by remember { mutableStateOf(false) }
    var showInjectionSheet by remember { mutableStateOf(false) }
    var showCompressDialog by remember { mutableStateOf(false) }
    var pendingAuto by remember { mutableStateOf(false) }

    if (visible) BackHandler(onBack = onDismiss)

    // The panel keeps its measured bounds and scales from the settings icon's edge,
    // rather than sliding a large, clipped block across the conversation.
    val panelVisibility = remember { MutableTransitionState(false) }
    panelVisibility.targetState = visible
    val transition = rememberTransition(panelVisibility, label = "Conversation settings")
    val movement = with(LocalDensity.current) { 6.dp.roundToPx() }
    val pivot = TransformOrigin(
        pivotFractionX = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 0.13f else 0.87f,
        pivotFractionY = 0f,
    )
    val panelShape = RoundedCornerShape(24.dp)
    val panelColor = lerp(MaterialTheme.colorScheme.background, SettingsDesign.card(), 0.48f)

    Box(modifier = modifier.fillMaxSize()) {
        transition.AnimatedVisibility(
            visible = { it },
            enter = fadeIn(animationSpec = tween(145, easing = PanelArrivalEasing)),
            exit = fadeOut(animationSpec = tween(110, easing = PanelDepartureEasing)),
        ) {
            Box(
                modifier = Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.22f))
                    .clickable(enabled = visible, onClick = onDismiss),
            )
        }

        transition.AnimatedVisibility(
            visible = { it },
            enter = slideInVertically(
                initialOffsetY = { -movement },
                animationSpec = tween(170, easing = PanelArrivalEasing),
            ) + scaleIn(
                initialScale = 0.97f,
                transformOrigin = pivot,
                animationSpec = tween(170, easing = PanelArrivalEasing),
            ) + fadeIn(animationSpec = tween(130, easing = PanelArrivalEasing)),
            exit = slideOutVertically(
                targetOffsetY = { -movement / 2 },
                animationSpec = tween(115, easing = PanelDepartureEasing),
            ) + scaleOut(
                targetScale = 0.985f,
                transformOrigin = pivot,
                animationSpec = tween(115, easing = PanelDepartureEasing),
            ) + fadeOut(animationSpec = tween(115, easing = PanelDepartureEasing)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SettingsDesign.PageInset, vertical = 4.dp)
                    .heightIn(max = 520.dp),
                shape = panelShape,
                color = panelColor,
                contentColor = MaterialTheme.colorScheme.onBackground,
                border = BorderStroke(1.dp, SettingsDesign.primary().copy(alpha = 0.10f)),
                tonalElevation = 0.dp,
                shadowElevation = 10.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(top = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(SettingsDesign.GroupGap),
                ) {
                    Text(
                        text = stringResource(R.string.chat_conversation_settings),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )

                    AgentModeHint(agentModeEnabled = conversation.agentModeEnabled)

                    SettingsGroupCard(title = stringResource(R.string.chat_conversation_settings_group_chat)) {
                        SettingsActionRow(
                            icon = Lucide.List,
                            title = stringResource(R.string.chat_conversation_settings_message_outline),
                            subtitle = stringResource(R.string.chat_conversation_settings_message_outline_desc),
                            onClick = {
                                onDismiss()
                                onOpenMessageOutline()
                            },
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 50.dp, end = 12.dp),
                            color = SettingsDesign.divider(),
                        )
                        ConversationSettingsRow(
                            leadingContent = {
                                SettingsIconBadge(icon = { Icon(HugeIcons.Package01, null, Modifier.size(16.dp)) })
                            },
                            headlineContent = {
                                Text(stringResource(R.string.chat_page_compress_context))
                            },
                            supportingContent = {
                                Text(
                                    text = stringResource(R.string.chat_page_compress_context_desc),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailingContent = {
                                if (conversation.messageNodes.isNotEmpty()) {
                                    Text(
                                        text = stringResource(
                                            R.string.chat_page_message_count,
                                            conversation.messageNodes.size,
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    Icon(
                                        HugeIcons.ArrowRight01,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },

                            modifier = Modifier.clickable { showCompressDialog = true },
                        )
                        if (onHandoff != null) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 50.dp, end = 12.dp),
                                color = SettingsDesign.divider(),
                            )
                            var modeName by rememberSharedPreferenceString(HandoffMode.KEY)
                            val mode = HandoffMode.read(modeName)
                            var open by remember { mutableStateOf(false) }
                            Box {
                                SettingsActionRow(
                                    icon = HugeIcons.ArrowDown01,
                                    title = stringResource(R.string.chat_handoff_mode),
                                    subtitle = handoffModeLabel(mode),
                                    onClick = { open = true },
                                )
                                AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                                    HandoffMode.entries.forEach { option ->
                                        AppDropdownMenuItem(
                                            text = { Text(handoffModeLabel(option)) },
                                            leadingIcon = {
                                                if (option == mode) Icon(HugeIcons.Tick02, null, Modifier.size(16.dp))
                                            },
                                            onClick = {
                                                modeName = option.name
                                                open = false
                                            },
                                        )
                                    }
                                }
                            }
                            SettingsActionRow(
                                icon = HugeIcons.Share01,
                                title = stringResource(R.string.chat_handoff_title),
                                subtitle = if (mode == HandoffMode.DIRECT) handoffModeLabel(mode) else stringResource(R.string.chat_handoff_desc),
                                onClick = {
                                    onDismiss()
                                    onHandoff()
                                },
                            )
                        }
                    }

                    SettingsGroupCard(title = stringResource(R.string.chat_context_operation_log_group)) {
                        SettingsActionRow(
                            icon = HugeIcons.Clock02,
                            title = stringResource(R.string.chat_context_operation_log),
                            subtitle = stringResource(R.string.chat_context_operation_log_desc),
                            onClick = {
                                onDismiss()
                                navController.navigate(Screen.ContextOperationLog)
                            },
                        )
                    }

                    SettingsGroupCard(title = stringResource(R.string.chat_conversation_settings_group_general)) {
                        SearchControlCard(
                            enableSearch = enableSearch,
                            settings = settings,
                            model = currentModel,
                            onUpdateSearchMode = onUpdateSearchMode,
                            onUpdateSearchService = onUpdateSearchService,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                        if (workspaces.isNotEmpty()) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 50.dp, end = 12.dp),
                                color = SettingsDesign.divider(),
                            )
                            WorkspacePickerListItem(
                                assistant = assistant,
                                conversation = conversation,
                                workspaces = workspaces,
                                onUpdateAssistant = onUpdateAssistant,
                                onUpdateConversation = onUpdateConversation,
                                onNavigateToDetail = { id ->
                                    onDismiss()
                                    navController.navigate(Screen.WorkspaceDetail(id))
                                },
                                onNavigateToTerminal = { id ->
                                    onDismiss()
                                    navController.navigate(Screen.WorkspaceTerminal(id))
                                },
                                onNavigateToManage = {
                                    onDismiss()
                                    navController.navigate(Screen.Workspaces)
                                },
                                containerColor = Color.Transparent,
                            )
                        }
                    }

                    SettingsGroupCard(title = stringResource(R.string.chat_conversation_settings_group_agent)) {
                        ApprovalModeRow(
                            mode = approvalMode,
                            onSelect = { mode ->
                                if (mode == ApprovalMode.AUTO && approvalMode != ApprovalMode.AUTO) {
                                    pendingAuto = true
                                } else {
                                    scope.launch { approvalPrefs.setMode(mode) }
                                }
                            },
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 50.dp, end = 12.dp),
                            color = SettingsDesign.divider(),
                        )
                        DispatchProfileRow(
                            profile = dispatchProfile,
                            onSelect = { profile ->
                                scope.launch {
                                    settingsStore.update { it.copy(subAgentDispatchProfile = profile) }
                                }
                            },
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 50.dp, end = 12.dp),
                            color = SettingsDesign.divider(),
                        )
                        val grantCount = rememberChatGrantCount(conversation.id)
                        ConversationSettingsRow(
                            leadingContent = {
                                SettingsIconBadge(
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                ) {
                                    Text("\uD83D\uDD13", style = MaterialTheme.typography.labelMedium)
                                }
                            },
                            headlineContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(stringResource(R.string.setting_page_tool_approvals_preset_chip))
                                    if (grantCount > 0) {
                                        Spacer(Modifier.size(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                        ) {
                                            Text(
                                                text = grantCount.toString(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                            )
                                        }
                                    }
                                }
                            },
                            supportingContent = {
                                Text(
                                    text = stringResource(R.string.setting_page_tool_approvals_preset_subtitle),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailingContent = {
                                Icon(
                                    HugeIcons.ArrowRight01,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },

                            modifier = Modifier.clickable { showPresetSheet = true },
                        )

                        if (settings.mcpServers.isNotEmpty()) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 50.dp, end = 12.dp),
                                color = SettingsDesign.divider(),
                            )
                            McpPickerListItem(
                                assistant = assistant,
                                servers = settings.mcpServers,
                                mcpManager = mcpManager,
                                onUpdateAssistant = onUpdateAssistant,
                                modifier = Modifier,
                            )
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(start = 50.dp, end = 12.dp),
                            color = SettingsDesign.divider(),
                        )
                        val modeAndLorebookCount =
                            if (assistant.allowConversationPromptInjection) {
                                conversation.modeInjectionIds.size + conversation.lorebookIds.size
                            } else {
                                assistant.modeInjectionIds.size + assistant.lorebookIds.size
                            }
                        val activeCount =
                            assistant.quickMessageIds.size +
                                modeAndLorebookCount +
                                assistant.enabledSkills.size
                        ConversationSettingsRow(
                            leadingContent = {
                                SettingsIconBadge {
                                    Icon(Lucide.Package, null, Modifier.size(16.dp))
                                }
                            },
                            headlineContent = {
                                Text(stringResource(R.string.assistant_page_tab_extensions))
                            },
                            trailingContent = {
                                if (activeCount > 0) {
                                    Text(
                                        text = activeCount.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                } else {
                                    Icon(
                                        HugeIcons.ArrowRight01,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },

                            modifier = Modifier.clickable { showInjectionSheet = true },
                        )
                    }
                }
            }
        }

        if (visible) {
            if (showPresetSheet) {
            ChatToolPresetSheet(
                conversationId = conversation.id,
                assistant = liveSettings.getCurrentAssistant(),
                onDismiss = { showPresetSheet = false },
            )
        }
        if (showInjectionSheet) {
            InjectionQuickConfigSheet(
                conversation = conversation,
                assistant = assistant,
                settings = settings,
                onUpdateAssistant = onUpdateAssistant,
                onUpdateConversation = onUpdateConversation,
                onDismiss = { showInjectionSheet = false },
                onDismissAll = {
                    showInjectionSheet = false
                    onDismiss()
                },
            )
        }
        if (showCompressDialog) {
            CompressContextDialog(
                defaultTargetTokens = settings.getContextCompactionTargetTokens(
                    settings.getEffectiveContextLength(currentModel),
                ),
                onDismiss = { showCompressDialog = false },
                onConfirm = { additionalPrompt, targetTokens, keepRecentMessages ->
                    onCompressContext(additionalPrompt, targetTokens, keepRecentMessages)
                },
            )
        }
        if (pendingAuto) {
            AlertDialog(
                onDismissRequest = { pendingAuto = false },
                title = {
                    Text(
                        text = stringResource(R.string.setting_page_tool_approvals_auto_dialog_title),
                        fontWeight = FontWeight.Bold,
                    )
                },
                text = { Text(stringResource(R.string.setting_page_tool_approvals_auto_dialog_body)) },
                confirmButton = {
                    TextButton(onClick = {
                        pendingAuto = false
                        scope.launch { approvalPrefs.setMode(ApprovalMode.AUTO) }
                    }) {
                        Text(
                            text = stringResource(R.string.setting_page_tool_approvals_auto_dialog_confirm),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingAuto = false }) {
                        Text(stringResource(R.string.setting_page_tool_approvals_auto_dialog_cancel))
                    }
                },
            )
        }
        }
    } // Box
}

@Composable
private fun AgentModeHint(agentModeEnabled: Boolean) {
    val tint = MaterialTheme.colorScheme.primary
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        shape = SettingsDesign.SearchShape,
        color = SettingsDesign.card(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            SettingsIconBadge(
                containerColor = tint.copy(alpha = 0.12f),
                contentColor = tint,
            ) {
                Icon(Lucide.Bot, contentDescription = null, modifier = Modifier.size(16.dp))
            }
            Text(
                text = if (agentModeEnabled) {
                    stringResource(R.string.chat_conversation_settings_hint_agent)
                } else {
                    stringResource(R.string.chat_conversation_settings_hint_chat)
                },
                style = MaterialTheme.typography.labelSmall,
                color = SettingsDesign.secondary(),
            )
        }
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 12.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = SettingsDesign.secondary(),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
        )
        Surface(
            shape = SettingsDesign.CardShape,
            color = SettingsDesign.card(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun SettingsIconBadge(
    containerColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.13f),
    contentColor: Color = MaterialTheme.colorScheme.primary,
    icon: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(SettingsDesign.BadgeShape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides contentColor,
        ) { icon() }
    }
}

@Composable
private fun ConversationSettingsRow(
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    leadingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = SettingsDesign.RowHeight)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        leadingContent?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            CompositionLocalProvider(LocalContentColor provides SettingsDesign.primary()) {
                ProvideTextStyle(MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), headlineContent)
            }
            if (supportingContent != null) {
                CompositionLocalProvider(LocalContentColor provides SettingsDesign.secondary()) {
                    ProvideTextStyle(MaterialTheme.typography.bodySmall, supportingContent)
                }
            }
        }
        trailingContent?.invoke()
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    ConversationSettingsRow(
        leadingContent = {
            SettingsIconBadge {
                Icon(icon, null, Modifier.size(16.dp))
            }
        },
        headlineContent = { Text(title) },
        supportingContent = {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Icon(
                HugeIcons.ArrowRight01,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },

        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun ApprovalModeRow(
    mode: ApprovalMode,
    onSelect: (ApprovalMode) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        ConversationSettingsRow(
            leadingContent = {
                SettingsIconBadge {
                    Icon(HugeIcons.Tick02, null, Modifier.size(16.dp))
                }
            },
            headlineContent = {
                Text(stringResource(R.string.setting_page_tool_approvals_mode_title))
            },
            supportingContent = {
                Text(
                    text = stringResource(R.string.chat_conversation_settings_approval_modes),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailingContent = {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    onClick = { open = true },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(approvalModeLabel(mode), style = MaterialTheme.typography.labelMedium)
                        Icon(HugeIcons.ArrowDown01, null, Modifier.size(12.dp))
                    }
                }
            },

            modifier = Modifier.clickable { open = true },
        )
        AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ApprovalMode.entries.forEach { entry ->
                AppDropdownMenuItem(
                    text = { Text(approvalModeLabel(entry)) },
                    leadingIcon = {
                        if (entry == mode) {
                            Icon(HugeIcons.Tick02, null, Modifier.size(16.dp))
                        }
                    },
                    onClick = {
                        open = false
                        onSelect(entry)
                    },
                )
            }
        }
    }
}

@Composable
private fun DispatchProfileRow(
    profile: SubAgentDispatchProfile,
    onSelect: (SubAgentDispatchProfile) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        ConversationSettingsRow(
            leadingContent = {
                SettingsIconBadge {
                    Icon(Lucide.Bot, null, Modifier.size(16.dp))
                }
            },
            headlineContent = {
                Text(stringResource(R.string.setting_sub_agents_dispatch_profile_title))
            },
            supportingContent = {
                Text(
                    text = stringResource(R.string.chat_conversation_settings_dispatch_range),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailingContent = {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    onClick = { open = true },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(dispatchProfileLabel(profile), style = MaterialTheme.typography.labelMedium)
                        Icon(HugeIcons.ArrowDown01, null, Modifier.size(12.dp))
                    }
                }
            },

            modifier = Modifier.clickable { open = true },
        )
        AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SubAgentDispatchProfile.entries.forEach { entry ->
                AppDropdownMenuItem(
                    text = { Text(dispatchProfileLabel(entry)) },
                    leadingIcon = {
                        if (entry == profile) {
                            Icon(HugeIcons.Tick02, null, Modifier.size(16.dp))
                        }
                    },
                    onClick = {
                        open = false
                        onSelect(entry)
                    },
                )
            }
        }
    }
}

@Composable
private fun handoffModeLabel(mode: HandoffMode): String = stringResource(
    when (mode) {
        HandoffMode.REVIEW -> R.string.chat_handoff_review
        HandoffMode.DIRECT -> R.string.chat_handoff_direct
        HandoffMode.DRAFT -> R.string.chat_handoff_create
    },
)

@Composable
private fun approvalModeLabel(mode: ApprovalMode): String = stringResource(
    when (mode) {
        ApprovalMode.AUTO -> R.string.setting_page_tool_approvals_mode_auto
        ApprovalMode.SEMI -> R.string.setting_page_tool_approvals_mode_semi
        ApprovalMode.MANUAL -> R.string.setting_page_tool_approvals_mode_manual
    }
)

@Composable
private fun dispatchProfileLabel(profile: SubAgentDispatchProfile): String = stringResource(
    when (profile) {
        SubAgentDispatchProfile.NEVER -> R.string.setting_sub_agents_profile_never
        SubAgentDispatchProfile.ASSIST -> R.string.setting_sub_agents_profile_assist
        SubAgentDispatchProfile.NORMAL -> R.string.setting_sub_agents_profile_normal
        SubAgentDispatchProfile.BURST -> R.string.setting_sub_agents_profile_burst
        SubAgentDispatchProfile.UNLEASHED -> R.string.setting_sub_agents_profile_unleashed
    }
)
