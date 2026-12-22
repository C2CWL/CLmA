package com.clma.app.ui.pages.chat

import com.clma.app.utils.userMessage
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Book02
import me.rerere.hugeicons.stroke.Book04
import me.rerere.hugeicons.stroke.Code
import me.rerere.hugeicons.stroke.File02
import me.rerere.hugeicons.stroke.GlobalSearch
import me.rerere.hugeicons.stroke.Image02
import me.rerere.hugeicons.stroke.Search01
import me.rerere.hugeicons.stroke.Wrench01
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.navigation3.runtime.NavKey
import com.clma.app.Screen
import com.clma.app.ui.context.Navigator
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import com.dokar.sonner.ToastType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.ai.ui.isEmptyUIMessage
import com.clma.ai.util.encodeBase64
import com.clma.common.android.appTempFolder
import com.clma.app.R
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.ToolCallStyle
import com.clma.app.data.datastore.findModelById
import com.clma.app.data.model.Conversation
import com.clma.app.ui.components.message.MessagePartBlock
import com.clma.app.ui.components.message.InteractiveToolCard
import com.clma.app.ui.components.message.ThinkingStep
import com.clma.app.ui.components.message.ChatMessageNarrationStep
import com.clma.app.ui.components.message.ChatMessageServerToolStep
import com.clma.app.ui.components.message.groupMessageParts
import com.clma.app.ui.components.message.CapsuleToolIconSize
import com.clma.app.ui.components.message.stepIcon
import com.clma.app.ui.components.message.stepTitle
import com.clma.app.ui.components.richtext.MarkdownBlock
import com.clma.app.ui.components.ui.AutoAIIcon
import com.clma.app.ui.components.ui.BitmapComposer
import com.clma.app.ui.components.ui.ChainOfThought
import com.clma.app.ui.components.ui.ChainOfThoughtScope
import com.clma.app.ui.components.ui.LocalToolCallStyle
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.context.LocalSettings
import com.dokar.sonner.rememberToasterState
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.theme.RikkahubTheme
import com.clma.app.utils.exportImage
import com.clma.app.utils.getActivity
import com.clma.app.utils.JsonInstantPretty
import com.clma.app.utils.jsonPrimitiveOrNull
import com.clma.app.utils.toLocalString
import java.io.FileOutputStream
import java.time.LocalDateTime
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit

@Composable
fun ChatExportSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    conversation: Conversation,
    selectedMessages: List<UIMessage>
) {
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val settings = LocalSettings.current
    var imageExportOptions by remember { mutableStateOf(ImageExportOptions()) }

    if (visible) {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 32.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(text = stringResource(id = R.string.chat_page_export_format))

                val markdownSuccessMessage =
                    stringResource(id = R.string.chat_page_export_success, "Markdown")
                val plainTextSuccessMessage =
                    stringResource(id = R.string.chat_page_export_success, "TXT")
                val exportFailedMessage = stringResource(id = R.string.chat_page_export_failed)
                OutlinedCard(
                    onClick = {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                exportToMarkdown(context, conversation, selectedMessages)
                            }
                            toaster.show(
                                if (ok) markdownSuccessMessage else exportFailedMessage,
                                type = if (ok) ToastType.Success else ToastType.Error
                            )
                        }
                        onDismissRequest()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ListItem(
                        headlineContent = {
                            Text(stringResource(id = R.string.chat_page_export_markdown))
                        },
                        supportingContent = {
                            Text(stringResource(id = R.string.chat_page_export_markdown_desc))
                        },
                        leadingContent = {
                            Icon(HugeIcons.File02, contentDescription = null)
                        }
                    )
                }

                OutlinedCard(
                    onClick = {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                exportToPlainText(context, conversation, selectedMessages)
                            }
                            toaster.show(
                                if (ok) plainTextSuccessMessage else exportFailedMessage,
                                type = if (ok) ToastType.Success else ToastType.Error
                            )
                        }
                        onDismissRequest()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ListItem(
                        headlineContent = {
                            Text(stringResource(id = R.string.chat_page_export_plain_text))
                        },
                        supportingContent = {
                            Text(stringResource(id = R.string.chat_page_export_plain_text_desc))
                        },
                        leadingContent = {
                            Icon(HugeIcons.File02, contentDescription = null)
                        }
                    )
                }

                val jsonSuccessMessage =
                    stringResource(id = R.string.chat_page_export_success, "JSON")
                OutlinedCard(
                    onClick = {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                exportToJson(context, conversation, selectedMessages)
                            }
                            toaster.show(
                                if (ok) jsonSuccessMessage else exportFailedMessage,
                                type = if (ok) ToastType.Success else ToastType.Error
                            )
                        }
                        onDismissRequest()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ListItem(
                        headlineContent = {
                            Text(stringResource(id = R.string.chat_page_export_json))
                        },
                        supportingContent = {
                            Text(stringResource(id = R.string.chat_page_export_json_desc))
                        },
                        leadingContent = {
                            Icon(HugeIcons.Code, contentDescription = null)
                        }
                    )
                }

                val imageSuccessMessage =
                    stringResource(id = R.string.chat_page_export_success, "Image")
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        ListItem(
                            headlineContent = {
                                Text(stringResource(id = R.string.chat_page_export_image))
                            },
                            supportingContent = {
                                Text(stringResource(id = R.string.chat_page_export_image_desc))
                            },
                            leadingContent = {
                                Icon(HugeIcons.Image02, contentDescription = null)
                            }
                        )

                        HorizontalDivider()

                        ListItem(
                            headlineContent = { Text(stringResource(R.string.chat_page_export_image_expand_reasoning)) },
                            trailingContent = {
                                Switch(
                                    checked = imageExportOptions.expandReasoning,
                                    onCheckedChange = {
                                        imageExportOptions = imageExportOptions.copy(expandReasoning = it)
                                    }
                                )
                            }
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            exportToImage(
                                                context = context,
                                                scope = scope,
                                                density = density,
                                                conversation = conversation,
                                                messages = selectedMessages,
                                                settings = settings,
                                                options = imageExportOptions
                                            )
                                        }.onFailure {
                                            it.printStackTrace()
                                            toaster.show(
                                                message = context.getString(R.string.ui_export_failed, it.userMessage(context)),
                                                type = ToastType.Error
                                            )
                                        }
                                    }
                                    toaster.show(
                                        imageSuccessMessage,
                                        type = ToastType.Success
                                    )
                                    onDismissRequest()
                                }
                            ) {
                                Text(stringResource(R.string.mermaid_export))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 结构化导出的正文：会话元数据 + 选中的消息（含工具调用与结果、推理、附件 url）。
 *
 * 直接复用消息自身的序列化，所以 JSON 里的 `parts` 与本地持久化结构一致；附件只保留已有
 * `url`，data: URL 本身已内联内容，不做额外打包。纯函数，便于单元测试。
 */
internal fun buildJsonExport(
    conversation: Conversation,
    messages: List<UIMessage>,
    exportedAt: String,
): String {
    val payload = buildJsonObject {
        put("schemaVersion", 1)
        put("exportedAt", exportedAt)
        put("conversation", buildJsonObject {
            put("id", conversation.id.toString())
            put("title", conversation.title)
            put("assistantId", conversation.assistantId.toString())
            put("createdAt", conversation.createAt.toString())
            put("updatedAt", conversation.updateAt.toString())
        })
        put("messages", JsonInstantPretty.encodeToJsonElement(ListSerializer(UIMessage.serializer()), messages))
    }
    return JsonInstantPretty.encodeToString(JsonElement.serializer(), payload)
}

private fun exportToJson(
    context: Context,
    conversation: Conversation,
    messages: List<UIMessage>
): Boolean {
    val filename = "chat-export-${LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"))}.json"
    val body = buildJsonExport(conversation, messages, LocalDateTime.now().toLocalString())

    try {
        val file = context.appTempFolder.resolve(filename)
        FileOutputStream(file).use {
            it.write(body.toByteArray())
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        shareFile(context, uri, "application/json")
        return true
    } catch (e: Exception) {
        e.printStackTrace()
    }
    return false
}

private fun exportToMarkdown(
    context: Context,
    conversation: Conversation,
    messages: List<UIMessage>
): Boolean {
    val filename = "chat-export-${LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"))}.md"

    val sb = buildAnnotatedString {
        append("# ${conversation.title}\n\n")
        append("*Exported on ${LocalDateTime.now().toLocalString()}*\n\n")

        messages.forEach { message ->
            val role = if (message.role == MessageRole.USER) "**User**" else "**Assistant**"
            append("$role:\n\n")
            message.parts.forEach { part ->
                when (part) {
                    is UIMessagePart.Text -> {
                        append(part.text)
                        appendLine()
                    }

                    is UIMessagePart.Image -> {
                        append("![Image](${part.encodeBase64().getOrNull()?.base64})")
                        appendLine()
                    }

                    is UIMessagePart.Reasoning -> {
                        part.reasoning.lines()
                            .filter { it.isNotBlank() }
                            .map { "> $it" }
                            .forEach {
                                append(it)
                            }
                        appendLine()
                        appendLine()
                    }

                    is UIMessagePart.Tool -> {
                        append("**Tool**: `${part.toolName}`")
                        appendLine()
                        if (part.toolCallId.isNotBlank()) {
                            append("- Call ID: `${part.toolCallId}`")
                            appendLine()
                        }

                        append("Input:")
                        appendLine()
                        append("```json")
                        appendLine()
                        append(JsonInstantPretty.encodeToString(part.inputAsJson()))
                        appendLine()
                        append("```")
                        appendLine()

                        if (part.output.isNotEmpty()) {
                            append("Output:")
                            appendLine()
                            part.output.forEach { outputPart ->
                                when (outputPart) {
                                    is UIMessagePart.Text -> {
                                        append("```text")
                                        appendLine()
                                        append(outputPart.text)
                                        appendLine()
                                        append("```")
                                        appendLine()
                                    }

                                    is UIMessagePart.Reasoning -> {
                                        outputPart.reasoning.lines()
                                            .filter { it.isNotBlank() }
                                            .forEach {
                                                append("> $it")
                                                appendLine()
                                            }
                                    }

                                    is UIMessagePart.Image -> {
                                        append("![Tool Image](${outputPart.encodeBase64().getOrNull()?.base64})")
                                        appendLine()
                                    }

                                    is UIMessagePart.Document -> {
                                        append("[Document: ${outputPart.fileName}](${outputPart.url})")
                                        appendLine()
                                    }

                                    is UIMessagePart.Video -> {
                                        append("[Video](${outputPart.url})")
                                        appendLine()
                                    }

                                    is UIMessagePart.Audio -> {
                                        append("[Audio](${outputPart.url})")
                                        appendLine()
                                    }

                                    else -> {}
                                }
                            }
                        }
                        appendLine()
                    }

                    else -> {}
                }
            }
            appendLine()
            append("---")
            appendLine()
        }
    }

    return exportToFile(context, filename, sb.toString(), "text/markdown")
}

/**
 * Plain text export: text parts only, one block per message. Tool calls, reasoning and
 * attachments are intentionally dropped so the result stays readable in any editor.
 * Runs from Dispatchers.IO callers; returns false when the file could not be written.
 */
private fun exportToPlainText(
    context: Context,
    conversation: Conversation,
    messages: List<UIMessage>
): Boolean {
    val filename = "chat-export-${
        LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"))
    }.txt"
    val sb = StringBuilder()
    sb.append(conversation.title).append("\n\n")
    sb.append("Exported on ").append(LocalDateTime.now().toLocalString()).append("\n\n")
    messages.forEach { message ->
        val role = if (message.role == MessageRole.USER) "User" else "Assistant"
        sb.append(role).append(":\n\n")
        sb.append(message.toText().trimEnd()).append("\n\n---\n\n")
    }
    return exportToFile(context, filename, sb.toString(), "text/plain")
}

/** Writes the export into the temp folder and hands it to the share sheet. */
private fun exportToFile(
    context: Context,
    filename: String,
    content: String,
    mimeType: String
): Boolean = try {
    val file = context.appTempFolder.resolve(filename).apply {
        if (exists()) delete()
        createNewFile()
    }
    FileOutputStream(file).use { it.write(content.toByteArray()) }
    shareFile(
        context,
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file),
        mimeType
    )
    true
} catch (e: Exception) {
    e.printStackTrace()
    false
}

private suspend fun exportToImage(
    context: Context,
    scope: CoroutineScope,
    density: Density,
    conversation: Conversation,
    messages: List<UIMessage>,
    settings: Settings,
    options: ImageExportOptions = ImageExportOptions()
) {
    val filename = "chat-export-${LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"))}.png"
    val composer = BitmapComposer(scope)
    val activity = context.getActivity()
    if (activity == null) {
        withContext(Dispatchers.Main) {
            Toast.makeText(context, context.getString(R.string.ui_activity_failed), Toast.LENGTH_SHORT).show()
        }
        return
    }

    val bitmap = composer.composableToBitmap(
        activity = activity,
        width = 540.dp,
        screenDensity = density,
        content = {
            CompositionLocalProvider(LocalSettings provides settings) {
                ExportedChatImage(
                    conversation = conversation,
                    messages = messages,
                    options = options
                )
            }
        }
    )

    try {
        val dir = context.appTempFolder
        val file = dir.resolve(filename)
        if (!file.exists()) {
            file.createNewFile()
        } else {
            file.delete()
            file.createNewFile()
        }

        FileOutputStream(file).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 90, fos)
        }

        // Save to gallery (best-effort; a gallery-save failure must not abort sharing)
        runCatching { context.exportImage(activity, bitmap, filename) }
            .onFailure { it.printStackTrace() }

        // Share the file
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        shareFile(context, uri, "image/png")
    } catch (e: Exception) {
        e.printStackTrace()
        withContext(Dispatchers.Main) {
            Toast.makeText(context, context.getString(R.string.ui_export_failed, e.userMessage(context)), Toast.LENGTH_SHORT).show()
        }
    } finally {
        bitmap.recycle()
    }
}

data class ImageExportOptions(val expandReasoning: Boolean = false)

@Composable
private fun ExportedChatImage(
    conversation: Conversation,
    messages: List<UIMessage>,
    options: ImageExportOptions = ImageExportOptions()
) {
    val navBackStack = remember { mutableStateListOf<NavKey>() }
    val navigator = Navigator(navBackStack)
    val toasterState = rememberToasterState()
    RikkahubTheme {
        CompositionLocalProvider(
            LocalNavController provides navigator,
            LocalToaster provides toasterState
        ) {
            Surface(
                modifier = Modifier.width(540.dp) // like 1080p but with density independence
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text(
                                text = conversation.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                            )
                            Text(
                                text = "${LocalDateTime.now().toLocalString()}  github.com/wuyhong715/rikkahub-agent-pure",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        // Use painterResource for the logo
                        val painter = painterResource(id = R.drawable.ic_launcher_clma_foreground)
                        Image(
                            painter = painter,
                            contentDescription = stringResource(R.string.accessibility_app_logo),
                            modifier = Modifier.size(60.dp)
                        )
                    }

                    // Messages
                    messages.forEach { message ->
                        ExportedChatMessage(
                            message = message,
                            options = options,
                            prevMessage = messages.getOrNull(messages.indexOf(message) - 1)
                        )
                    }

                    // Watermark
                    Column {
                        Text(
                            text = stringResource(R.string.export_image_warning),
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                        )
                    }
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun ExportedChatMessage(
    message: UIMessage,
    prevMessage: UIMessage? = null,
    options: ImageExportOptions = ImageExportOptions()
) {
    if (message.parts.isEmptyUIMessage()) return
    val context = LocalContext.current
    val settings = LocalSettings.current
    val model = message.modelId?.let { settings.findModelById(it) }
    // Always show model icon for assistant messages in exported images
    val showModelIcon = message.role == MessageRole.ASSISTANT && prevMessage?.role == MessageRole.USER
    val iconLabel = when {
        model?.modelId?.isNotBlank() == true -> model.modelId
        model?.displayName?.isNotBlank() == true -> model.displayName
        else -> "AI"
    }
    // Key on the parts list itself: a key of `size + last-part hash` misses in-place edits to any
    // part that is not the tail (see ChatMessage), which renders a stale snapshot of the message.
    val foldProcessNarration = settings.displaySetting.foldProcessNarration
    val groupedParts = remember(message.parts, foldProcessNarration) {
        message.parts.groupMessageParts(foldProcessNarration = foldProcessNarration)
    }
    val messageContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .widthIn(max = (540 * 0.9).dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = if (message.role == MessageRole.USER) Alignment.End else Alignment.Start
        ) {
            groupedParts.forEach { block ->
                when (block) {
                    is MessagePartBlock.ThinkingBlock -> {
                        if (block.steps.isNotEmpty()) {
                            val toolCallStyle = settings.displaySetting.toolCallStyle
                            // Capsule covers the whole step card, mixed reasoning groups included
                            // (see ChatMessage): requiring a pure tool group meant the style never
                            // showed up for reasoning models.
                            val capsule = toolCallStyle == ToolCallStyle.CAPSULE
                            ChainOfThought(
                                steps = block.steps,
                                collapsedVisibleCount = block.steps.size,
                                showTimeline = !capsule,
                                maskIcons = !capsule,
                                shape = RoundedCornerShape(if (capsule) 20.dp else 16.dp),
                                toolCallStyle = toolCallStyle,
                                cardColors = CardDefaults.cardColors(
                                    containerColor = if (capsule) {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                ),
                            ) { step ->
                                when (step) {
                                    is ThinkingStep.ReasoningStep -> {
                                        ExportedReasoningStep(
                                            reasoning = step.reasoning,
                                            expanded = options.expandReasoning
                                        )
                                    }

                                    is ThinkingStep.ToolStep -> {
                                        ExportedToolStep(
                                            tool = step.tool
                                        )
                                    }

                                    is ThinkingStep.ServerToolStep -> {
                                        ChatMessageServerToolStep(tool = step.tool)
                                    }

                                    is ThinkingStep.NarrationStep -> {
                                        ChatMessageNarrationStep(
                                            text = step.text,
                                            assistant = null,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    is MessagePartBlock.InteractiveToolBlock -> {
                        InteractiveToolCard(tool = block.tool)
                    }

                    is MessagePartBlock.ContentBlock -> {
                        when (val part = block.part) {
                            is UIMessagePart.Text -> {
                                if (part.text.isNotBlank()) {
                                    ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
                                        if (message.role == MessageRole.USER) {
                                            Card(
                                                shape = MaterialTheme.shapes.medium,
                                            ) {
                                                MarkdownBlock(
                                                    content = part.text,
                                                    modifier = Modifier.padding(8.dp)
                                                )
                                            }
                                        } else {
                                            if (settings.displaySetting.showAssistantBubble) {
                                                Card(
                                                    shape = MaterialTheme.shapes.medium,
                                                    colors = CardDefaults.cardColors(
                                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                                    )
                                                ) {
                                                    MarkdownBlock(
                                                        content = part.text,
                                                        modifier = Modifier.padding(8.dp)
                                                    )
                                                }
                                            } else {
                                                MarkdownBlock(
                                                    content = part.text,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            is UIMessagePart.Image -> {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(part.url)
                                        .allowHardware(false)
                                        .crossfade(false)
                                        .build(),
                                    contentDescription = null,
                                    modifier = Modifier
                                        .sizeIn(maxHeight = 300.dp)
                                        .clip(RoundedCornerShape(12.dp)),
                                )
                            }

                            else -> {
                                // Other parts are not rendered in image export for now
                            }
                        }
                    }
                }
            }
        }
    }

    if (showModelIcon) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 8.dp)
        ) {
            AutoAIIcon(
                name = iconLabel,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .size(36.dp)
            )

            Text(
                text = iconLabel,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
    messageContent()
}

@Composable
private fun ChainOfThoughtScope.ExportedReasoningStep(
    reasoning: UIMessagePart.Reasoning,
    expanded: Boolean
) {
    val duration = reasoning.finishedAt?.let { endTime ->
        endTime - reasoning.createdAt
    } ?: (kotlin.time.Clock.System.now() - reasoning.createdAt)

    ControlledChainOfThoughtStep(
        expanded = expanded,
        onExpandedChange = {},
        icon = {
            Icon(
                painter = painterResource(R.drawable.deepthink),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.secondary
            )
        },
        label = {
            Text(
                text = stringResource(R.string.deep_thinking),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.secondary
            )
        },
        extra = if (duration > 0.seconds) {
            {
                Text(
                    text = duration.toString(DurationUnit.SECONDS, 1),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        } else {
            null
        },
        contentVisible = expanded,
        content = {
            MarkdownBlock(
                content = reasoning.reasoning,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    )
}

@Composable
private fun ChainOfThoughtScope.ExportedToolStep(
    tool: UIMessagePart.Tool
) {
    val arguments = runCatching { tool.inputAsJson().jsonObject }.getOrNull()
    val memoryAction = arguments?.get("action")?.jsonPrimitiveOrNull?.contentOrNull
    val query = arguments?.get("query")?.jsonPrimitiveOrNull?.contentOrNull
    val url = arguments?.get("url")?.jsonPrimitiveOrNull?.contentOrNull
    val toolCallStyle = LocalToolCallStyle.current
    val capsule = toolCallStyle == ToolCallStyle.CAPSULE
    val classicTitle = when (tool.toolName) {
        "memory_tool" -> when (memoryAction) {
            "create" -> stringResource(R.string.chat_message_tool_create_memory)
            "edit" -> stringResource(R.string.chat_message_tool_edit_memory)
            "delete" -> stringResource(R.string.chat_message_tool_delete_memory)
            else -> stringResource(R.string.chat_message_tool_call_generic, tool.toolName)
        }

        "search_web" -> stringResource(R.string.chat_message_tool_search_web, query.orEmpty())

        "scrape_web" -> stringResource(R.string.chat_message_tool_scrape_web)
        else -> stringResource(R.string.chat_message_tool_call_generic, tool.toolName)
    }
    val title = toolCallStyle.stepTitle(tool.toolName, classicTitle, arguments)
    val classicIcon = when (tool.toolName) {
        "memory_tool" -> when (memoryAction) {
            "create", "edit" -> HugeIcons.Book04
            "delete" -> HugeIcons.Book02
            else -> HugeIcons.Wrench01
        }

        "search_web" -> HugeIcons.Search01
        // Capsule mode replaces these via the full capsule icon pack in stepIcon.
        "scrape_web" -> HugeIcons.GlobalSearch
        else -> HugeIcons.Wrench01
    }
    ControlledChainOfThoughtStep(
        expanded = true,
        onExpandedChange = {},
        icon = {
            Icon(
                imageVector = toolCallStyle.stepIcon(tool.toolName, classicIcon),
                contentDescription = null,
                modifier = Modifier.size(if (capsule) CapsuleToolIconSize else 16.dp),
                tint = if (capsule) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.secondary
                }
            )
        },
        label = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (capsule) FontWeight.Medium else null,
                color = if (capsule) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.secondary
                },
                maxLines = if (capsule) 1 else 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        contentVisible = false,
        content = null,
    )
}

private fun shareFile(context: Context, uri: Uri, mimeType: String) {
    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(android.content.Intent.EXTRA_STREAM, uri)
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(
        android.content.Intent.createChooser(
            intent,
            context.getString(R.string.chat_page_export_share_via)
        )
    )
}
