package com.clma.app.ui.components.message

import com.clma.app.data.botmode.settings.canGrantForBot

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.clma.app.service.PendingToolInteractions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.dokar.sonner.ToastType
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import com.clma.ai.ui.ToolApprovalState
import com.clma.ai.ui.UIMessagePart
import com.clma.common.http.jsonObjectOrNull
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.BubbleChatQuestion
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.File02
import me.rerere.hugeicons.stroke.Lock
import me.rerere.hugeicons.stroke.Refresh03
import me.rerere.hugeicons.stroke.Tick01
import me.rerere.hugeicons.stroke.Tools
import com.clma.app.ui.components.ai.McpServerTag
import com.clma.app.ui.components.ai.ToolDisplaySupporting
import com.clma.app.R
import com.clma.app.data.ai.tools.ToolApprovalPolicy
import com.clma.app.data.datastore.ToolCallStyle
import com.clma.app.data.secrets.AgentSecretsStore
import com.clma.app.ui.components.message.tools.ToolUIContext
import com.clma.app.ui.pages.chat.botmode.LocalBotModeEnabled
import com.clma.app.ui.components.message.tools.ToolUIRegistry
import com.clma.app.ui.components.message.tools.ToolResultImage
import com.clma.app.ui.components.richtext.MarkdownBlock
import com.clma.app.ui.components.ui.ChainOfThoughtScope
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.ui.components.ui.DotLoading
import com.clma.app.ui.components.ui.LocalToolCallStyle
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.modifier.shimmer
import com.clma.app.utils.JsonInstant
import com.clma.app.utils.jsonPrimitiveOrNull
import top.yukonga.miuix.kmp.theme.MiuixTheme
import org.koin.compose.koinInject

// Per-tool icon/title/summary/preview rendering now lives in ToolUIRegistry
// (see message/tools/BuiltinToolUIs.kt). This file only keeps the cross-cutting
// approval-card UI and the interactive ask_user / request_secret flows, plus the
// small JSON helper they rely on.
private fun JsonElement?.getStringContent(key: String): String? =
    this?.jsonObjectOrNull?.get(key)?.jsonPrimitiveOrNull?.contentOrNull

private const val INTERACTIVE_CANCEL_REASON = "User cancelled"

@Composable
fun InteractiveToolCard(
    tool: UIMessagePart.Tool,
    loading: Boolean = false,
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String, scope: com.clma.app.service.ChatService.ApprovalScope, toolName: String) -> Unit)? = null,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)? = null,
) {
    if (com.clma.app.data.botmode.BotConfirmedChatTools.contains(tool.toolName)) {
        val conversationId = LocalBotToolConversation.current ?: return
        BotConfirmedToolCard(
            tool = tool,
            conversationId = conversationId,
            loading = loading,
            onDecision = onToolApproval?.let { approve ->
                { accepted ->
                    approve(
                        tool.toolCallId, accepted, if (accepted) "" else INTERACTIVE_CANCEL_REASON,
                        com.clma.app.service.ChatService.ApprovalScope.Once, tool.toolName,
                    )
                }
            },
        )
        return
    }
    if (tool.isPending && LocalPendingToolDialog.current != null) {
        PendingToolButton(tool)
        return
    }
    when (tool.toolName) {
        ToolApprovalPolicy.ASK_USER_TOOL_NAME -> AskUserToolCard(
            tool = tool,
            loading = loading,
            onToolApproval = onToolApproval,
            onToolAnswer = onToolAnswer,
        )
        ToolApprovalPolicy.REQUEST_SECRET_TOOL_NAME -> RequestSecretToolCard(
            tool = tool,
            loading = loading,
            onToolApproval = onToolApproval,
            onToolAnswer = onToolAnswer,
        )
        else -> SecretResultCard(tool)
    }
}


@Composable
fun ChainOfThoughtScope.ChatMessageServerToolStep(
    tool: UIMessagePart.ServerTool,
    generationActive: Boolean = false,
) {
    // Interrupted/history parts can retain IN_PROGRESS indefinitely. Persisted status alone
    // must not keep a loading animation alive after this message stops generating.
    val loading = serverToolLoading(generationActive, tool.isFinished)
    val capsule = LocalToolCallStyle.current == ToolCallStyle.CAPSULE
    ChainOfThoughtStep(
        icon = {
            if (loading) {
                DotLoading(size = if (capsule) 12.dp else 10.dp)
            } else {
                Icon(
                    imageVector = if (capsule) {
                        capsuleToolIcon(tool.toolName.ifBlank { "server_tool" })
                    } else {
                        HugeIcons.Tools
                    },
                    contentDescription = null,
                    modifier = Modifier.size(if (capsule) CapsuleToolIconSize else 16.dp),
                    tint = if (capsule) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        LocalContentColor.current.copy(alpha = 0.7f)
                    },
                )
            }
        },
        label = {
            Text(
                text = stringResource(R.string.chat_message_tool_call_generic, tool.toolName),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (capsule) FontWeight.Medium else null,
                color = if (capsule) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.secondary
                },
                modifier = Modifier.shimmer(isLoading = loading),
                maxLines = if (capsule) 1 else 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

/**
 * Parses a tool's output text as JSON for [ToolUIContext.content]. Returns null both
 * when the tool hasn't executed yet and when the output isn't valid JSON (e.g. a
 * truncation notice - see `maybeTruncateToolOutput`), rather than collapsing a parse
 * failure into an empty [JsonObject]: that used to make bespoke card renderers (e.g.
 * search) read "no results" from a result that was never parsed, showing an empty
 * card instead of falling back to the raw-text preview (#93).
 */
internal fun parseToolOutputContent(tool: UIMessagePart.Tool): JsonElement? {
    if (!tool.isExecuted) return null
    return runCatching {
        JsonInstant.parseToJsonElement(
            tool.output.filterIsInstance<UIMessagePart.Text>().joinToString("\n") { it.text }
        )
    }.getOrNull()
}

@Composable
fun ChainOfThoughtScope.ChatMessageToolStep(
    tool: UIMessagePart.Tool,
    loading: Boolean = false,
    // Whether a generation is running anywhere in this conversation, independent of
    // `loading` (which is already narrowed to false for an executed tool and can't
    // answer that question - see the rerun-button gate below).
    generationActive: Boolean = loading,
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String, scope: com.clma.app.service.ChatService.ApprovalScope, toolName: String) -> Unit)? = null,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)? = null,
    onRerunTool: (suspend (toolCallId: String) -> com.clma.app.service.ChatService.RerunToolResult)? = null,
    // workspace_shell：后面的思考或正文已经开始。null 表示用户还没手动拨过展开状态。
    collapseInlineOutput: Boolean = false,
) {
    // ask_user / request_secret 是正文级卡片。正常路径由 MessagePartsBlock 直接画；
    // 这里留一层兜底，避免漏进思考链时表单消失。
    if (tool.isInteractiveInputTool()) {
        InteractiveToolCard(
            tool = tool,
            loading = loading,
            onToolApproval = onToolApproval,
            onToolAnswer = onToolAnswer,
        )
        return
    }

    val renderer = remember(tool.toolName) { ToolUIRegistry.resolve(tool.toolName) }
    val context = remember(tool, loading) {
        ToolUIContext(
            tool = tool,
            arguments = tool.inputAsJson(),
            content = parseToolOutputContent(tool),
            loading = loading,
        )
    }

    var showResult by remember { mutableStateOf(false) }
    // 用户点过展开/收起之后以用户的为准；否则 shell 跟着 collapseInlineOutput 走，
    // 其它工具保持旧行为（默认展开）。历史消息第一次组合时后面已经有正文，直接以收起开始，
    // 不会先闪开再合上。正在生成时这一步先以展开进入组合，等后面的 part 出现才收，
    // 父卡片的 animateContentSize 把收起播出来。
    // 胶囊样式反过来：内联摘要默认收起，审批中 / 已拒绝 / 图片 / WebView 需要看见，强制展开。
    var userExpanded by remember { mutableStateOf<Boolean?>(null) }
    val isPending = tool.isPending && !com.clma.app.connectors.RetiredGitHubConnector.isTool(tool.toolName)
    val isDenied = tool.approvalState is ToolApprovalState.Denied
    val images = tool.output.filterIsInstance<UIMessagePart.Image>()
    val documents = if (tool.toolName == com.clma.app.data.ai.tools.local.BOT_VOICE_NOTE_TOOL) {
        emptyList()
    } else {
        tool.output.filterIsInstance<UIMessagePart.Document>()
    }
    // Text parts nested in tool.output (e.g. run_js's webview payload) that carry
    // rikkahub.webview metadata never reach the top-level Text rendering branch in
    // ChatMessage.kt, since tool output is always folded into this step. Surface them
    // here so skill webview cards (virtual-piano, interactive-map, text-spinner, …) render.
    val webviewParts = tool.output.filterIsInstance<UIMessagePart.Text>()
        .filter { it.hasSkillWebviewMeta() }
    val toolCallStyle = LocalToolCallStyle.current
    val capsule = toolCallStyle == ToolCallStyle.CAPSULE
    val xSources = remember(tool.toolName, context.content) { botXSources(tool.toolName, context.content) }
    val capsuleForceOpen = isPending || isDenied || images.isNotEmpty() || documents.isNotEmpty() || webviewParts.isNotEmpty() || xSources.isNotEmpty()
    val expanded = userExpanded ?: when {
        capsule && capsuleForceOpen -> true
        capsule -> false
        else -> !collapseInlineOutput
    }

    // Summary detection is delegated to the registered renderer; image output, webview
    // cards, and denial reasons are common to all tools.
    val hasExtraContent = renderer.hasSummary(context) || isDenied || images.isNotEmpty() || documents.isNotEmpty() || webviewParts.isNotEmpty() || xSources.isNotEmpty()

    ControlledChainOfThoughtStep(
        expanded = expanded,
        onExpandedChange = { userExpanded = it },
        icon = {
            if (loading) {
                DotLoading(
                    size = if (capsule) 12.dp else 10.dp
                )
            } else {
                Icon(
                    imageVector = toolCallStyle.stepIcon(tool.toolName, renderer.icon(context)),
                    contentDescription = null,
                    modifier = Modifier.size(if (capsule) CapsuleToolIconSize else 16.dp),
                    tint = if (capsule) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        LocalContentColor.current.copy(alpha = 0.7f)
                    }
                )
            }
        },
        label = {
            Text(
                text = toolCallStyle.stepTitle(
                    toolName = tool.toolName,
                    classicTitle = renderer.title(context),
                    arguments = context.arguments,
                ),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (capsule) FontWeight.Medium else null,
                color = if (capsule) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.secondary
                },
                modifier = Modifier.shimmer(isLoading = loading),
                maxLines = if (capsule) 1 else 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        extra = if (isPending && onToolApproval != null) {
            {
                if (LocalBotModeEnabled.current) {
                    // Bot mode: an approval card right in the conversation flow.
                    androidx.compose.material3.Surface(
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f),
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.bot_approval_card_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                            ToolApprovalForm(tool, onToolApproval, botLabels = true)
                        }
                    }
                } else {
                    PendingToolButton(tool)
                }
            }
        } else {
            null
        },
        // Always clickable: upstream now lets the details sheet open before the tool
        // finishes, which also covers the #93 case (a parse failure leaves
        // context.content null even though the tool executed and has raw text worth
        // showing in the preview sheet).
        onClick = { showResult = true },
        content = if (hasExtraContent) {
            {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    renderer.Summary(context)
                    BotXSourceCards(xSources)
                    webviewParts.forEach { webviewPart ->
                        SkillWebviewCardOrNull(part = webviewPart)
                    }
                    if (images.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.wrapContentWidth(),
                        ) {
                            items(images, key = { it.url }) { image ->
                                ToolResultImage(
                                    url = image.url,
                                    modifier = Modifier
                                        .height(64.dp)
                                        .wrapContentWidth(),
                                )
                            }
                        }
                    }
                    if (documents.isNotEmpty()) {
                        val hostContext = androidx.compose.ui.platform.LocalContext.current
                        val toastHost = LocalToaster.current
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            documents.forEach { doc ->
                                Surface(
                                    tonalElevation = 2.dp,
                                    onClick = {
                                        com.clma.app.utils.FileOpenUtil.openUri(
                                            hostContext, android.net.Uri.parse(doc.url), doc.mime,
                                        ).onFailure {
                                            toastHost.show(
                                                message = hostContext.getString(com.clma.app.R.string.attachment_open_failed),
                                                type = ToastType.Error,
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                ) {
                                    ProvideTextStyle(MaterialTheme.typography.labelSmall) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(
                                                imageVector = HugeIcons.File02,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = doc.fileName,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.widthIn(max = 200.dp),
                                            )
                                            TextButton(onClick = {
                                                com.clma.app.utils.FileOpenUtil.shareUri(
                                                    hostContext, android.net.Uri.parse(doc.url), doc.mime,
                                                ).onFailure {
                                                    toastHost.show(
                                                        message = hostContext.getString(R.string.setting_page_no_share_app),
                                                        type = ToastType.Error,
                                                    )
                                                }
                                            }) {
                                                Text(stringResource(R.string.export_share))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (isDenied) {
                        val reason = (tool.approvalState as ToolApprovalState.Denied).reason
                        Text(
                            text = stringResource(R.string.chat_message_tool_denied) +
                                if (reason.isNotBlank()) ": $reason" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        } else {
            null
        },
    )


    if (showResult) {
        ModalBottomSheet(
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
            ),
            onDismissRequest = { showResult = false },
            content = {
                Column {
                    renderer.Preview(
                        context = context,
                        onDismissRequest = { showResult = false },
                    )
                    // Only offer a re-run once the first attempt has produced output, and
                    // never while a generation is in flight for this message - rerunTool
                    // itself refuses that case, but hiding the button keeps a click from
                    // spinning up just to be told no.
                    if (tool.isExecuted && !generationActive && onRerunTool != null) {
                        val rerunScope = rememberCoroutineScope()
                        val toaster = LocalToaster.current
                        // "context" in this scope is the ToolUIContext passed to renderer.Preview
                        // above, not an android Context - resolve the failure toast's android
                        // Context separately.
                        val androidContext = androidx.compose.ui.platform.LocalContext.current
                        var rerunInFlight by remember(tool.toolCallId) { mutableStateOf(false) }
                        // The sonner toast host lives in the activity window, below the sheet's
                        // own dialog window, so a toast fired while this sheet is open is never
                        // seen. Surface the failure in-sheet too (toast still fires for the
                        // moment right after dismissal).
                        var rerunError by remember(tool.toolCallId) { mutableStateOf<String?>(null) }
                        // navigationBarsPadding on this wrapper (not just the button) keeps the
                        // whole action row - button and error text - out of the gesture-nav inset
                        // band on edge-to-edge devices; without it the row rendered flush against
                        // the bottom edge and taps landing there never reached the button.
                        Column(modifier = Modifier.navigationBarsPadding()) {
                            rerunError?.let { message ->
                                Text(
                                    text = message,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(
                                    onClick = {
                                        if (rerunInFlight) return@TextButton
                                        rerunInFlight = true
                                        rerunError = null
                                        rerunScope.launch {
                                            val result = onRerunTool(tool.toolCallId)
                                            rerunInFlight = false
                                            if (result is com.clma.app.service.ChatService.RerunToolResult.Failure) {
                                                val message = androidContext.getString(
                                                    R.string.chat_message_tool_rerun_failed,
                                                    result.message,
                                                )
                                                rerunError = message
                                                toaster.show(
                                                    message = message,
                                                    type = ToastType.Error,
                                                )
                                            }
                                        }
                                    },
                                    enabled = !rerunInFlight,
                                ) {
                                    if (rerunInFlight) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = HugeIcons.Refresh03,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Text(
                                        text = stringResource(R.string.chat_message_tool_rerun),
                                        modifier = Modifier.padding(start = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun AskUserOptionChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .semantics { selected = isSelected }
            .clickable(role = Role.Checkbox, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        },
        contentColor = if (isSelected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            },
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (isSelected) {
                Icon(
                    imageVector = HugeIcons.Tick01,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskUserToolCard(
    tool: UIMessagePart.Tool,
    loading: Boolean,
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String, scope: com.clma.app.service.ChatService.ApprovalScope, toolName: String) -> Unit)?,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)?,
) {
    val isPending = tool.isPending
    val isAnswered = tool.approvalState is ToolApprovalState.Answered
    val isDenied = tool.approvalState is ToolApprovalState.Denied
    val questions = remember(tool.input) { parseAskUserQuestions(tool.inputAsJson()) }
    val drafts = LocalAskUserDrafts.current ?: remember(tool.toolCallId) {
        mutableStateMapOf<String, AskUserDraft>()
    }
    val draft = drafts[tool.toolCallId] ?: AskUserDraft()
    val answers = draft.answers
    val multiAnswers = draft.multiAnswers
    fun updateDraft(update: (AskUserDraft) -> AskUserDraft) {
        val latest = drafts[tool.toolCallId] ?: AskUserDraft()
        drafts[tool.toolCallId] = update(latest)
    }
    var inFlight by remember(tool.toolCallId) { mutableStateOf(false) }

    if (isDenied) {
        InteractiveSettledRow(
            icon = HugeIcons.Cancel01,
            text = stringResource(R.string.chat_interactive_card_cancelled),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    if (isAnswered) {
        AskUserAnsweredCard(tool)
        return
    }

    val title = when {
        questions.size > 1 -> stringResource(R.string.chat_message_tool_ask_questions, questions.size)
        questions.size == 1 -> questions.first().question.ifBlank {
            stringResource(R.string.chat_interactive_card_ask_title)
        }
        else -> stringResource(R.string.chat_interactive_card_ask_title)
    }
    val showForm = isPending && onToolAnswer != null

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        tonalElevation = 1.dp,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
        ) {
            // Top-aligned, not centred: a single question is this title, and centring
            // parks the question-mark icon beside the second line. No line cap either -
            // maxLines = 3 only moved the cut and still ended in an ellipsis.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                if (loading && questions.isEmpty()) {
                    DotLoading(
                        modifier = Modifier.padding(top = 2.dp),
                        size = 12.dp,
                    )
                } else {
                    Icon(
                        imageVector = HugeIcons.BubbleChatQuestion,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                SelectionContainer(
                    modifier = Modifier.padding(start = 6.dp).weight(1f),
                ) {
                    MarkdownBlock(
                        content = title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier.shimmer(isLoading = loading && questions.isEmpty()),
                    )
                }
            }

            questions.forEach { q ->
                val repeatQuestion = questions.size > 1 && q.question.isNotBlank()
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (repeatQuestion) {
                        SelectionContainer {
                            MarkdownBlock(
                                content = q.question,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                            )
                        }
                    }
                    if (showForm) {
                        if (q.options.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                q.options.forEach { option ->
                                    val selectedOptions = multiAnswers[q.id] ?: emptySet()
                                    val isSelected = if (q.selectionType == "multi") {
                                        option in selectedOptions
                                    } else {
                                        answers[q.id] == option
                                    }
                                    AskUserOptionChip(
                                        label = option,
                                        isSelected = isSelected,
                                        onClick = {
                                            updateDraft { current ->
                                                if (q.selectionType == "multi") {
                                                    val choices = current.multiAnswers[q.id].orEmpty()
                                                    val revised = if (option in choices) choices - option else choices + option
                                                    current.copy(multiAnswers = current.multiAnswers + (q.id to revised))
                                                } else {
                                                    current.copy(answers = current.answers + (q.id to option))
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = answers[q.id] ?: "",
                            onValueChange = { value ->
                                updateDraft { it.copy(answers = it.answers + (q.id to value)) }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = MaterialTheme.typography.bodySmall,
                            singleLine = false,
                            minLines = 1,
                            maxLines = 3,
                        )
                    }
                }
            }

            if (showForm) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onToolApproval != null) {
                        DialogSecondaryButton(
                            onClick = {
                                if (inFlight) return@DialogSecondaryButton
                                inFlight = true
                                onToolApproval(
                                    tool.toolCallId,
                                    false,
                                    INTERACTIVE_CANCEL_REASON,
                                    com.clma.app.service.ChatService.ApprovalScope.Once,
                                    tool.toolName,
                                )
                            },
                            enabled = !inFlight,
                        ) {
                            Text(stringResource(R.string.chat_interactive_card_cancel))
                        }
                    }
                    DialogPrimaryButton(
                        onClick = {
                            if (inFlight) return@DialogPrimaryButton
                            inFlight = true
                            val answerPayload = buildJsonObject {
                                put("answers", buildJsonObject {
                                    questions.forEach { q ->
                                        when (q.selectionType) {
                                            "multi" -> put(q.id, JsonPrimitive(
                                                (multiAnswers[q.id].orEmpty().toList() +
                                                    listOfNotNull(answers[q.id]?.takeIf { it.isNotBlank() }))
                                                    .joinToString(", ")
                                            ))
                                            else -> put(q.id, JsonPrimitive(answers[q.id] ?: ""))
                                        }
                                    }
                                })
                            }
                            onToolAnswer(tool.toolCallId, answerPayload.toString())
                        },
                        enabled = !inFlight && questions.isNotEmpty() && questions.all { q ->
                            when (q.selectionType) {
                                "multi" -> !multiAnswers[q.id].isNullOrEmpty() || !answers[q.id].isNullOrBlank()
                                else -> !answers[q.id].isNullOrBlank()
                            }
                        },
                    ) {
                        Icon(
                            imageVector = HugeIcons.Tick01,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.chat_message_tool_submit),
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.chat_interactive_card_waiting),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AskUserAnsweredCard(tool: UIMessagePart.Tool) {
    val details = askUserAnsweredDetails(tool)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = HugeIcons.Tick01,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.chat_interactive_card_answered_plain),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            // Select across the original question and its submitted answer, not the status badge.
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    details.forEach { detail ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (detail.question.isNotBlank()) {
                                MarkdownBlock(
                                    content = detail.question,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                    ),
                                )
                            }
                            if (detail.answer.isNotBlank()) {
                                Text(
                                    text = stringResource(R.string.chat_interactive_card_answered, detail.answer),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal data class AskUserQuestion(
    val id: String,
    val question: String,
    val options: List<String>,
    val selectionType: String = "text", // "text" | "single" | "multi"
)

internal fun parseAskUserQuestions(arguments: kotlinx.serialization.json.JsonElement): List<AskUserQuestion> =
    runCatching {
        arguments.jsonObject["questions"]?.jsonArray?.map { q ->
            val obj = q.jsonObject
            AskUserQuestion(
                id = obj["id"]?.jsonPrimitive?.contentOrNull ?: "",
                question = obj["question"]?.jsonPrimitive?.contentOrNull ?: "",
                options = obj["options"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList(),
                selectionType = obj["selection_type"]?.jsonPrimitive?.contentOrNull ?: "text",
            )
        } ?: emptyList()
    }.getOrElse { emptyList() }

private fun askUserAnswerSummary(tool: UIMessagePart.Tool, questions: List<AskUserQuestion>): String {
    val answered = tool.approvalState as? ToolApprovalState.Answered ?: return ""
    val answers = runCatching {
        JsonInstant.parseToJsonElement(answered.answer)
            .jsonObject["answers"]
            ?.jsonObject
    }.getOrNull()
    val parts = if (answers != null && questions.isNotEmpty()) {
        questions.mapNotNull { q ->
            answers[q.id]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        }
    } else {
        emptyList()
    }
    if (parts.isNotEmpty()) return parts.joinToString(" · ").replace('\n', ' ').trim()
    val raw = answered.answer.trim()
    if (raw.startsWith("{") || raw.startsWith("[")) return ""
    return raw.replace('\n', ' ')
}

internal data class AskUserAnsweredDetail(val question: String, val answer: String)

/** Preserve each asked question in chat history together with the answer the user gave. */
internal fun askUserAnsweredDetails(tool: UIMessagePart.Tool): List<AskUserAnsweredDetail> {
    val answered = tool.approvalState as? ToolApprovalState.Answered ?: return emptyList()
    val questions = parseAskUserQuestions(tool.inputAsJson())
    val answers = runCatching {
        JsonInstant.parseToJsonElement(answered.answer).jsonObject["answers"]?.jsonObject
    }.getOrNull()
    val details = questions.mapNotNull { question ->
        val questionText = question.question.trim().ifBlank { return@mapNotNull null }
        val answer = answers?.get(question.id)
            ?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
            ?.replace('\n', ' ')
            ?.trim()
            .orEmpty()
        AskUserAnsweredDetail(questionText, answer)
    }
    if (details.isEmpty()) {
        val fallback = askUserAnswerSummary(tool, questions).takeIf { it.isNotBlank() }
            ?: return emptyList()
        return listOf(AskUserAnsweredDetail("", fallback))
    }
    if (details.none { it.answer.isNotBlank() }) {
        val fallback = askUserAnswerSummary(tool, questions).takeIf { it.isNotBlank() }
            ?: return details
        if (details.size == 1) return listOf(details[0].copy(answer = fallback))
        return details + AskUserAnsweredDetail("", fallback)
    }
    return details
}

/**
 * Secure input card for request_secret.
 *
 * Body-level card, not a chain-of-thought step. The plaintext is written straight into
 * [AgentSecretsStore] and never appears in [ToolApprovalState.Answered] / chat history /
 * the LLM cloud. Only `{stored,name,kind}` is returned as the tool answer.
 * Cancel reuses the deny path and does not ask for a reason.
 */
@Composable
private fun RequestSecretToolCard(
    tool: UIMessagePart.Tool,
    loading: Boolean,
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String, scope: com.clma.app.service.ChatService.ApprovalScope, toolName: String) -> Unit)?,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)?,
) {
    val isPending = tool.isPending
    val isAnswered = tool.approvalState is ToolApprovalState.Answered
    val isDenied = tool.approvalState is ToolApprovalState.Denied
    val arguments = tool.inputAsJson().jsonObject
    val name = arguments["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
    val prompt = arguments["prompt"]?.jsonPrimitive?.contentOrNull
        ?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.chat_message_tool_request_secret_default_prompt, name.ifBlank { "…" })

    if (isDenied) {
        InteractiveSettledRow(
            icon = HugeIcons.Cancel01,
            text = stringResource(R.string.chat_interactive_card_cancelled),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    if (isAnswered) {
        val storedName = runCatching {
            JsonInstant.parseToJsonElement((tool.approvalState as ToolApprovalState.Answered).answer)
                .jsonObject["name"]?.jsonPrimitive?.contentOrNull
        }.getOrNull() ?: name
        InteractiveSettledRow(
            icon = HugeIcons.Tick01,
            text = stringResource(R.string.chat_message_tool_request_secret_stored, storedName.ifBlank { name }),
            tint = MaterialTheme.colorScheme.primary,
        )
        return
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        tonalElevation = 1.dp,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                if (loading) {
                    DotLoading(
                        modifier = Modifier.padding(top = 2.dp),
                        size = 12.dp,
                    )
                } else {
                    Icon(
                        imageVector = HugeIcons.Lock,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                MarkdownBlock(
                    content = stringResource(R.string.chat_message_tool_request_secret_title),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .weight(1f)
                        .shimmer(isLoading = loading),
                )
            }
            MarkdownBlock(
                content = prompt,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
            )
            if (isPending && onToolAnswer != null) {
                RequestSecretForm(
                    tool = tool,
                    name = name,
                    kind = arguments["kind"]?.jsonPrimitive?.contentOrNull ?: "password",
                    onToolApproval = onToolApproval,
                    onToolAnswer = onToolAnswer,
                )
            } else {
                Text(
                    text = stringResource(R.string.chat_interactive_card_waiting),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun RequestSecretForm(
    tool: UIMessagePart.Tool,
    name: String,
    kind: String,
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String, scope: com.clma.app.service.ChatService.ApprovalScope, toolName: String) -> Unit)?,
    onToolAnswer: (toolCallId: String, answer: String) -> Unit,
) {
    val secretsStore: AgentSecretsStore = koinInject()
    val isPrivateKey = kind == "private_key"
    var value by remember(tool.toolCallId) { mutableStateOf("") }
    var confirm by remember(tool.toolCallId) { mutableStateOf("") }
    var showPlain by remember(tool.toolCallId) { mutableStateOf(false) }
    var errorText by remember(tool.toolCallId) { mutableStateOf<String?>(null) }
    var inFlight by remember(tool.toolCallId) { mutableStateOf(false) }
    val nameValid = remember(name) {
        name.isNotBlank() && Regex("""[A-Za-z0-9_]{1,64}""").matches(name)
    }
    val existsAlready = remember(tool.toolCallId, name) {
        nameValid && secretsStore.has(name)
    }

    Text(
        text = stringResource(R.string.chat_message_tool_request_secret_name_label, name.ifBlank { "—" }) +
            if (existsAlready) {
                " · " + stringResource(R.string.chat_message_tool_request_secret_overwrite)
            } else {
                ""
            },
        style = MaterialTheme.typography.labelSmall,
        color = if (existsAlready) {
            MaterialTheme.colorScheme.tertiary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    )
    Text(
        text = stringResource(R.string.chat_message_tool_request_secret_hint),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        value = value,
        onValueChange = {
            value = it
            errorText = null
        },
        modifier = Modifier.fillMaxWidth(),
        textStyle = MaterialTheme.typography.bodySmall,
        singleLine = !isPrivateKey,
        minLines = if (isPrivateKey) 4 else 1,
        maxLines = if (isPrivateKey) 12 else 1,
        visualTransformation = if (showPlain || isPrivateKey) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        label = {
            Text(stringResource(R.string.chat_message_tool_request_secret_value_label))
        },
    )
    if (!isPrivateKey) {
        OutlinedTextField(
            value = confirm,
            onValueChange = {
                confirm = it
                errorText = null
            },
            modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.bodySmall,
            singleLine = true,
            visualTransformation = if (showPlain) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            label = {
                Text(stringResource(R.string.chat_message_tool_request_secret_confirm_label))
            },
        )
    }
    TextButton(onClick = { showPlain = !showPlain }) {
        Text(
            text = stringResource(
                if (showPlain) {
                    R.string.chat_message_tool_request_secret_hide
                } else {
                    R.string.chat_message_tool_request_secret_show
                },
            ),
        )
    }
    errorText?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onToolApproval != null) {
            DialogSecondaryButton(
                onClick = {
                    if (inFlight) return@DialogSecondaryButton
                    inFlight = true
                    value = ""
                    confirm = ""
                    onToolApproval(
                        tool.toolCallId,
                        false,
                        INTERACTIVE_CANCEL_REASON,
                        com.clma.app.service.ChatService.ApprovalScope.Once,
                        tool.toolName,
                    )
                },
                enabled = !inFlight,
            ) {
                Text(stringResource(R.string.chat_interactive_card_cancel))
            }
        }
        DialogPrimaryButton(
            onClick = {
                if (inFlight) return@DialogPrimaryButton
                when {
                    !nameValid -> errorText = "Invalid vault name"
                    value.isEmpty() -> errorText = "Value required"
                    !isPrivateKey && value != confirm -> errorText = "Values do not match"
                    else -> {
                        inFlight = true
                        val ok = secretsStore.set(name, value)
                        value = ""
                        confirm = ""
                        if (!ok) {
                            inFlight = false
                            errorText = "Failed to store secret"
                            return@DialogPrimaryButton
                        }
                        val answerPayload = buildJsonObject {
                            put("stored", true)
                            put("name", name)
                            put("kind", kind)
                        }
                        onToolAnswer(tool.toolCallId, answerPayload.toString())
                    }
                }
            },
            enabled = !inFlight && nameValid && value.isNotEmpty() && (isPrivateKey || confirm.isNotEmpty()),
        ) {
            Icon(
                imageVector = HugeIcons.Tick01,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(R.string.chat_message_tool_request_secret_store),
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

@Composable
private fun InteractiveSettledRow(
    icon: ImageVector,
    text: String,
    tint: Color,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = tint,
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ToolDenyReasonDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var reason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.chat_message_tool_deny_dialog_title))
        },
        text = {
            OutlinedTextField(
                value = reason,
                onValueChange = { reason = it },
                label = { Text(stringResource(R.string.chat_message_tool_deny_dialog_hint)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
                minLines = 2,
                maxLines = 4
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(reason) }) {
                Text(stringResource(R.string.chat_message_tool_deny))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        }
    )
}

/** Compact labelled approval button (icon or emoji + text) for the pending tool card. */
@Composable
private fun ApprovalButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    emoji: String? = null,
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        modifier = Modifier.height(30.dp),
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(14.dp))
        } else if (emoji != null) {
            Text(emoji, style = MaterialTheme.typography.labelSmall)
        }
        androidx.compose.foundation.layout.Spacer(Modifier.size(4.dp))
        Text(text = label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ToolApprovalForm(
    tool: UIMessagePart.Tool,
    onToolApproval: (String, Boolean, String, com.clma.app.service.ChatService.ApprovalScope, String) -> Unit,
    /** Bot mode wording: "Just this once" / "Remember for this chat" (same scopes). */
    botLabels: Boolean = false,
) {
    var showDenyDialog by remember(tool.toolCallId) { mutableStateOf(false) }
    // Per-form in-flight flag to debounce double-taps. Without this, two rapid
    // clicks on Approve fire handleToolApproval twice — the second cancel()s
    // the first's resume coroutine mid-flight, wastes the in-flight gen step,
    // and can race the persisted state mutation. Keyed on toolCallId so a
    // recomposition for a different tool doesn't carry the flag.
    var inFlight by remember(tool.toolCallId) { mutableStateOf(false) }
    // Relayed MCP tools: the server's own description (untranslated), looked up
    // from the live tool list; display-only.
    val mcpDescription: String? = if (tool.toolName.startsWith("mcp__")) {
        val mcpManager = koinInject<com.clma.app.data.ai.mcp.McpManager>()
        remember(tool.toolName) {
            runCatching {
                mcpManager.getAllAvailableTools().firstOrNull { (serverId, serverName, mcpTool) ->
                    com.clma.app.data.ai.mcp.buildMcpToolName(serverId, serverName, mcpTool.name) == tool.toolName
                }?.third?.description
            }.getOrNull()
        }
    } else {
        null
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // What is being approved: MCP server tag, description, raw id.
        com.clma.app.data.ai.tools.ToolDisplayNames.mcpParts(tool.toolName)?.let {
            McpServerTag(it.serverName)
        }
        ToolDisplaySupporting(toolName = tool.toolName, mcpDescription = mcpDescription)
        if (com.clma.app.connectors.ConnectorWriteApproval.requiresApproval(tool.toolName)) {
            Text(
                text = stringResource(
                    when (tool.toolName) {
                        com.clma.app.data.botmode.connections.BotConnectionTools.MAIL_SEND -> R.string.bot_mail_send_warning
                        in com.clma.app.data.botmode.BotMainTools.WRITE_TOOL_NAMES -> R.string.bot_main_tool_approval_warning
                        else -> R.string.connector_write_approval_warning
                    },
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
            if (tool.toolName == com.clma.app.data.botmode.connections.BotConnectionTools.MAIL_SEND) {
                BotMailApprovalDetails(tool.inputAsJson())
            } else {
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(
                        text = tool.inputAsJson().toString(),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        if (tool.toolName == com.clma.app.data.botmode.inbox.BOT_FOLLOW_UP_TOOL) {
            val args = tool.inputAsJson() as? kotlinx.serialization.json.JsonObject
            Text(stringResource(
                R.string.bot_inbox_waiting_detail,
                args.getStringContent("person").orEmpty(),
                args.getStringContent("subject").orEmpty(),
            ))
            args.getStringContent("remind_in_minutes")?.toIntOrNull()?.let { minutes ->
                Text(stringResource(R.string.bot_inbox_check_minutes, minutes))
            }
        }
        // schedule_job is the one approval that AUTHORISES future autonomous
        // execution, not just one tool. Surface the consequence here so the
        // user knows what they're approving — every tool the cron prompt
        // invokes will run without prompts. (HARDLINE blocks still apply.)
        if (tool.toolName == "schedule_job") {
            Text(
                text = stringResource(R.string.chat_message_tool_schedule_job_warning),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
            // Surface mode-specific detail so the user sees WHAT will run.
            val jobInput = tool.inputAsJson()
            val mode = jobInput.getStringContent("mode")
            if (mode == "direct") {
                val actions = runCatching {
                    (jobInput as? JsonObject)?.get("actions")
                        ?.jsonArray
                }.getOrNull()
                if (actions != null) {
                    Column {
                        actions.forEachIndexed { i, el ->
                            val obj = el as? JsonObject
                            val toolName = obj?.get("tool")?.jsonPrimitive?.contentOrNull ?: "?"
                            val args = obj?.get("args")?.toString().orEmpty()
                            val truncatedArgs = if (args.length > 120) args.take(120) + "…" else args
                            Text(
                                text = "  ${i + 1}. $toolName $truncatedArgs",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else if (mode == "llm") {
                val prompt = jobInput.getStringContent("prompt").orEmpty()
                if (prompt.isNotEmpty()) {
                    val truncatedPrompt = if (prompt.length > 200) prompt.take(200) + "…" else prompt
                    Text(
                        text = truncatedPrompt,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (tool.toolName == com.clma.app.data.botmode.apps.MOUNT_CHAT_MCP) {
            val input = tool.inputAsJson()
            val name = input.getStringContent("name").orEmpty()
            val url = input.getStringContent("url").orEmpty()
            Text(stringResource(R.string.bot_app_mount_approval), style = MaterialTheme.typography.bodySmall)
            Text("$name\n$url", style = MaterialTheme.typography.bodySmall)
        }
        // MCP control tools: render args via the redacting helper so headers
        // like Authorization / X-Api-Key never appear plainly in the approval
        // card. Generic args display would leak them (audit finding).
        if (tool.toolName.startsWith("mcp_")) {
            val mcpRendered = runCatching {
                (tool.inputAsJson() as? JsonObject)?.let {
                    com.clma.app.data.ai.mcp.control.McpApprovalRenderer
                        .render(tool.toolName, it)
                }
            }.getOrNull()
            if (!mcpRendered.isNullOrBlank()) {
                Text(
                    text = mcpRendered,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // Workflow_* mutators: human-readable approval body ("Create workflow X /
        // When: WiFi connects to HomeWiFi / Do: 1. ssh_exec_saved(host=home) / …").
        // Action arg values whose key is in the secret-redaction list are masked.
        if (com.clma.app.workflow.tools.WorkflowApprovalRenderer.isWorkflowTool(tool.toolName)
            && tool.toolName !in setOf("workflow_list", "workflow_get")) {
            val workflowRendered = runCatching {
                com.clma.app.workflow.tools.WorkflowApprovalRenderer
                    .renderPlain(tool.toolName, tool.input.ifBlank { "{}" })
            }.getOrNull()
            if (!workflowRendered.isNullOrBlank()) {
                Text(
                    text = workflowRendered,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // Keep the classic chat grant and offer a persistent grant on Bot cards.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ApprovalButton(
                label = stringResource(
                    if (botLabels) R.string.bot_approval_once else R.string.chat_message_tool_approve_once,
                ),
                icon = HugeIcons.Tick01,
                enabled = !inFlight,
                onClick = {
                    if (!inFlight) {
                        inFlight = true
                        onToolApproval(
                            tool.toolCallId, true, "",
                            com.clma.app.service.ChatService.ApprovalScope.Once,
                            tool.toolName,
                        )
                    }
                },
            )
            if (!com.clma.app.connectors.ConnectorWriteApproval.requiresApproval(tool.toolName) &&
                (!botLabels || tool.canGrantForBot())
            ) {
                ApprovalButton(
                    label = stringResource(
                        if (botLabels) R.string.bot_settings_allow_for_bot else R.string.chat_message_tool_allow_chat,
                    ),
                    emoji = "💬",
                    enabled = !inFlight,
                    onClick = {
                        if (!inFlight) {
                            // A refused save leaves this card pending and available for another choice.
                            if (!botLabels) inFlight = true
                            onToolApproval(
                                tool.toolCallId, true, "",
                                if (botLabels) com.clma.app.service.ChatService.ApprovalScope.BotScope
                                else com.clma.app.service.ChatService.ApprovalScope.ChatScope,
                                tool.toolName,
                            )
                        }
                    },
                )
            }
            ApprovalButton(
                label = stringResource(R.string.chat_message_tool_deny),
                icon = HugeIcons.Cancel01,
                enabled = !inFlight,
                onClick = { if (!inFlight) showDenyDialog = true },
            )
        }
    }
    if (showDenyDialog) {
        ToolDenyReasonDialog(
            onDismiss = { showDenyDialog = false },
            onConfirm = { reason ->
                showDenyDialog = false
                inFlight = true
                onToolApproval(
                    tool.toolCallId, false, reason,
                    com.clma.app.service.ChatService.ApprovalScope.Once,
                    tool.toolName,
                )
            }
        )
    }
}

private val LocalPendingToolDialog = staticCompositionLocalOf<((String) -> Unit)?> { null }

private data class AskUserDraft(
    val answers: Map<String, String> = emptyMap(),
    val multiAnswers: Map<String, Set<String>> = emptyMap(),
)

private val LocalAskUserDrafts =
    staticCompositionLocalOf<MutableMap<String, AskUserDraft>?> { null }

@Composable
private fun PendingToolButton(tool: UIMessagePart.Tool) {
    val open = LocalPendingToolDialog.current
    TextButton(onClick = { open?.invoke(tool.toolCallId) }, enabled = open != null) {
        Text(stringResource(
            if (tool.isInteractiveInputTool()) R.string.chat_interactive_card_waiting
            else R.string.chat_interaction_approval,
        ))
    }
}

/** Outside the lazy list: an offscreen approval must still be presented. */
@Composable
fun ToolInteractionDialogHost(
    conversation: com.clma.app.data.model.Conversation,
    onToolApproval: ((String, Boolean, String, com.clma.app.service.ChatService.ApprovalScope, String) -> Unit)?,
    onToolAnswer: ((String, String) -> Unit)?,
    botModeEnabled: Boolean = false,
    isBotConversation: Boolean = false,
    reminderBottomPadding: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    val pending = PendingToolInteractions.pendingTools(conversation.currentMessages).filter {
        if (com.clma.app.data.botmode.BotConfirmedChatTools.contains(it.toolName)) false
        else if (it.isInteractiveInputTool()) onToolAnswer != null else onToolApproval != null
    }
    // Dialogs can leave composition when parked. Keep ordinary answer drafts above
    // the dialog, scoped to this conversation. Don't write them into the state Bundle
    // or touch the separate request_secret form.
    val answerDrafts = remember(conversation.id) { mutableStateMapOf<String, AskUserDraft>() }
    val pendingQuestionIds = pending.filter { it.toolName == ToolApprovalPolicy.ASK_USER_TOOL_NAME }
        .map { it.toolCallId }.toSet()
    LaunchedEffect(conversation.id, pendingQuestionIds) {
        answerDrafts.keys.toList().filterNot { it in pendingQuestionIds }.forEach { answerDrafts.remove(it) }
    }
    // Closing is not denying. Save only opaque call IDs, never request or response text.
    var deferred by rememberSaveable(conversation.id.toString()) { mutableStateOf(arrayListOf<String>()) }
    var requested by remember(conversation.id) { mutableStateOf<String?>(null) }
    fun reopen(id: String) {
        deferred = ArrayList(deferred.filterNot { it == id })
        requested = id
    }
    val active = pending.firstOrNull { it.toolCallId == requested }
        ?: pending.firstOrNull { it.toolCallId !in deferred }
    val parked = pending.firstOrNull { it.toolCallId in deferred }
    CompositionLocalProvider(
        LocalPendingToolDialog provides if (botModeEnabled) null else ::reopen,
        LocalAskUserDrafts provides answerDrafts,
        LocalBotModeEnabled provides botModeEnabled,
        LocalBotToolConversation provides conversation.id.takeIf { isBotConversation },
    ) {
        Box(Modifier.fillMaxSize()) {
            content()
            if (!botModeEnabled && active == null && parked != null) {
                PendingInteractionReminder(
                    needsInput = parked.isInteractiveInputTool(),
                    onOpen = { reopen(parked.toolCallId) },
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .padding(start = 16.dp, end = 16.dp, bottom = reminderBottomPadding)
                        .widthIn(max = 480.dp),
                )
            }
        }
    }
    if (!botModeEnabled && active != null) key(conversation.id, active.toolCallId) {
        val close = {
            deferred = ArrayList(pending.map { it.toolCallId }.filter {
                it == active.toolCallId || it in deferred
            })
            requested = null
        }
        Dialog(
            onDismissRequest = close,
            properties = DialogProperties(
                securePolicy = if (active.toolName == ToolApprovalPolicy.REQUEST_SECRET_TOOL_NAME) {
                    SecureFlagPolicy.SecureOn
                } else SecureFlagPolicy.Inherit,
                usePlatformDefaultWidth = false,
            ),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                shape = RoundedCornerShape(28.dp),
                color = MiuixTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 8.dp,
            ) {
                Column(Modifier.fillMaxWidth().heightIn(min = 360.dp, max = 720.dp)
                    .verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        stringResource(if (active.isInteractiveInputTool()) {
                            R.string.chat_interactive_card_waiting
                        } else R.string.chat_interaction_approval),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (active.isInteractiveInputTool()) {
                        // Do not let the compact-row provider replace the actual form.
                        CompositionLocalProvider(
                            LocalPendingToolDialog provides null,
                            LocalAskUserDrafts provides answerDrafts,
                        ) {
                            InteractiveToolCard(active, onToolApproval = onToolApproval, onToolAnswer = onToolAnswer)
                        }
                    } else if (onToolApproval != null) {
                        ToolApprovalForm(active, onToolApproval)
                    }
                    DialogSecondaryButton(onClick = close, modifier = Modifier.align(Alignment.End)) {
                        Text(stringResource(R.string.chat_interaction_later))
                    }
                }
            }
        }
    }
}


/** Outside the timeline so scrolling can't hide the only way back. */
@Composable
private fun PendingInteractionReminder(
    needsInput: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Surface(
        onClick = onOpen,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = .55f)),
        shadowElevation = 3.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(HugeIcons.BubbleChatQuestion, contentDescription = null,
                modifier = Modifier.size(20.dp), tint = colors.primary)
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(if (needsInput) R.string.chat_interactive_card_waiting
                        else R.string.chat_interaction_approval),
                    color = colors.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    stringResource(R.string.chat_pending_interaction_queue),
                    color = colors.onSurface.copy(alpha = .74f),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(stringResource(R.string.chat_pending_interaction_open), color = colors.primary,
                style = MaterialTheme.typography.labelLarge)
        }
    }
}
