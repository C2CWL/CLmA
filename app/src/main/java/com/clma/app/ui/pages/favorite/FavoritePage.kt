package com.clma.app.ui.pages.favorite

import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.Star
import me.rerere.hugeicons.stroke.ArrowRight01
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.clma.app.R
import com.clma.app.ui.components.nav.BackButton
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.SettingsTopBar
import com.clma.app.utils.navigateToChatPage
import com.clma.app.utils.plus
import com.clma.app.utils.toLocalDateTime
import org.koin.androidx.compose.koinViewModel
import java.time.Instant

@Composable
fun FavoritePage(vm: FavoriteVM = koinViewModel()) {
    val navController = LocalNavController.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val favorites = vm.nodeFavorites.collectAsStateWithLifecycle().value
    val favoriteRemovedText = stringResource(R.string.favorite_page_removed)
    val undoText = stringResource(R.string.history_page_undo)

    val missingText = stringResource(R.string.favorite_page_missing)
    val visibleIds = remember(favorites) { favorites.mapTo(mutableSetOf()) { it.id } }
    var selection by remember(visibleIds) { mutableStateOf<Set<String>?>(null) }
    var confirming by remember(visibleIds) { mutableStateOf(false) }
    val failedText = stringResource(R.string.favorite_page_operation_failed)
    fun perform(action: suspend () -> Unit) {
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(failedText)
            }
        }
    }
    val selected = selection
    BackHandler(enabled = selected != null) { selection = null }

    if (confirming && !selected.isNullOrEmpty()) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            text = { Text(stringResource(R.string.favorite_page_confirm_delete, selected.size)) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    perform {
                        if (vm.removeFavorites(selected) > 0 && selection == selected) selection = null
                    }
                }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    Scaffold(
        topBar = {
            SettingsTopBar(
                navigationIcon = {
                    if (selected == null) {
                        BackButton()
                    } else {
                        TextButton(onClick = { selection = null }) { Text(stringResource(R.string.cancel)) }
                    }
                },
                title = {
                    if (selected == null) {
                        Text(stringResource(R.string.favorite_page_title))
                    } else {
                        Text("${selected.size}/${favorites.size}")
                    }
                },
                actions = {
                    if (selected != null) {
                        val all = selected.size == favorites.size
                        TextButton(onClick = { selection = if (all) emptySet() else visibleIds }) {
                            Text(stringResource(if (all) R.string.setting_provider_page_unselect_all else R.string.chat_page_select_all))
                        }
                        IconButton(enabled = selected.isNotEmpty(), onClick = { confirming = true }) {
                            Icon(HugeIcons.Delete01, stringResource(R.string.delete))
                        }
                    } else if (favorites.isNotEmpty()) {
                        TextButton(onClick = { selection = emptySet() }) {
                            Text(stringResource(R.string.chat_page_multi_select))
                        }
                    }
                },
            )
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        if (favorites.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier.padding(SettingsDesign.PageInset),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FavoriteBadge(48)
                    Text(
                        text = stringResource(R.string.favorite_page_no_favorites),
                        color = SettingsDesign.secondary(),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            return@Scaffold
        }

        LazyColumn(
            contentPadding = innerPadding + PaddingValues(horizontal = SettingsDesign.PageInset, vertical = SettingsDesign.GroupGap),
            verticalArrangement = Arrangement.spacedBy(SettingsDesign.GroupGap),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(favorites, key = { it.id }) { item ->
                if (selected != null) {
                    FavoriteCard(
                        item = item,
                        checked = item.id in selected,
                        onClick = {
                            selection = if (item.id in selected) selected - item.id else selected + item.id
                        },
                    )
                    return@items
                }
                SwipeableFavoriteCard(
                    item = item,
                    onClick = {
                        perform {
                            if (vm.sourceExists(item)) {
                                navigateToChatPage(navController, item.conversationId, nodeId = item.nodeId)
                            } else {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar(missingText)
                            }
                        }
                    },
                    onDelete = {
                        perform {
                            val entity = vm.removeFavorite(item) ?: return@perform
                            snackbarHostState.currentSnackbarData?.dismiss()
                            val result = snackbarHostState.showSnackbar(
                                message = favoriteRemovedText,
                                actionLabel = undoText,
                                withDismissAction = true,
                            )
                            if (result == SnackbarResult.ActionPerformed) {
                                if (!vm.restoreFavorite(entity)) snackbarHostState.showSnackbar(failedText)
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem(),
                )
            }
        }
    }
}

@Composable
private fun SwipeableFavoriteCard(
    item: NodeFavoriteListItem,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dismissState = rememberSwipeToDismissBoxState(
        initialValue = SwipeToDismissBoxValue.Settled,
    )

    LaunchedEffect(dismissState.currentValue) {
        when (dismissState.currentValue) {
            SwipeToDismissBoxValue.EndToStart -> {
                onDelete()
                dismissState.reset()
            }

            else -> {}
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        MaterialTheme.colorScheme.errorContainer,
                        SettingsDesign.CardShape
                    )
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    imageVector = HugeIcons.Delete01,
                    contentDescription = stringResource(R.string.assistant_page_remove),
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        },
        enableDismissFromStartToEnd = false,
        modifier = modifier,
    ) {
        FavoriteCard(
            item = item,
            onClick = onClick,
            onDelete = onDelete,
        )
    }
}

@Composable
private fun FavoriteCard(
    item: NodeFavoriteListItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    checked: Boolean? = null,
    onDelete: (() -> Unit)? = null,
) {
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = SettingsDesign.CardShape,
        colors = CardDefaults.cardColors(containerColor = SettingsDesign.card(), contentColor = SettingsDesign.primary()),
    ) {
        SelectionContainer {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (checked != null) {
                        Checkbox(checked = checked, onCheckedChange = null)
                    } else {
                        FavoriteBadge(32)
                    }
                    Text(
                        text = item.conversationTitle.ifBlank { stringResource(R.string.favorite_page_untitled_conversation) },
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (onDelete != null) {
                        IconButton(onClick = onDelete) {
                            Icon(HugeIcons.Delete01, stringResource(R.string.delete), tint = SettingsDesign.secondary())
                        }
                        Icon(HugeIcons.ArrowRight01, null, Modifier.size(16.dp), tint = SettingsDesign.secondary())
                    }
                }
                val dateText = Instant.ofEpochMilli(item.createdAt).toLocalDateTime()
                Text(
                    text = item.preview,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SettingsDesign.primary(),
                )
                Text(
                    text = dateText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsDesign.secondary(),
                )
            }
        }
    }
}

@Composable
private fun FavoriteBadge(size: Int) {
    val tint = SettingsDesign.badgeTint(3)
    Box(
        modifier = Modifier.size(size.dp).clip(SettingsDesign.BadgeShape).background(tint.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(HugeIcons.Star, null, Modifier.size((size / 2).dp), tint = tint)
    }
}
