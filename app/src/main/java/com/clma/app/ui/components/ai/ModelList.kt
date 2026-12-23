package com.clma.app.ui.components.ai

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastFilter
import androidx.compose.ui.util.fastForEach
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import com.clma.ai.provider.Modality
import com.clma.ai.provider.Model
import com.clma.ai.provider.ModelAbility
import com.clma.ai.provider.ModelType
import com.clma.ai.provider.ProviderSetting
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Cpu
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.DragDropHorizontal
import me.rerere.hugeicons.stroke.Favourite
import me.rerere.hugeicons.stroke.Image03
import me.rerere.hugeicons.stroke.MusicNote03
import me.rerere.hugeicons.stroke.Palette
import me.rerere.hugeicons.stroke.Search01
import me.rerere.hugeicons.stroke.Text
import me.rerere.hugeicons.stroke.Tools
import me.rerere.hugeicons.stroke.Tick02
import me.rerere.hugeicons.stroke.Video01
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.datastore.PickerCapabilities
import com.clma.app.data.datastore.PickerLayout
import com.clma.app.data.datastore.PickerStyle
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.datastore.findModelById
import com.clma.app.data.datastore.findProvider
import com.clma.app.ui.components.ui.AppBottomSheet
import com.clma.app.ui.components.ui.AutoAIIcon
import com.clma.app.ui.components.ui.ModelAIIcon
import com.clma.app.ui.components.ui.consumeSheetTopOverscroll
import com.clma.app.ui.components.ui.Tag
import com.clma.app.ui.components.ui.TagType
import com.clma.app.ui.components.ui.icons.HeartIcon
import com.clma.app.ui.context.LocalNavController
import com.clma.app.utils.toDp
import org.koin.compose.koinInject
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.uuid.Uuid

internal fun Model.matchesPickerType(pickerType: ModelType): Boolean {
    if (type == pickerType) return true
    return when (pickerType) {
        ModelType.IMAGE -> Modality.IMAGE in outputModalities
        ModelType.VIDEO -> Modality.VIDEO in outputModalities
        else -> false
    }
}

class ModelListState internal constructor(
    modelId: Uuid?,
    providers: List<ProviderSetting>,
    type: ModelType,
) {
    var modelId by mutableStateOf(modelId)
        private set
    var providers by mutableStateOf(providers)
        private set
    var type by mutableStateOf(type)
        private set
    var visible by mutableStateOf(false)
        private set

    val currentModel: Model?
        get() = modelId?.let { providers.findModelById(it) }

    val filteredProviders: List<ProviderSetting>
        get() = providers.fastFilter { it.enabled && it.models.fastAny(::accepts) }

    private fun accepts(model: Model) = model.matchesPickerType(type)

    internal fun update(
        modelId: Uuid?,
        providers: List<ProviderSetting>,
        type: ModelType,
    ) {
        this.modelId = modelId
        this.providers = providers
        this.type = type
    }

    fun open() {
        visible = true
    }

    fun close() {
        visible = false
    }
}

@Composable
fun rememberModelListState(
    modelId: Uuid?,
    providers: List<ProviderSetting>,
    type: ModelType,
): ModelListState {
    val picker = remember { ModelListState(modelId, providers, type) }
    picker.update(modelId, providers, type)
    return picker
}

@Composable
fun ModelSelector(
    modelId: Uuid?,
    providers: List<ProviderSetting>,
    type: ModelType,
    modifier: Modifier = Modifier,
    onlyIcon: Boolean = false,
    allowClear: Boolean = false,
    onSelect: (Model) -> Unit
) {
    val picker = rememberModelListState(modelId, providers, type)
    ModelSelectorButton(picker, modifier, onlyIcon, allowClear) { onSelect(Model()) }
    ModelListSheet(picker, onSelect)
}

@Composable
internal fun ModelSelectorButton(
    state: ModelListState,
    modifier: Modifier = Modifier,
    onlyIcon: Boolean = false,
    allowClear: Boolean = false,
    onClear: () -> Unit = {},
) {
    val choice = state.currentModel
    val owner = state.providers.firstOrNull { it.models.fastAny { entry -> entry.id == choice?.id } }
    if (onlyIcon) {
        IconButton(onClick = state::open) {
            if (choice == null) {
                Icon(HugeIcons.Cpu, stringResource(R.string.setting_model_page_chat_model), Modifier.size(20.dp))
            } else {
                ChoiceLogo(choice, owner?.name)
            }
        }
        return
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = state::open, modifier = modifier) {
            if (choice != null) ChoiceLogo(choice, owner?.name, Modifier.padding(end = 4.dp))
            Text(
                choice?.displayName ?: stringResource(R.string.model_list_select_model),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (choice != null && allowClear) {
            IconButton(onClick = onClear) {
                Icon(HugeIcons.Cancel01, stringResource(R.string.accessibility_clear_model_selection))
            }
        }
    }
}

@Composable
private fun ChoiceLogo(model: Model, owner: String?, modifier: Modifier = Modifier) {
    ModelAIIcon(
        modelId = model.modelId,
        displayName = model.displayName,
        providerName = owner,
        modifier = modifier.size(36.dp),
    )
}

@Composable
fun ModelListSheet(
    state: ModelListState,
    onSelect: (Model) -> Unit,
    header: (@Composable () -> Unit)? = null,
) {
    if (!state.visible) return
    val scope = rememberCoroutineScope()
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val hide: () -> Unit = {
        scope.launch {
            sheet.hide()
            state.close()
        }
    }
    AppBottomSheet(onDismissRequest = state::close, sheetState = sheet) {
        Column(Modifier.fillMaxHeight(0.84f).imePadding()) {
            PickerBody(state.modelId, state.filteredProviders, state.type, header, hide) {
                onSelect(it)
                hide()
            }
        }
    }
}

internal fun pickerSelectionIndex(selected: Uuid?, favorites: List<Model>, groups: List<List<Model>>): Int {
    if (selected == null) return 0
    var header = if (groups.isEmpty()) 1 else 0
    fun locate(rows: List<Model>): Int? {
        val first = header + 1
        header = first + rows.size
        val offset = rows.indexOfFirst { it.id == selected }
        return if (offset < 0) null else first + offset
    }
    if (favorites.isNotEmpty()) locate(favorites)?.let { return it }
    return groups.firstNotNullOfOrNull(::locate) ?: 0
}

internal fun favoriteMove(from: Int, to: Int, count: Int, noProviders: Boolean): Pair<Int, Int>? {
    val start = if (noProviders) 2 else 1
    val rows = start until start + count
    return if (from in rows && to in rows) (from - start) to (to - start) else null
}

// Permute only visible slots; other model types keep their positions.
internal fun reorderFavorites(stored: List<Uuid>, visible: List<Uuid>, from: Int, to: Int): List<Uuid> {
    val included = visible.toSet()
    if (stored.filter { it in included } != visible) return stored
    val moved = visible.toMutableList()
    moved.add(to, moved.removeAt(from))
    val replacements = moved.iterator()
    return stored.map { if (it in included) replacements.next() else it }
}

internal fun Model.matchesPickerQuery(provider: String, query: String): Boolean =
    query.isEmpty() || displayName.contains(query, ignoreCase = true) ||
        modelId.contains(query, ignoreCase = true) || provider.contains(query, ignoreCase = true)

internal fun List<ProviderSetting>.pickerGroups(type: ModelType, query: String) =
    associate { source ->
        source.id to source.models.fastFilter { candidate ->
            candidate.matchesPickerType(type) && candidate.matchesPickerQuery(source.name, query)
        }
    }.filterValues { it.isNotEmpty() }

private fun List<ProviderSetting>.headerIndices(count: Int, groups: Map<Uuid, List<Model>>): Map<Uuid, Int> {
    var next = if (count == 0) 0 else count + 1
    return associate { source ->
        val index = next
        next += 1 + groups[source.id].orEmpty().size
        source.id to index
    }
}

@Composable
private fun ColumnScope.PickerBody(
    selectedId: Uuid?,
    sources: List<ProviderSetting>,
    type: ModelType,
    header: (@Composable () -> Unit)?,
    dismiss: () -> Unit,
    choose: (Model) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val store = koinInject<SettingsStore>()
    val settings by store.settingsFlow.collectAsStateWithLifecycle()
    val appearance = settings.displaySetting.modelPicker
    val style = appearance.resolve()
    var editingStyle by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var sorting by remember { mutableStateOf(false) }
    val term = query.trim()
    val pinned = remember(settings.favoriteModels, settings.providers, type) {
        settings.favoriteModels.mapNotNull { id ->
            val entry = settings.providers.findModelById(id) ?: return@mapNotNull null
            if (!entry.matchesPickerType(type)) return@mapNotNull null
            entry.findProvider(settings.providers, checkOverwrite = false)?.let { entry to it }
        }
    }
    val favorites = remember(pinned, term) {
        pinned.filter { (entry, source) -> entry.matchesPickerQuery(source.name, term) }
    }
    val all = remember(sources, type) { sources.pickerGroups(type, "") }
    val matches = remember(sources, type, term) {
        if (term.isEmpty()) all else sources.pickerGroups(type, term)
    }
    val visibleSources = remember(sources, matches) { sources.filter { it.id in matches } }
    val initial = remember(selectedId, pinned, all) {
        pickerSelectionIndex(selectedId, pinned.map { it.first }, all.values.toList())
    }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = initial)
    val drag = rememberReorderableLazyListState(list) { origin, destination ->
        favoriteMove(origin.index, destination.index, favorites.size, sources.isEmpty())?.let { (from, to) ->
            val visible = favorites.map { it.first.id }
            store.update { current ->
                current.copy(favoriteModels = reorderFavorites(current.favoriteModels, visible, from, to))
            }
        }
    }
    val feedback = LocalHapticFeedback.current
    val headers = remember(visibleSources, favorites.size, matches) {
        visibleSources.headerIndices(favorites.size, matches)
    }

    fun changeFavorite(id: Uuid, remove: Boolean) {
        scope.launch {
            store.update { current ->
                val ids = current.favoriteModels
                current.copy(favoriteModels = if (remove) ids.filterNot { it == id } else ids + id)
            }
        }
    }

    val focus = LocalFocusManager.current
    Row(
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.model_list_select_model), Modifier.weight(1f).semantics { heading() },
            color = MiuixTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, letterSpacing = 0.sp),
        )
        IconButton(onClick = {
            focus.clearFocus()
            editingStyle = true
        }) {
            Icon(
                HugeIcons.Palette, stringResource(R.string.model_picker_appearance), Modifier.size(21.dp),
                tint = MiuixTheme.colorScheme.primary,
            )
        }
    }
    if (editingStyle) {
        PickerAppearanceDialog(
            initial = appearance,
            dismiss = { editingStyle = false },
            onConfirm = { next ->
                scope.launch {
                    store.update { it.copy(displaySetting = it.displaySetting.copy(modelPicker = next)) }
                    editingStyle = false
                }
            },
        ) { preview ->
            val samples = remember(sources, pinned, type) {
                (pinned.asSequence() + sources.asSequence().flatMap { provider ->
                    provider.models.asSequence().filter { it.matchesPickerType(type) }.map { it to provider }
                }).distinctBy { it.first.id }.take(2).toList()
            }
            Column {
                samples.forEachIndexed { index, (entry, source) ->
                    PickerRowContent(
                        entry, source, type, chosen = index == 0, style = preview,
                        first = index == 0, last = index == samples.lastIndex, showSource = true,
                    ) {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            FavoriteIcon(entry.id in settings.favoriteModels)
                        }
                    }
                }
            }
        }
    }
    header?.invoke()
    SearchModels(query) {
        query = it
        sorting = false
        list.requestScrollToItem(if (it.isBlank()) initial else 0)
    }
    LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth().consumeSheetTopOverscroll(list),
        state = list,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 6.dp),
    ) {
        if (sources.isEmpty() || (matches.isEmpty() && favorites.isEmpty())) item {
            val message = if (sources.isEmpty()) R.string.model_list_no_providers else R.string.model_picker_no_matches
            Text(
                stringResource(message),
                Modifier.padding(12.dp), color = MiuixTheme.colorScheme.onSurfaceContainerHigh,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (favorites.isNotEmpty()) {
            val sortable = favorites.size > 1 && term.isEmpty()
            stickyHeader {
                SectionTitle(stringResource(R.string.model_list_favorite)) {
                    if (sortable) SortButton(sorting) { sorting = !sorting }
                }
            }
            itemsIndexed(favorites, key = { _, pair -> "favorite:${pair.first.id}" }) { index, (entry, source) ->
                ReorderableItem(state = drag, key = "favorite:${entry.id}") { moving ->
                    val editing = sortable && sorting
                    val start: (Offset) -> Unit = {
                        feedback.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                    }
                    val stop = { feedback.performHapticFeedback(HapticFeedbackType.GestureEnd) }
                    Row(
                        Modifier.fillMaxWidth().scale(if (moving) 0.95f else 1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PickerRow(
                            entry, source, type, selectedId == entry.id, choose, dismiss,
                            Modifier.weight(1f).longPressDraggableHandle(
                                enabled = editing, onDragStarted = start, onDragStopped = stop,
                            ),
                            style = style, first = index == 0, last = index == favorites.lastIndex,
                            showSource = true, sorting = editing,
                        ) {
                            if (!editing) FavoriteButton(true) { changeFavorite(entry.id, true) }
                        }
                        if (editing) {
                            DragGrip(
                                Modifier.size(48.dp).draggableHandle(onDragStarted = start, onDragStopped = stop)
                            )
                        }
                    }
                }
            }
        }
        visibleSources.fastForEach { source ->
            stickyHeader(key = "header:${source.id}") {
                SectionTitle(source.name) {
                    ProviderBalanceText(
                        providerSetting = source,
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        displayMode = ProviderBalanceDisplayMode.Chips,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val rows = matches.getValue(source.id)
            itemsIndexed(rows, key = { _, entry -> entry.id }) { index, entry ->
                val saved = entry.id in settings.favoriteModels
                PickerRow(
                    entry, source, type, selectedId == entry.id, choose, dismiss, Modifier.animateItem(),
                    style = style, first = index == 0, last = index == rows.lastIndex, showSource = false,
                ) {
                    FavoriteButton(saved) { changeFavorite(entry.id, saved) }
                }
            }
        }
    }
    if (style.showProviderBar) {
        ProviderStrip(list, visibleSources, headers) { index -> scope.launch { list.animateScrollToItem(index) } }
    }
}

@Composable
private fun SortButton(active: Boolean, toggle: () -> Unit) {
    TextButton(
        onClick = toggle, modifier = Modifier.heightIn(min = 44.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
    ) {
        Text(stringResource(if (active) R.string.model_picker_finish_sorting else R.string.model_picker_sort_favorites))
    }
}

@Composable
private fun DragGrip(modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Icon(HugeIcons.DragDropHorizontal, null, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FavoriteButton(saved: Boolean, click: () -> Unit) {
    IconButton(onClick = click, modifier = Modifier.size(48.dp)) { FavoriteIcon(saved) }
}

@Composable
private fun FavoriteIcon(saved: Boolean) {
    val description = if (saved) R.string.chat_message_remove_favorite else R.string.chat_message_add_favorite
    Icon(
        if (saved) HeartIcon else HugeIcons.Favourite, stringResource(description), Modifier.size(18.dp),
        tint = if (saved) MiuixTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(kotlinx.coroutines.FlowPreview::class)
@Composable
private fun ProviderStrip(
    list: LazyListState,
    sources: List<ProviderSetting>,
    headers: Map<Uuid, Int>,
    jump: (Int) -> Unit,
) {
    if (sources.isEmpty()) return
    val strip = rememberLazyListState()
    fun active(row: Int) = headers.entries.lastOrNull { it.value <= row }?.key
    LaunchedEffect(list, headers) {
        snapshotFlow { list.firstVisibleItemIndex }.distinctUntilChanged().debounce(100).collect { row ->
            val id = active(row)
            val index = sources.indexOfFirst { it.id == id }
            if (index < 0) strip.requestScrollToItem(0) else strip.animateScrollToItem(index)
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.44f))
    LazyRow(
        state = strip, modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(sources, key = { it.id }) { source ->
            val highlighted = remember(list.firstVisibleItemIndex, headers, source.id) {
                active(list.firstVisibleItemIndex) == source.id
            }
            ModelProviderChip(
                selected = highlighted,
                icon = { AutoAIIcon(name = source.name, modifier = Modifier.size(16.dp)) },
                label = { Text(source.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                onClick = { jump(headers[source.id] ?: 0) },
            )
        }
    }
}

@Composable
private fun SectionTitle(name: String, actions: @Composable RowScope.() -> Unit) {
    val palette = MiuixTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().background(palette.surfaceContainerHigh)
            .heightIn(min = 36.dp).padding(start = 10.dp, end = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            name, Modifier.weight(1f).semantics { heading() },
            color = palette.onSurfaceContainerHigh,
            fontWeight = FontWeight.SemiBold,
            style = MiuixTheme.textStyles.footnote2.copy(
                fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp,
            ),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        actions()
    }
}

@Composable
private fun SearchModels(query: String, edit: (String) -> Unit) {
    val palette = MiuixTheme.colorScheme
    val font = MiuixTheme.textStyles.body2.copy(fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = 0.sp)
    val placeholder = stringResource(R.string.model_list_search_placeholder)
    val empty = query.isEmpty()
    val corners = RoundedCornerShape(14.dp)
    BasicTextField(
        value = query,
        onValueChange = edit,
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 2.dp).fillMaxWidth(),
        cursorBrush = SolidColor(palette.primary),
        textStyle = font.copy(color = palette.onSurface),
        singleLine = true,
    ) { field ->
        Row(
            Modifier.fillMaxWidth().background(palette.surface, corners)
                .heightIn(min = 46.dp)
                .padding(start = 12.dp, end = if (empty) 12.dp else 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val tint = palette.onSurfaceContainerHigh
            Icon(HugeIcons.Search01, null, Modifier.size(17.dp), tint = tint)
            Box(Modifier.weight(1f)) {
                if (empty) Text(placeholder, style = font, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                field()
            }
            if (!empty) IconButton(onClick = { edit("") }, modifier = Modifier.size(44.dp)) {
                Icon(HugeIcons.Cancel01, stringResource(R.string.model_picker_clear_search), Modifier.size(17.dp), tint)
            }
        }
    }
}

@Composable
private fun Modifier.rowSurface(style: PickerStyle, first: Boolean, last: Boolean, chosen: Boolean): Modifier {
    val colors = MiuixTheme.colorScheme
    val cards = style.layout == PickerLayout.CARDS
    val top = if (first || cards) 18.dp else 0.dp
    val bottom = if (last || cards) 18.dp else 0.dp
    val corners = when (style.layout) {
        PickerLayout.PLAIN -> RoundedCornerShape(10.dp)
        else -> RoundedCornerShape(top, top, bottom, bottom)
    }
    val base = fillMaxWidth().padding(bottom = if (cards && !last) 6.dp else 0.dp).clip(corners)
        .background(if (style.layout == PickerLayout.PLAIN) colors.surfaceContainerHigh else colors.surface)
    if (chosen) return base.background(colors.primary.copy(alpha = 0.10f))
    if (last || cards) return base
    val inset = if (style.showLogo) 54.dp else 12.dp
    val stroke = colors.dividerLine
    return base.drawBehind {
        val rtl = layoutDirection == LayoutDirection.Rtl
        val start = if (rtl) 0f else inset.toPx()
        val end = size.width - if (rtl) inset.toPx() else 0f
        val y = size.height - 0.5f
        drawLine(stroke, Offset(start, y), Offset(end, y), 1f)
    }
}

@Composable
private fun PickerRow(
    entry: Model,
    source: ProviderSetting,
    type: ModelType,
    chosen: Boolean,
    choose: (Model) -> Unit,
    dismiss: () -> Unit,
    modifier: Modifier,
    style: PickerStyle,
    first: Boolean,
    last: Boolean,
    showSource: Boolean,
    sorting: Boolean = false,
    actions: @Composable RowScope.() -> Unit,
) {
    val navigator = LocalNavController.current
    val interactions = remember { MutableInteractionSource() }
    val selection = if (sorting) Modifier else Modifier.combinedClickable(
        interactionSource = interactions,
        indication = LocalIndication.current,
        onClick = { choose(entry) },
        onLongClickLabel = stringResource(R.string.model_picker_open_provider_settings),
        onLongClick = {
            dismiss()
            navigator.navigate(Screen.SettingProviderDetail(source.id.toString()))
        },
    )
    PickerRowContent(
        entry, source, type, chosen, style, first, last, showSource,
        modifier = modifier, selection = selection, actions = actions,
    )
}

@Composable
private fun PickerRowContent(
    entry: Model,
    source: ProviderSetting,
    type: ModelType,
    chosen: Boolean,
    style: PickerStyle,
    first: Boolean,
    last: Boolean,
    showSource: Boolean,
    modifier: Modifier = Modifier,
    selection: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier.rowSurface(style, first, last, chosen).semantics { selected = chosen }
            .then(selection).heightIn(min = if (style.compact) 48.dp else 62.dp)
            .padding(start = 12.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (style.showLogo) {
            ModelAIIcon(
                modelId = entry.modelId, displayName = entry.displayName, providerName = source.name,
                modifier = Modifier.padding(end = 10.dp).size(32.dp),
            )
        }
        Column(
            Modifier.weight(1f).padding(vertical = if (style.compact) 4.dp else 9.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                entry.displayName.ifBlank { entry.modelId },
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = if (style.compact) 14.sp else 15.sp, lineHeight = 20.sp, letterSpacing = 0.sp,
                ),
                fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium,
                color = colors.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            val origin = if (showSource) source.name else ""
            val caption = if (entry.type != type) entry.type.caption() else ""
            val details = when {
                origin.isBlank() -> caption
                caption.isBlank() -> origin
                else -> "$origin · $caption"
            }
            if (details.isNotEmpty() || style.capabilities != PickerCapabilities.HIDDEN) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (details.isNotEmpty()) {
                        Text(
                            details, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall.copy(letterSpacing = 0.sp),
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CapabilityLine(entry, style.capabilities)
                }
            }
        }
        if (chosen) Icon(HugeIcons.Tick02, null, Modifier.size(20.dp), tint = colors.primary)
        actions()
    }
}

@Composable
private fun ModelType.caption(): String = stringResource(
    when (this) {
        ModelType.IMAGE -> R.string.setting_provider_page_image_model
        ModelType.VIDEO -> R.string.setting_provider_page_video_model
        ModelType.EMBEDDING -> R.string.setting_provider_page_embedding_model
        ModelType.CHAT -> R.string.setting_provider_page_chat_model
    }
)

private fun Modality.symbol(): ImageVector = when (this) {
    Modality.AUDIO -> HugeIcons.MusicNote03
    Modality.VIDEO -> HugeIcons.Video01
    Modality.IMAGE -> HugeIcons.Image03
    Modality.TEXT -> HugeIcons.Text
}

@Composable
private fun ModalitySequence(model: Model, draw: @Composable (ImageVector, Boolean) -> Unit) {
    model.inputModalities.fastForEach { draw(it.symbol(), false) }
    draw(HugeIcons.ArrowRight01, true)
    model.outputModalities.fastForEach { draw(it.symbol(), false) }
}

internal fun Model.summaryMedia(): List<Modality> =
    (inputModalities + outputModalities).distinct().filterNot { it == Modality.TEXT }

@Composable
private fun CapabilityLine(entry: Model, mode: PickerCapabilities) {
    if (mode == PickerCapabilities.HIDDEN) return
    val media = entry.summaryMedia()
    if (entry.abilities.isEmpty() && media.isEmpty()) return
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (mode == PickerCapabilities.SUMMARY) {
            media.fastForEach { modality ->
                val label = when (modality) {
                    Modality.IMAGE -> R.string.setting_provider_page_image
                    Modality.AUDIO -> R.string.setting_provider_page_audio
                    Modality.VIDEO -> R.string.setting_provider_page_video
                    Modality.TEXT -> R.string.setting_provider_page_text
                }
                Icon(modality.symbol(), stringResource(label), Modifier.size(13.dp), tint)
            }
        } else if (media.isNotEmpty()) {
            ModalitySequence(entry) { symbol, arrow ->
                Icon(symbol, null, Modifier.size(if (arrow) 11.dp else 13.dp), tint)
            }
        }
        entry.abilities.fastForEach { ability ->
            val size = Modifier.size(13.dp)
            when (ability) {
                ModelAbility.REASONING -> Icon(
                    painterResource(R.drawable.deepthink),
                    stringResource(R.string.model_picker_reasoning_capability), size, tint,
                )
                ModelAbility.TOOL -> Icon(
                    HugeIcons.Tools, stringResource(R.string.model_picker_tool_capability), size, tint,
                )
            }
        }
    }
}

@Composable
fun ModelTypeTag(model: Model) {
    Tag(type = TagType.DEFAULT) { Text(model.type.caption()) }
}

@Composable
fun ModelModalityTag(model: Model) {
    Tag(type = TagType.DEFAULT) {
        ModalitySequence(model) { vector, arrow ->
            val bounds = Modifier.size(LocalTextStyle.current.lineHeight.toDp())
            Icon(vector, null, if (arrow) bounds else bounds.padding(1.dp))
        }
    }
}

@Composable
fun ModelAbilityTag(model: Model) {
    model.abilities.fastForEach { feature ->
        Tag(type = TagType.DEFAULT) {
            val bounds = Modifier.size(LocalTextStyle.current.lineHeight.toDp())
            when (feature) {
                ModelAbility.REASONING -> Icon(painterResource(R.drawable.deepthink), null, bounds)
                ModelAbility.TOOL -> Icon(HugeIcons.Tools, null, bounds)
            }
        }
    }
}
