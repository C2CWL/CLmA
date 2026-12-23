package com.clma.app.ui.pages.chat

import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Folder01
import me.rerere.hugeicons.stroke.Forward02
import me.rerere.hugeicons.stroke.Pin
import me.rerere.hugeicons.stroke.PinOff
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.PencilEdit01
import me.rerere.hugeicons.stroke.Tick02
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.key
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import com.clma.app.R
import com.clma.app.data.datastore.DrawerAppearance
import com.clma.app.ui.components.ui.FeatureActionMenu
import com.clma.app.ui.components.ui.AppMenuEntry
import com.clma.app.data.model.Conversation
import com.clma.app.ui.theme.extendColors
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.uuid.Uuid

/**
 * Represents different types of items in the conversation list
 */
sealed class ConversationListItem {
    data class DateHeader(
        val date: LocalDate,
        val label: String
    ) : ConversationListItem()
    data object PinnedHeader : ConversationListItem()
    data class Item(
        val conversation: Conversation
    ) : ConversationListItem()
}

internal enum class DrawerListState { CONTENT, LOADING, ERROR, EMPTY }

internal fun drawerListState(count: Int, refresh: LoadState): DrawerListState = when {
    count > 0 -> DrawerListState.CONTENT
    refresh is LoadState.Error -> DrawerListState.ERROR
    refresh is LoadState.NotLoading -> DrawerListState.EMPTY
    else -> DrawerListState.LOADING
}

@Composable
fun ConversationList(
    current: Conversation,
    conversations: LazyPagingItems<ConversationListItem>,
    subAgentConversations: List<Conversation>,
    conversationJobs: Collection<Uuid>,
    listState: LazyListState,
    appearance: DrawerAppearance,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    selectionMode: Boolean = false,
    selectedIds: Set<Uuid> = emptySet(),
    onClick: (Conversation) -> Unit = {},
    onDelete: (Conversation) -> Unit = {},
    onRename: (Conversation) -> Unit = {},
    onPin: (Conversation) -> Unit = {},
    onMoveToAssistant: (Conversation) -> Unit = {},
    onMoveToFolder: (Conversation) -> Unit = {},
    onDetachSubAgent: (Conversation) -> Unit = {},
    onToggleSelect: (Conversation) -> Unit = {},
    onEnterSelection: (Conversation) -> Unit = {},
) {
    val expandedParents = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateMapOf<Uuid, Boolean>() }
    val childrenByParent = remember(subAgentConversations) { subAgentConversations.groupBy { it.parentConversationId } }
    var hasScrolledToCurrent by remember(current.id) { mutableStateOf(false) }

    LaunchedEffect(current.id, conversations.itemCount, subAgentConversations, hasScrolledToCurrent) {
        if (hasScrolledToCurrent) return@LaunchedEffect
        val parentId = subAgentConversations.firstOrNull { it.id == current.id }?.parentConversationId
        if (parentId != null) expandedParents[parentId] = true
        val currentIndex = conversations.itemSnapshotList.items.indexOfFirst {
            (it as? ConversationListItem.Item)?.conversation?.id.let { it == current.id || (parentId != null && it == parentId) }
        }
        if (currentIndex >= 0) {
            val isVisible = listState.layoutInfo.visibleItemsInfo.any { it.index == currentIndex }
            if (!isVisible) {
                listState.scrollToItem(currentIndex)
            }
            hasScrolledToCurrent = true
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.padding(horizontal = 8.dp),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        when (drawerListState(conversations.itemCount, conversations.loadState.refresh)) {
            DrawerListState.CONTENT -> Unit
            DrawerListState.LOADING -> item {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
            }
            DrawerListState.ERROR -> item {
                TextButton(onClick = conversations::retry, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.chat_page_retry_conversations))
                }
            }
            DrawerListState.EMPTY -> item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Text(
                        text = stringResource(id = R.string.chat_page_no_conversations),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }

        items(
            count = conversations.itemCount,
            key = conversations.itemKey { item ->
                when (item) {
                    is ConversationListItem.DateHeader -> "date_${item.date}"
                    is ConversationListItem.PinnedHeader -> "pinned_header"
                    is ConversationListItem.Item -> item.conversation.id.toString()
                }
            }
        ) { index ->
            when (val item = conversations[index]) {
                is ConversationListItem.DateHeader -> {
                    DateHeaderItem(
                        label = item.label,
                        modifier = Modifier
                    )
                }

                is ConversationListItem.PinnedHeader -> {
                    PinnedHeader(
                        modifier = Modifier.animateItem()
                    )
                }

                is ConversationListItem.Item -> {
                    Column(modifier = Modifier.animateItem()) {
                        ConversationItem(
                            appearance = appearance,
                            conversation = item.conversation,
                            selected = item.conversation.id == current.id,
                            loading = item.conversation.id in conversationJobs,
                            selectionMode = selectionMode,
                            checked = item.conversation.id in selectedIds,
                            onClick = onClick,
                            onDelete = onDelete,
                            onRename = onRename,
                            onPin = onPin,
                            onMoveToAssistant = onMoveToAssistant,
                            onMoveToFolder = onMoveToFolder,
                            onDetachSubAgent = onDetachSubAgent,
                            onToggleSelect = onToggleSelect,
                            onEnterSelection = onEnterSelection,
                            modifier = Modifier
                        )
                        // A sub-agent conversation belongs under its parent and nowhere else. Requiring equal
                        // folder ids here used to leave a child whose archive folder differed
                        // from its parent's floating in the top-level list instead of nesting.
                        val children = childrenByParent[item.conversation.id].orEmpty()
                        if (children.isNotEmpty()) {
                            val expanded = expandedParents[item.conversation.id] == true
                            Text(
                                text = stringResource(R.string.chat_subagent_children, if (expanded) "▾" else "▸", children.size),
                                modifier = Modifier.fillMaxWidth().clickable { expandedParents[item.conversation.id] = !expanded }.padding(start = 24.dp, top = 4.dp, bottom = 4.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (expanded) children.forEach { child ->
                                key(child.id) {
                                    ConversationItem(
                                        appearance = appearance,
                                        conversation = child, selected = child.id == current.id,
                                        loading = child.id in conversationJobs, selectionMode = selectionMode,
                                        checked = child.id in selectedIds, onClick = onClick, onDelete = onDelete,
                                        onRename = onRename, onPin = onPin, onMoveToAssistant = onMoveToAssistant,
                                        onMoveToFolder = onMoveToFolder, onDetachSubAgent = onDetachSubAgent,
                                        onToggleSelect = onToggleSelect,
                                        onEnterSelection = onEnterSelection, modifier = Modifier.padding(start = 20.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                null -> {
                    // Placeholder for loading state
                }
            }
        }
    }
}

@Composable
private fun DateHeaderItem(
    label: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun PinnedHeader(
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = HugeIcons.Pin,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = stringResource(R.string.pinned_chats),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ConversationItem(
    appearance: DrawerAppearance,
    conversation: Conversation,
    selected: Boolean,
    loading: Boolean,
    selectionMode: Boolean,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onDelete: (Conversation) -> Unit = {},
    onRename: (Conversation) -> Unit = {},
    onPin: (Conversation) -> Unit = {},
    onMoveToAssistant: (Conversation) -> Unit = {},
    onMoveToFolder: (Conversation) -> Unit = {},
    onDetachSubAgent: (Conversation) -> Unit = {},
    onToggleSelect: (Conversation) -> Unit = {},
    onEnterSelection: (Conversation) -> Unit = {},
    onClick: (Conversation) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focusManager = LocalFocusManager.current
    val itemShape = RoundedCornerShape(12.dp)
    val highlight = if (selectionMode) checked else selected
    val colors = MaterialTheme.colorScheme
    val backgroundColor = if (highlight) colors.primaryContainer else Color.Transparent
    val titleColor = if (highlight) colors.onPrimaryContainer else colors.onSurface
    var showDropdownMenu by remember { mutableStateOf(false) }
    var keepMenuDuringExit by remember { mutableStateOf(false) }
    var afterMenuClose by remember { mutableStateOf<(() -> Unit)?>(null) }
    LaunchedEffect(selectionMode) {
        if (selectionMode) {
            showDropdownMenu = false
            keepMenuDuringExit = false
            afterMenuClose = null
        }
    }
    Box(
        modifier = modifier
            .clip(itemShape)
            .semantics { if (selectionMode) this.selected = checked }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = {
                    if (selectionMode) {
                        onToggleSelect(conversation)
                    } else {
                        onClick(conversation)
                    }
                },
                onLongClick = {
                    if (selectionMode) {
                        focusManager.clearFocus(force = true)
                        onToggleSelect(conversation)
                    } else {
                        keepMenuDuringExit = true
                        showDropdownMenu = true
                    }
                }
            )
            .background(backgroundColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (selectionMode) {
                SelectionCheckmark(checked = checked)
            } else {
                // 选中指示竖条（未选中时透明占位，保证各条目文字起始基线严格对齐）
                Box(
                    modifier = Modifier
                        .size(width = 3.dp, height = 16.dp)
                        .clip(CircleShape)
                        .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                )
            }

            Text(
                text = conversation.title.ifBlank { stringResource(id = R.string.chat_page_new_message) },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal,
                color = titleColor,
                maxLines = if (appearance.twoLineTitles) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (appearance.showTime) {
                val timeText = remember(conversation.updateAt) {
                    val zoneId = ZoneId.systemDefault()
                    val dt = conversation.updateAt.atZone(zoneId).toLocalDateTime()
                    val today = LocalDate.now(zoneId)
                    if (dt.toLocalDate() == today) {
                        String.format(Locale.getDefault(), "%02d:%02d", dt.hour, dt.minute)
                    } else if (dt.year == today.year) {
                        String.format(Locale.getDefault(), "%d/%d", dt.monthValue, dt.dayOfMonth)
                    } else {
                        String.format(Locale.getDefault(), "%02d/%d/%d", dt.year % 100, dt.monthValue, dt.dayOfMonth)
                    }
                }
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (highlight) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            // 置顶图标
            AnimatedVisibility(conversation.isPinned) {
                Icon(
                    imageVector = HugeIcons.Pin,
                    contentDescription = stringResource(R.string.accessibility_pinned),
                    modifier = Modifier.size(12.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            AnimatedVisibility(loading) {
                val loadingDescription = stringResource(R.string.accessibility_loading)
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.extendColors.green6)
                        .size(6.dp)
                        .semantics {
                            contentDescription = loadingDescription
                        }
                )
            }
            if (!selectionMode && keepMenuDuringExit) {
                val pinLabel = if (conversation.isPinned) {
                    stringResource(R.string.unpin_chat)
                } else {
                    stringResource(R.string.pin_chat)
                }
                FeatureActionMenu(
                    expanded = showDropdownMenu,
                    compactConversation = true,
                    onDismissRequest = { showDropdownMenu = false },
                    onClosed = {
                        val followUp = afterMenuClose
                        afterMenuClose = null
                        keepMenuDuringExit = false
                        followUp?.invoke()
                    },
                    items = listOfNotNull(
                        AppMenuEntry(
                            text = pinLabel,
                            icon = if (conversation.isPinned) HugeIcons.PinOff else HugeIcons.Pin,
                            onClick = { afterMenuClose = { onPin(conversation) } },
                        ),
                        AppMenuEntry(
                            text = stringResource(R.string.chat_page_rename_chat),
                            icon = HugeIcons.PencilEdit01,
                            onClick = { afterMenuClose = { onRename(conversation) } },
                        ),
                        AppMenuEntry(
                            text = stringResource(R.string.chat_page_move_to_assistant),
                            icon = HugeIcons.Forward02,
                            onClick = { afterMenuClose = { onMoveToAssistant(conversation) } },
                        ),
                        AppMenuEntry(
                            text = stringResource(R.string.chat_page_move_to_folder),
                            icon = HugeIcons.Folder01,
                            onClick = { afterMenuClose = { onMoveToFolder(conversation) } },
                        ),
                        // A delegated child is the only row that carries sub-agent state — offer
                        // the exit there, and not on ordinary conversations. An active run keeps
                        // its own tool context, so do not rewrite its flags mid-generation.
                        if (conversation.parentConversationId != null || conversation.isDelegatedConversation) {
                            AppMenuEntry(
                                text = stringResource(R.string.chat_page_detach_sub_agent),
                                icon = HugeIcons.ArrowRight01,
                                enabled = !loading,
                                onClick = { afterMenuClose = { onDetachSubAgent(conversation) } },
                            )
                        } else null,
                        AppMenuEntry(
                            text = stringResource(R.string.chat_page_multi_select),
                            icon = HugeIcons.Tick02,
                            onClick = { afterMenuClose = { onEnterSelection(conversation) } },
                        ),
                        AppMenuEntry(
                            text = stringResource(R.string.chat_page_delete),
                            icon = HugeIcons.Delete01,
                            destructive = true,
                            onClick = { afterMenuClose = { onDelete(conversation) } },
                        ),
                    ),
                )
            }
        }
    }
}

@Composable
private fun SelectionCheckmark(checked: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(CircleShape)
            .then(
                if (checked) Modifier.background(colors.primary)
                else Modifier.border(1.dp, colors.onSurfaceVariant.copy(alpha = 0.68f), CircleShape)
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                imageVector = HugeIcons.Tick02,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = colors.onPrimary,
            )
        }
    }
}
