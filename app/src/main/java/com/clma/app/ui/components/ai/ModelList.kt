package com.clma.app.ui.components.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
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
import me.rerere.hugeicons.stroke.Search01
import me.rerere.hugeicons.stroke.Text
import me.rerere.hugeicons.stroke.Tools
import me.rerere.hugeicons.stroke.Tick02
import me.rerere.hugeicons.stroke.Video01
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.datastore.findModelById
import com.clma.app.data.datastore.findProvider
import com.clma.app.ui.components.ui.AutoAIIcon
import com.clma.app.ui.components.ui.ModelAIIcon
import com.clma.app.ui.components.ui.consumeSheetTopOverscroll
import com.clma.app.ui.components.ui.Tag
import com.clma.app.ui.components.ui.TagType
import com.clma.app.ui.components.ui.icons.HeartIcon
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.theme.extendColors
import com.clma.app.utils.toDp
import org.koin.compose.koinInject
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.uuid.Uuid

// The image-generation picker should surface any model that can OUTPUT images, not only ones
// explicitly typed IMAGE: a model added before its type was known, or one the user tagged with an
// image output modality by hand, still belongs there. Chat/embedding pickers stay an exact match.
internal fun Model.matchesPickerType(pickerType: ModelType): Boolean =
    type == pickerType ||
        (pickerType == ModelType.IMAGE && Modality.IMAGE in outputModalities) ||
        (pickerType == ModelType.VIDEO && Modality.VIDEO in outputModalities)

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
        get() = providers.fastFilter { provider ->
            provider.enabled && provider.models.fastAny { model -> model.matchesPickerType(type) }
        }

    fun open() {
        visible = true
    }

    fun close() {
        visible = false
    }

    internal fun update(
        modelId: Uuid?,
        providers: List<ProviderSetting>,
        type: ModelType,
    ) {
        this.modelId = modelId
        this.providers = providers
        this.type = type
    }
}

@Composable
fun rememberModelListState(
    modelId: Uuid?,
    providers: List<ProviderSetting>,
    type: ModelType,
): ModelListState {
    return remember {
        ModelListState(
            modelId = modelId,
            providers = providers,
            type = type,
        )
    }.also {
        it.update(
            modelId = modelId,
            providers = providers,
            type = type,
        )
    }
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
    val state = rememberModelListState(
        modelId = modelId,
        providers = providers,
        type = type,
    )

    ModelSelectorButton(
        state = state,
        modifier = modifier,
        onlyIcon = onlyIcon,
        allowClear = allowClear,
        onClear = { onSelect(Model()) },
    )

    ModelListSheet(
        state = state,
        onSelect = onSelect,
    )
}

@Composable
internal fun ModelSelectorButton(
    state: ModelListState,
    modifier: Modifier = Modifier,
    onlyIcon: Boolean = false,
    allowClear: Boolean = false,
    onClear: () -> Unit = {},
) {
    val model = state.currentModel
    val providerName = state.providers.firstOrNull { provider ->
        provider.models.fastAny { it.id == model?.id }
    }?.name

    if (!onlyIcon) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = {
                    state.open()
                },
                modifier = modifier
            ) {
                if (model != null) {
                    ModelAIIcon(
                        modelId = model.modelId,
                        displayName = model.displayName,
                        providerName = providerName,
                        modifier = Modifier.padding(end = 4.dp).size(36.dp),
                    )
                }
                Text(
                    text = model?.displayName ?: stringResource(R.string.model_list_select_model),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (allowClear && model != null) {
                IconButton(
                    onClick = onClear,
                ) {
                    Icon(
                        imageVector = HugeIcons.Cancel01,
                        contentDescription = stringResource(R.string.accessibility_clear_model_selection)
                    )
                }
            }
        }
    } else {
        IconButton(
            onClick = {
                state.open()
            },
        ) {
            if (model != null) {
                ModelAIIcon(
                    modelId = model.modelId,
                    displayName = model.displayName,
                    providerName = providerName,
                    modifier = Modifier.size(36.dp),
                )
            } else {
                Icon(
                    imageVector = HugeIcons.Cpu,
                    contentDescription = stringResource(R.string.setting_model_page_chat_model),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun ModelListSheet(
    state: ModelListState,
    onSelect: (Model) -> Unit,
    header: (@Composable () -> Unit)? = null,
) {
    if (!state.visible) return

    val coroutineScope = rememberCoroutineScope()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    fun dismiss() {
        coroutineScope.launch {
            sheetState.hide()
            state.close()
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            state.close()
        },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        dragHandle = {
            Box(
                Modifier.padding(top = 8.dp, bottom = 8.dp)
                    .size(width = 32.dp, height = 4.dp)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(2.dp))
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight(0.84f)
                .imePadding(),
        ) {
            Text(
                text = stringResource(R.string.model_list_select_model),
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 23.sp, letterSpacing = 0.sp),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 19.dp, top = 4.dp, bottom = 9.dp)
                    .semantics { heading() },
            )
            if (header != null) {
                header()
            }
            ModelList(
                currentModel = state.modelId,
                providers = state.filteredProviders,
                modelType = state.type,
                onSelect = {
                    onSelect(it)
                    dismiss()
                },
                onDismiss = {
                    dismiss()
                }
            )
        }
    }
}

@Composable
private fun ColumnScope.ModelList(
    currentModel: Uuid? = null,
    providers: List<ProviderSetting>,
    modelType: ModelType,
    onSelect: (Model) -> Unit,
    onDismiss: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val settingsStore = koinInject<SettingsStore>()
    val settings = settingsStore.settingsFlow
        .collectAsStateWithLifecycle()

    val favoriteModels = settings.value.favoriteModels.mapNotNull { modelId ->
        val model = settings.value.providers.findModelById(modelId) ?: return@mapNotNull null
        if (!model.matchesPickerType(modelType)) return@mapNotNull null
        val provider = model.findProvider(providers = settings.value.providers, checkOverwrite = false) ?: return@mapNotNull null
        model to provider
    }

    var searchKeywords by remember { mutableStateOf("") }
    var sortFavorites by remember { mutableStateOf(false) }

    val typeFilteredModelsByProvider = remember(providers, modelType) {
        providers.associate { provider ->
            provider.id to provider.models.fastFilter { it.matchesPickerType(modelType) }
        }
    }

    val searchFilteredModelsByProvider = remember(providers, modelType, searchKeywords) {
        providers.associate { provider ->
            provider.id to provider.models.fastFilter {
                it.matchesPickerType(modelType) && it.displayName.contains(searchKeywords, true)
            }
        }
    }

    // 计算当前选中模型的位置
    val selectedModelPosition = remember(currentModel, favoriteModels, providers, typeFilteredModelsByProvider) {
        if (currentModel == null) return@remember 0

        var position = 0

        // 跳过无providers提示
        if (providers.isEmpty()) {
            position += 1
        }

        // 检查是否在收藏列表中
        val favoriteIndex = favoriteModels.indexOfFirst { it.first.id == currentModel }
        if (favoriteIndex >= 0) {
            if (favoriteModels.isNotEmpty()) {
                position += 1 // favorite header
            }
            position += favoriteIndex
            return@remember position
        }

        // 跳过收藏列表
        if (favoriteModels.isNotEmpty()) {
            position += 1 // favorite header
            position += favoriteModels.size
        }

        // 在providers中查找
        for (provider in providers) {
            position += 1 // provider header
            val models = typeFilteredModelsByProvider[provider.id].orEmpty()
            val modelIndex = models.indexOfFirst { it.id == currentModel }
            if (modelIndex >= 0) {
                position += modelIndex
                return@remember position
            }
            position += models.size
        }

        0
    }

    val lazyListState = rememberLazyListState(
        initialFirstVisibleItemIndex = selectedModelPosition
    )
    val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
        // 计算favorite models在列表中的位置偏移
        var favoriteStartIndex = 0
        if (providers.isEmpty()) {
            favoriteStartIndex = 1 // no providers item
        }
        if (favoriteModels.isNotEmpty()) {
            favoriteStartIndex += 1 // favorite header
        }

        val fromIndex = from.index - favoriteStartIndex
        val toIndex = to.index - favoriteStartIndex

        // 只处理favorite models范围内的拖拽
        if (fromIndex >= 0 && toIndex >= 0 &&
            fromIndex < favoriteModels.size && toIndex < favoriteModels.size
        ) {
            val newFavoriteModels = settings.value.favoriteModels.toMutableList().apply {
                add(toIndex, removeAt(fromIndex))
            }
            coroutineScope.launch {
                settingsStore.update { oldSettings ->
                    oldSettings.copy(favoriteModels = newFavoriteModels)
                }
            }
        }
    }
    val haptic = LocalHapticFeedback.current

    val providerPositions = remember(providers, favoriteModels, searchFilteredModelsByProvider) {
        var currentIndex = 0
        if (providers.isEmpty()) {
            currentIndex = 1 // no providers item
        }
        if (favoriteModels.isNotEmpty()) {
            currentIndex += 1 // favorite header
            currentIndex += favoriteModels.size // favorite models
        }

        providers.map { provider ->
            val position = currentIndex
            currentIndex += 1 // provider header
            currentIndex += searchFilteredModelsByProvider[provider.id].orEmpty().size
            provider.id to position
        }.toMap()
    }

    ModelPickerSearch(
        value = searchKeywords,
        onValueChange = { searchKeywords = it },
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
    )

    LazyColumn(
        state = lazyListState,
        verticalArrangement = Arrangement.spacedBy(1.dp),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 6.dp),
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .consumeSheetTopOverscroll(lazyListState),
    ) {
        if (providers.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.model_list_no_providers),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.extendColors.gray6,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }

        if (favoriteModels.isNotEmpty()) {
            stickyHeader {
                ModelPickerSectionHeader(stringResource(R.string.model_list_favorite)) {
                    if (favoriteModels.size > 1) {
                        TextButton(
                            onClick = { sortFavorites = !sortFavorites },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) {
                            Text(stringResource(
                                if (sortFavorites) R.string.model_picker_finish_sorting
                                else R.string.model_picker_sort_favorites,
                            ))
                        }
                    }
                }
            }

            items(
                items = favoriteModels,
                key = { "favorite:" + it.first.id.toString() }
            ) { (model, provider) ->
                ReorderableItem(
                    state = reorderableState,
                    key = "favorite:" + model.id.toString()
                ) { isDragging ->
                    ModelItem(
                        model = model,
                        pickerType = modelType,
                        onSelect = onSelect,
                        modifier = Modifier
                            .scale(if (isDragging) 0.95f else 1f)
                            .animateItem(),
                        providerSetting = provider,
                        select = model.id == currentModel,
                        onDismiss = {
                            onDismiss()
                        },
                        tail = {
                            IconButton(
                                modifier = Modifier.size(44.dp),
                                onClick = {
                                    coroutineScope.launch {
                                        settingsStore.update { settings ->
                                            settings.copy(
                                                favoriteModels = settings.favoriteModels.filter { it != model.id }
                                            )
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    HeartIcon,
                                    contentDescription = stringResource(R.string.chat_message_remove_favorite),
                                    modifier = Modifier.size(17.dp),
                                    tint = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                        },
                        dragHandle = if (sortFavorites && favoriteModels.size > 1) ({
                            Box(
                                modifier = Modifier.size(width = 32.dp, height = 44.dp).longPressDraggableHandle(
                                    onDragStarted = {
                                        haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                    },
                                    onDragStopped = {
                                        haptic.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                    }
                                ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = HugeIcons.DragDropHorizontal,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }) else null,
                    )
                }
            }
        }

        providers.fastForEach { providerSetting ->
            stickyHeader(key = "header:${providerSetting.id}") {
                ModelPickerSectionHeader(providerSetting.name) {
                    ProviderBalanceText(
                        providerSetting = providerSetting,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        displayMode = ProviderBalanceDisplayMode.Chips,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }

            items(
                items = searchFilteredModelsByProvider[providerSetting.id].orEmpty(),
                key = { it.id }
            ) { model ->
                val favorite = settings.value.favoriteModels.contains(model.id)
                ModelItem(
                    model = model,
                    pickerType = modelType,
                    onSelect = onSelect,
                    modifier = Modifier.animateItem(),
                    providerSetting = providerSetting,
                    select = currentModel == model.id,
                    onDismiss = {
                        onDismiss()
                    },
                    tail = {
                        IconButton(
                            modifier = Modifier.size(44.dp),
                            onClick = {
                                coroutineScope.launch {
                                    settingsStore.update { settings ->
                                        if (favorite) {
                                            settings.copy(
                                                favoriteModels = settings.favoriteModels.filter { it != model.id }
                                            )

                                        } else {
                                            settings.copy(
                                                favoriteModels = settings.favoriteModels + model.id
                                            )
                                        }
                                    }
                                }
                            }
                        ) {
                            if (favorite) {
                                Icon(
                                    HeartIcon,
                                    contentDescription = stringResource(R.string.chat_message_remove_favorite),
                                    modifier = Modifier.size(17.dp),
                                    tint = MaterialTheme.colorScheme.tertiary,
                                )
                            } else {
                                Icon(
                                    imageVector = HugeIcons.Favourite,
                                    contentDescription = stringResource(R.string.chat_message_add_favorite),
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                )
            }
        }
    }

    // 供应商Badge行
    val providerBadgeListState = rememberLazyListState()
    LaunchedEffect(lazyListState, providerPositions) {
        // 当LazyColumn滚动时，LazyRow也跟随滚动
        @OptIn(kotlinx.coroutines.FlowPreview::class)
        snapshotFlow { lazyListState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .debounce(100) // 防抖处理
            .collect { index ->
                val currentProvider = providerPositions.entries.findLast {
                    index >= it.value
                }
                val providerIndex = providers.indexOfFirst { it.id == currentProvider?.key }
                if (providerIndex >= 0) {
                    providerBadgeListState.animateScrollToItem(providerIndex)
                } else {
                    providerBadgeListState.requestScrollToItem(0)
                }
            }
    }
    if (providers.isNotEmpty()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.44f))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            state = providerBadgeListState
        ) {
            items(providers, key = { it.id }) { provider ->
                val selected = remember(lazyListState.firstVisibleItemIndex, providerPositions, provider.id) {
                    val index = lazyListState.firstVisibleItemIndex
                    val current = providerPositions.entries.findLast { index >= it.value }
                    current?.key == provider.id
                }
                Surface(
                    onClick = {
                        val position = providerPositions[provider.id] ?: 0
                        coroutineScope.launch {
                            lazyListState.animateScrollToItem(position)
                        }
                    },
                    shape = RoundedCornerShape(50),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    contentColor = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    tonalElevation = 0.dp,
                    border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)) else null,
                    modifier = Modifier.heightIn(min = 38.dp).semantics { this.selected = selected },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AutoAIIcon(name = provider.name, modifier = Modifier.size(16.dp))
                        Text(
                            text = provider.name,
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 17.sp, letterSpacing = 0.sp),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelPickerSectionHeader(
    title: String,
    tail: @Composable RowScope.() -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 7.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 17.sp, letterSpacing = 0.sp),
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            tail()
        }
    }
}

@Composable
private fun ModelPickerSearch(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = 0.sp)
    val hint = stringResource(R.string.model_list_search_placeholder)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        textStyle = style.copy(color = colors.onSurface),
        singleLine = true,
        cursorBrush = SolidColor(colors.primary),
        decorationBox = { input ->
            Row(
                modifier = Modifier.fillMaxWidth()
                    .background(colors.surfaceContainerHigh, RoundedCornerShape(14.dp))
                    .heightIn(min = 44.dp)
                    .padding(start = 12.dp, end = if (value.isEmpty()) 12.dp else 3.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(HugeIcons.Search01, null, Modifier.size(17.dp), tint = colors.onSurfaceVariant)
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(hint, style = style, color = colors.onSurfaceVariant, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                    input()
                }
                if (value.isNotEmpty()) {
                    IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(44.dp)) {
                        Icon(HugeIcons.Cancel01, stringResource(R.string.model_picker_clear_search),
                            Modifier.size(17.dp), tint = colors.onSurfaceVariant)
                    }
                }
            }
        },
    )
}

@Composable
private fun ModelItem(
    model: Model,
    pickerType: ModelType,
    providerSetting: ProviderSetting,
    select: Boolean,
    onSelect: (Model) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    tail: @Composable RowScope.() -> Unit = {},
    dragHandle: @Composable (RowScope.() -> Unit)? = null
) {
    val navController = LocalNavController.current
    val interactionSource = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    val openProvider = {
        onDismiss()
        navController.navigate(Screen.SettingProviderDetail(providerSetting.id.toString()))
    }
    val titleStyle = MaterialTheme.typography.bodyMedium.copy(
        fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = 0.sp,
    )
    val detailStyle = MaterialTheme.typography.labelSmall.copy(
        fontSize = 11.sp, lineHeight = 15.sp, letterSpacing = 0.sp,
    )
    val rowShape = RoundedCornerShape(10.dp)
    val divider = colors.outlineVariant.copy(alpha = 0.28f)
    // Keep the name on the full row. Actions used to reserve up to 120dp next to it,
    // forcing gateway model names to wrap even on ordinary phone widths.
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(rowShape)
            .then(
                if (select) Modifier
                    .background(colors.primary.copy(alpha = 0.07f))
                    .border(1.dp, colors.primary.copy(alpha = 0.30f), rowShape)
                else Modifier.drawBehind {
                    val inset = 52.dp.toPx().coerceAtMost(size.width / 2)
                    val y = size.height - 0.5.dp.toPx()
                    val endInset = 7.dp.toPx().coerceAtMost(size.width / 2)
                    val rtl = layoutDirection == LayoutDirection.Rtl
                    drawLine(
                        divider,
                        Offset(if (rtl) endInset else inset, y),
                        Offset(size.width - if (rtl) inset else endInset, y),
                        1.dp.toPx(),
                    )
                },
            )
            .semantics { selected = select }
            .combinedClickable(
                onLongClickLabel = stringResource(R.string.model_picker_open_provider_settings),
                onLongClick = openProvider,
                onClick = { onSelect(model) },
                interactionSource = interactionSource,
                indication = LocalIndication.current,
            )
            .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 0.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier.padding(top = 2.dp).size(32.dp)
                .background(colors.surfaceContainerHighest.copy(alpha = 0.55f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            ModelAIIcon(
                modelId = model.modelId,
                displayName = model.displayName,
                providerName = providerSetting.name,
                modifier = Modifier.size(24.dp),
            )
        }

        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = model.displayName.ifBlank { model.modelId },
                    style = titleStyle,
                    color = colors.onSurface,
                    fontWeight = if (select) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (select) {
                    Icon(HugeIcons.Tick02, null, Modifier.size(17.dp), tint = colors.primary)
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Column(
                    Modifier.weight(1f).padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (providerSetting.name.isNotBlank()) {
                            Text(
                                text = providerSetting.name,
                                style = detailStyle,
                                color = colors.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (model.type != pickerType) {
                            Text(
                                text = stringResource(modelTypeLabel(model.type)),
                                style = detailStyle,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                    ModelPickerCapabilities(model)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    tail()
                    dragHandle?.invoke(this)
                }
            }
        }
    }
}

@Composable
private fun ModelPickerCapabilities(model: Model, modifier: Modifier = Modifier) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    val showModalities = model.inputModalities.any { it != Modality.TEXT } ||
        model.outputModalities.any { it != Modality.TEXT }
    if (!showModalities && model.abilities.isEmpty()) return

    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (showModalities) {
            model.inputModalities.fastForEach { ModelPickerModalityIcon(it, tint) }
            Icon(HugeIcons.ArrowRight01, null, Modifier.size(11.dp), tint = tint)
            model.outputModalities.fastForEach { ModelPickerModalityIcon(it, tint) }
        }
        model.abilities.fastForEach { ability ->
            when (ability) {
                ModelAbility.TOOL -> Icon(
                    HugeIcons.Tools, stringResource(R.string.model_picker_tool_capability),
                    Modifier.size(13.dp), tint = tint,
                )
                ModelAbility.REASONING -> Icon(
                    painterResource(R.drawable.deepthink), stringResource(R.string.model_picker_reasoning_capability),
                    Modifier.size(13.dp), tint = tint,
                )
            }
        }
    }
}

@Composable
private fun ModelPickerModalityIcon(modality: Modality, tint: Color) {
    val icon = when (modality) {
        Modality.TEXT -> HugeIcons.Text
        Modality.IMAGE -> HugeIcons.Image03
        Modality.AUDIO -> HugeIcons.MusicNote03
        Modality.VIDEO -> HugeIcons.Video01
    }
    Icon(icon, contentDescription = null, modifier = Modifier.size(13.dp), tint = tint)
}

private fun modelTypeLabel(type: ModelType): Int = when (type) {
    ModelType.CHAT -> R.string.setting_provider_page_chat_model
    ModelType.EMBEDDING -> R.string.setting_provider_page_embedding_model
    ModelType.IMAGE -> R.string.setting_provider_page_image_model
    ModelType.VIDEO -> R.string.setting_provider_page_video_model
}

@Composable
fun ModelTypeTag(model: Model) {
    Tag(
        type = TagType.DEFAULT
    ) {
        Text(
            text = stringResource(modelTypeLabel(model.type))
        )
    }
}

@Composable
fun ModelModalityTag(model: Model) {
    Tag(
        type = TagType.DEFAULT
    ) {
        model.inputModalities.fastForEach { modality ->
            Icon(
                imageVector = when (modality) {
                    Modality.TEXT -> HugeIcons.Text
                    Modality.IMAGE -> HugeIcons.Image03
                    Modality.AUDIO -> HugeIcons.MusicNote03
                    Modality.VIDEO -> HugeIcons.Video01
                },
                contentDescription = null,
                modifier = Modifier
                    .size(LocalTextStyle.current.lineHeight.toDp())
                    .padding(1.dp)
            )
        }
        Icon(
            imageVector = HugeIcons.ArrowRight01,
            contentDescription = null,
            modifier = Modifier.size(LocalTextStyle.current.lineHeight.toDp())
        )
        model.outputModalities.fastForEach { modality ->
            Icon(
                imageVector = when (modality) {
                    Modality.TEXT -> HugeIcons.Text
                    Modality.IMAGE -> HugeIcons.Image03
                    Modality.AUDIO -> HugeIcons.MusicNote03
                    Modality.VIDEO -> HugeIcons.Video01
                },
                contentDescription = null,
                modifier = Modifier
                    .size(LocalTextStyle.current.lineHeight.toDp())
                    .padding(1.dp)
            )
        }
    }
}

@Composable
fun ModelAbilityTag(model: Model) {
    model.abilities.fastForEach { ability ->
        when (ability) {
            ModelAbility.TOOL -> {
                Tag(
                    type = TagType.DEFAULT
                ) {
                    Icon(
                        imageVector = HugeIcons.Tools,
                        contentDescription = null,
                        modifier = Modifier.size(LocalTextStyle.current.lineHeight.toDp())
                    )
                }
            }

            ModelAbility.REASONING -> {
                Tag(
                    type = TagType.DEFAULT
                ) {
                    Icon(
                        painter = painterResource(R.drawable.deepthink),
                        contentDescription = null,
                        modifier = Modifier.size(LocalTextStyle.current.lineHeight.toDp()),
                    )
                }
            }
        }
    }
}
