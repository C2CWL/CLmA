package com.clma.app.ui.components.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.clma.app.R
import com.clma.app.utils.Emoji
import com.clma.app.utils.EmojiData
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Search01
import org.koin.compose.koinInject

/** Representative emoji shown on each category tab; unknown categories show their name. */
internal fun categoryTabLabel(categoryName: String): String = when (categoryName) {
    "Smileys & Emotion" -> "😃"
    "People & Body" -> "👤"
    "Component" -> "🧴"
    "Animals & Nature" -> "🐻"
    "Food & Drink" -> "🍛"
    "Travel & Places" -> "🌄"
    "Activities" -> "🎣"
    "Objects" -> "💻"
    "Symbols" -> "🌀"
    "Flags" -> "🚩"
    else -> categoryName
}

/**
 * Emoji picker with optional search, category tabs and a grid. Search filters the selected
 * category by emoji name (case-insensitive) or by the emoji character itself. Long pressing an
 * emoji that has skin tone variants opens a variant picker.
 */
@Preview
@Composable
fun EmojiPicker(
    modifier: Modifier = Modifier,
    onEmojiSelected: (Emoji) -> Unit = {},
    showSearch: Boolean = true,
    height: Int = 400
) {
    val data = koinInject<EmojiData>()
    var query by remember { mutableStateOf("") }
    var categoryIndex by remember { mutableIntStateOf(0) }
    var variantChoices by remember { mutableStateOf<List<Emoji>?>(null) }

    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()

    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(height.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                .padding(8.dp),
        ) {
            if (showSearch) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.emoji_picker_search_placeholder)) },
                    leadingIcon = {
                        Icon(
                            imageVector = HugeIcons.Search01,
                            contentDescription = stringResource(R.string.accessibility_search),
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { }),
                    singleLine = true,
                    shape = RoundedCornerShape(percent = 50),
                )
            }

            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(data.categories.size) { index ->
                    CategoryTab(
                        label = categoryTabLabel(data.categories[index].name),
                        selected = categoryIndex == index,
                        onClick = {
                            categoryIndex = index
                            scope.launch { gridState.animateScrollToItem(0) }
                        },
                    )
                }
            }

            val category = data.categories[categoryIndex]
            val groups = remember(categoryIndex, data) { category.getEmojiVariants() }
            val visibleGroups = remember(query, groups) {
                if (query.isBlank()) {
                    groups
                } else {
                    groups.filter { (_, variants) ->
                        variants.any { e -> e.name.contains(query, ignoreCase = true) || e.emoji.contains(query) }
                    }
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 40.dp),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(visibleGroups.toList(), key = { it.first.emoji }) { (base, variants) ->
                    val multiple = variants.size > 1
                    EmojiItem(
                        emoji = base,
                        hasVariants = multiple,
                        onClick = { onEmojiSelected(base) },
                        onLongClick = if (multiple) ({ variantChoices = variants }) else null,
                    )
                }
            }
        }

        variantChoices?.let { variants ->
            EmojiModifierPicker(
                variants = variants,
                onEmojiSelected = { picked ->
                    onEmojiSelected(picked)
                    variantChoices = null
                },
                onDismiss = { variantChoices = null },
            )
        }
    }
}

@Composable
private fun CategoryTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier
            .clickable(onClick = onClick)
            .clip(RoundedCornerShape(20.dp)),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) scheme.primary else scheme.surfaceVariant,
        ),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
private fun EmojiItem(
    emoji: Emoji,
    hasVariants: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .clip(RoundedCornerShape(8.dp))
            .background(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (hasVariants) 0.5f else 0.3f),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = emoji.emoji, fontSize = 20.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun EmojiModifierPicker(
    variants: List<Emoji>,
    onEmojiSelected: (Emoji) -> Unit,
    onDismiss: () -> Unit
) {
    Popup(
        onDismissRequest = onDismiss,
        properties = PopupProperties(
            focusable = true,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        Surface(
            modifier = Modifier
                .wrapContentSize()
                .padding(16.dp),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 8.dp,
            tonalElevation = 8.dp,
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.emoji_picker_select_skin_tone),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(variants) { variant ->
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clickable { onEmojiSelected(variant) }
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(text = variant.emoji, fontSize = 24.sp, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}
