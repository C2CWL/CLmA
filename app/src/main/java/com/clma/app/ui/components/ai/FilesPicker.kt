package com.clma.app.ui.components.ai

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.clma.ai.provider.Modality
import com.clma.ai.provider.ProviderSetting
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Voice
import me.rerere.hugeicons.stroke.Camera01
import me.rerere.hugeicons.stroke.Codesandbox
import me.rerere.hugeicons.stroke.ComputerTerminal01
import me.rerere.hugeicons.stroke.Files02
import me.rerere.hugeicons.stroke.Folder01
import me.rerere.hugeicons.stroke.Image02
import me.rerere.hugeicons.stroke.MusicNote03
import me.rerere.hugeicons.stroke.Settings02
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.resolveChatModel
import com.clma.app.data.datastore.findProvider
import com.clma.app.data.db.entity.WorkspaceEntity
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.Conversation
import com.clma.app.ui.components.ui.ExtensionSelector
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.hooks.ChatInputState
import com.clma.app.ui.theme.LocalDarkMode
import com.clma.workspace.WorkspaceShellStatus
import kotlin.uuid.Uuid

@Composable
internal fun FilesPicker(
    conversation: Conversation,
    assistant: Assistant,
    state: ChatInputState,
    onDismiss: () -> Unit,
    onTakePic: () -> Unit,
    onPickVisualMedia: () -> Unit,
    onPickAudio: () -> Unit,
    onPickFile: () -> Unit,
    onStartVoiceMode: (() -> Unit)? = null,
) {
    val audioEnabled = LocalSettings.current.allowsAudio(conversation)
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally),
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.Start),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TakePicButton(onTakePic)
            AttachmentButton(AttachmentTone.GALLERY, R.string.chat_pick_photos_and_videos, onPickVisualMedia)
            if (audioEnabled) AudioPickButton(onPickAudio)
            FilePickButton(onPickFile)
            if (onStartVoiceMode != null) {
                AttachmentButton(AttachmentTone.VOICE, R.string.chat_page_voice_title, onStartVoiceMode)
            }
        }
    }
}

private fun Settings.allowsAudio(conversation: Conversation): Boolean {
    val model = resolveChatModel(conversation.chatModelId, conversation.assistantId)
    return model?.findProvider(providers = providers) is ProviderSetting.Google ||
        Modality.AUDIO in (model?.inputModalities ?: emptyList())
}

@Composable
internal fun WorkspacePickerListItem(
    assistant: Assistant,
    conversation: Conversation,
    workspaces: List<WorkspaceEntity>,
    onUpdateAssistant: (Assistant) -> Unit,
    onUpdateConversation: (Conversation) -> Unit,
    onNavigateToDetail: (String) -> Unit,
    onNavigateToTerminal: (String) -> Unit,
    onNavigateToManage: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
) {
    var selectorOpen by remember { mutableStateOf(false) }
    var directoryOpen by remember { mutableStateOf(false) }
    val bound = remember(workspaces, assistant.workspaceId) {
        workspaces.find { it.id == assistant.workspaceId?.toString() }
    }

    if (directoryOpen && bound != null) {
        WorkspaceCwdPickerSheet(
            workspaceId = bound.id,
            currentCwd = conversation.workspaceCwd,
            onSelectCwd = { newCwd ->
                onUpdateConversation(conversation.copy(workspaceCwd = newCwd))
                directoryOpen = false
            },
            onDismiss = { directoryOpen = false },
        )
    }

    val ready = bound?.shellStatus == WorkspaceShellStatus.READY.name
    val directory = conversation.workspaceCwd ?: "/workspace"
    ListItem(
        modifier = modifier.clip(MaterialTheme.shapes.large).clickable { selectorOpen = true },
        colors = ListItemDefaults.colors(containerColor = containerColor),
        leadingContent = { Icon(HugeIcons.Codesandbox, stringResource(R.string.assistant_page_workspace)) },
        headlineContent = { Text(stringResource(R.string.assistant_page_workspace)) },
        supportingContent = {
            WorkspaceSummary(bound?.name, if (ready) directory else null)
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                bound?.let { workspace ->
                    if (ready) {
                        IconButton(onClick = { directoryOpen = true }) { Icon(HugeIcons.Folder01, directory) }
                    }
                    IconButton(onClick = { onNavigateToDetail(workspace.id) }) {
                        Icon(HugeIcons.Settings02, stringResource(R.string.workspace_detail))
                    }
                    if (workspace.shellStatus != WorkspaceShellStatus.DISABLED.name) {
                        IconButton(onClick = { onNavigateToTerminal(workspace.id) }) {
                            Icon(HugeIcons.ComputerTerminal01, stringResource(R.string.workspace_terminal))
                        }
                    }
                }
            }
        },
    )
    if (!selectorOpen) return
    WorkspaceSelectSheet(
        assistant = assistant,
        workspaces = workspaces,
        onSelect = { selection ->
            val id = selection?.let { Uuid.parse(it) }
            if (assistant.workspaceId != id) {
                onUpdateAssistant(assistant.copy(workspaceId = id))
                if (conversation.workspaceCwd != null) onUpdateConversation(conversation.copy(workspaceCwd = null))
            }
            selectorOpen = false
        },
        onManage = {
            selectorOpen = false
            onNavigateToManage()
        },
        onDismiss = { selectorOpen = false },
    )
}

@Composable
private fun WorkspaceSummary(name: String?, directory: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            name ?: stringResource(R.string.assistant_page_workspace_unbound),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (directory != null) {
            Text(
                directory,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun InjectionQuickConfigSheet(
    conversation: Conversation,
    assistant: Assistant,
    settings: Settings,
    onUpdateAssistant: (Assistant) -> Unit,
    onUpdateConversation: (Conversation) -> Unit,
    onDismiss: () -> Unit,
    onDismissAll: () -> Unit,
) {
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val nav = LocalNavController.current
    fun leave(navigate: () -> Unit) {
        onDismissAll()
        navigate()
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.75f).padding(horizontal = 16.dp)) {
            ExtensionSelector(
                modifier = Modifier.weight(1f),
                assistant = assistant,
                settings = settings,
                conversation = conversation,
                onUpdate = onUpdateAssistant,
                onUpdateConversation = onUpdateConversation,
                onNavigateToQuickMessages = { leave { nav.navigate(Screen.QuickMessages) } },
                onNavigateToPrompts = { leave { nav.navigate(Screen.Prompts()) } },
                onNavigateToSkills = { leave { nav.navigate(Screen.Skills) } },
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun TakePicButton(onLaunchCamera: () -> Unit = {}) {
    AttachmentButton(AttachmentTone.CAMERA, R.string.take_picture, onLaunchCamera)
}

@Composable
fun AudioPickButton(onClick: () -> Unit = {}) {
    AttachmentButton(AttachmentTone.AUDIO, R.string.audio, onClick)
}

@Composable
fun FilePickButton(onClick: () -> Unit = {}) {
    AttachmentButton(AttachmentTone.FILE, R.string.upload_file, onClick)
}

internal enum class AttachmentTone(private val light: Color, private val dark: Color) {
    CAMERA(Color(0xFF244EB9), Color(0xFF9DBDFF)),
    GALLERY(Color(0xFF076E63), Color(0xFF77D8C4)),
    AUDIO(Color(0xFF6840AA), Color(0xFFCBB0FF)),
    FILE(Color(0xFF875410), Color(0xFFFFCB83)),
    VOICE(Color(0xFF9A4562), Color(0xFFF3A8C4));

    fun icon(darkTheme: Boolean): Color = when (darkTheme) {
        true -> dark
        false -> light
    }

    fun tile(base: Color, darkTheme: Boolean): Color {
        val opacity = if (darkTheme) 0.14f else 0.10f
        return icon(darkTheme).copy(alpha = opacity).compositeOver(base)
    }
}

@Composable
private fun AttachmentButton(tone: AttachmentTone, label: Int, onClick: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val dark = LocalDarkMode.current
    val corners = RoundedCornerShape(8.dp)
    Column(
        modifier = Modifier.clip(corners)
            .clickable(interactionSource = interactions, indication = LocalIndication.current, onClick = onClick)
            .semantics { role = Role.Button }
            .wrapContentWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Surface(
            shape = corners,
            color = tone.tile(MaterialTheme.colorScheme.surfaceContainer, dark),
            contentColor = tone.icon(dark),
        ) {
            Box(Modifier.padding(horizontal = 32.dp, vertical = 16.dp)) {
                val glyph = when (tone) {
                    AttachmentTone.CAMERA -> HugeIcons.Camera01
                    AttachmentTone.GALLERY -> HugeIcons.Image02
                    AttachmentTone.AUDIO -> HugeIcons.MusicNote03
                    AttachmentTone.FILE -> HugeIcons.Files02
                    AttachmentTone.VOICE -> HugeIcons.Voice
                }
                Icon(glyph, null)
            }
        }
        ProvideTextStyle(MaterialTheme.typography.bodySmall) { Text(stringResource(label)) }
    }
}

@Preview(showBackground = true)
@Composable
private fun GalleryPreview() {
    Row(Modifier.padding(16.dp)) { AttachmentButton(AttachmentTone.GALLERY, R.string.photo) {} }
}
