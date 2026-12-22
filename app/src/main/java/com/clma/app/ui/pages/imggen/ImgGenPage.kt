package com.clma.app.ui.pages.imggen

import com.clma.app.utils.userMessage
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import coil3.compose.AsyncImage
import com.dokar.sonner.ToastType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.clma.ai.provider.ModelType
import com.clma.ai.ui.ImageAspectRatio
import com.clma.common.android.appTempFolder
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.ArrowUp02
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Colors
import me.rerere.hugeicons.stroke.Copy01
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.FloppyDisk
import me.rerere.hugeicons.stroke.Image03
import me.rerere.hugeicons.stroke.Tools
import com.clma.app.ui.hooks.rememberSyncedTextField
import com.clma.app.R
import com.clma.app.data.datastore.Settings
import com.clma.app.data.files.FileUtils
import com.clma.app.data.files.FilesManager
import com.clma.app.ui.components.ai.ModelSelector
import com.clma.app.ui.components.nav.BackButton
import com.clma.app.ui.components.ui.FormItem
import com.clma.app.ui.components.ui.ImagePreviewDialog
import com.clma.app.ui.components.ui.OutlinedNumberInput
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.SettingsSegment
import com.clma.app.ui.theme.SettingsSegmentedRow
import com.clma.app.ui.theme.SettingsTab
import com.clma.app.ui.theme.SettingsTabBar
import com.clma.app.ui.theme.SettingsTopBar
import com.clma.app.utils.ImageUtils
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import java.io.File
import kotlin.uuid.Uuid

@Composable
fun ImageGenPage(
    modifier: Modifier = Modifier,
    vm: ImgGenVM = koinViewModel()
) {
    val pagerState = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()

    val isGenerating by vm.isGenerating.collectAsStateWithLifecycle()
    var showCancelDialog by remember { mutableStateOf(false) }
    BackHandler(isGenerating) {
        showCancelDialog = true
    }
    if (showCancelDialog) {
        CancelDialog(
            onDismiss = { showCancelDialog = false },
            onConfirm = {
                showCancelDialog = false
                vm.cancelGeneration()
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            SettingsTopBar(
                title = {
                    Text(stringResource(R.string.imggen_page_title))
                },
                navigationIcon = {
                    BackButton()
                },
                actions = {
                    IconButton(onClick = vm::startNewSession) {
                        Icon(
                            imageVector = HugeIcons.Add01,
                            contentDescription = stringResource(R.string.accessibility_new_session)
                        )
                    }
                }
            )
        },
        bottomBar = {
            BottomBar(pagerState, scope)
        },
    ) { innerPadding ->
        HorizontalPager(
            state = pagerState,
            modifier = modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) { page ->
            when (page) {
                0 -> ImageGenScreen(vm = vm)
                1 -> ImageGalleryScreen(vm = vm, isActive = pagerState.currentPage == 1)
            }
        }
    }
}

@Composable
private fun CancelDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.imggen_page_cancel_generation_title)) },
        text = { Text(stringResource(R.string.imggen_page_cancel_generation_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.imggen_page_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.imggen_page_cancel))
            }
        }
    )
}

@Composable
private fun BottomBar(
    pagerState: PagerState,
    scope: CoroutineScope
) {
    SettingsTabBar {
        SettingsTab(
            selected = 0 == pagerState.currentPage,
            label = {
                Text(stringResource(R.string.imggen_page_title))
            },
            icon = {
                Icon(HugeIcons.Colors, null)
            },
            onClick = {
                scope.launch {
                    pagerState.animateScrollToPage(0)
                }
            }
        )

        SettingsTab(
            selected = 1 == pagerState.currentPage,
            label = {
                Text(stringResource(R.string.imggen_page_gallery))
            },
            icon = {
                Icon(HugeIcons.Image03, null)
            },
            onClick = {
                scope.launch {
                    pagerState.animateScrollToPage(1)
                }
            }
        )
    }
}

@Composable
private fun ImageGenScreen(
    vm: ImgGenVM,
) {
    val prompt by vm.prompt.collectAsStateWithLifecycle()
    val numberOfImages by vm.numberOfImages.collectAsStateWithLifecycle()
    val aspectRatio by vm.aspectRatio.collectAsStateWithLifecycle()
    val isGenerating by vm.isGenerating.collectAsStateWithLifecycle()
    val currentGeneratedImages by vm.currentGeneratedImages.collectAsStateWithLifecycle()
    val referenceImages by vm.referenceImages.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val settings by vm.settingsStore.settingsFlow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    var showSettingsSheet by remember { mutableStateOf(false) }
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)

    LaunchedEffect(error) {
        error?.let { errorMessage ->
            toaster.show(message = errorMessage, type = ToastType.Error)
            vm.clearError()
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .imePadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                (0 until minOf(2, currentGeneratedImages.size)).forEach { index ->
                    val image = currentGeneratedImages[index]
                    var showPreview by remember { mutableStateOf(false) }
                    AsyncImage(
                        model = File(image.filePath),
                        contentDescription = null,
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(SettingsDesign.CardShape)
                            .clickable { showPreview = true },
                        contentScale = ContentScale.Crop
                    )

                    if (showPreview) {
                        ImagePreviewDialog(
                            images = listOf(image.filePath),
                            onDismissRequest = { showPreview = false },
                        )
                    }
                }
            }
            if (isGenerating) {
                ContainedLoadingIndicator(
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
        InputBar(
            prompt = prompt,
            vm = vm,
            isGenerating = isGenerating,
            referenceImages = referenceImages,
            settings = settings,
            onShowSettings = { showSettingsSheet = true },
            modifier = Modifier
        )
    }

    if (showSettingsSheet) {
        SettingsBottomSheet(
            vm = vm,
            settings = settings,
            numberOfImages = numberOfImages,
            aspectRatio = aspectRatio,
            scope = scope,
            sheetState = sheetState,
            onDismiss = { showSettingsSheet = false }
        )
    }
}

@Composable
private fun InputBar(
    prompt: String,
    vm: ImgGenVM,
    isGenerating: Boolean,
    referenceImages: List<String>,
    settings: Settings,
    onShowSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val imagePickerLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { selectedUris ->
            if (selectedUris.isNotEmpty()) {
                scope.launch {
                    val paths = selectedUris.mapNotNull { uri ->
                        withContext(Dispatchers.IO) {
                            runCatching {
                                val bitmap = ImageUtils.loadOptimizedBitmap(context, uri, maxSize = 2048)
                                    ?: error(context.getString(R.string.ui_image_decode))
                                val pngBytes = FileUtils.compressBitmapToPng(bitmap)
                                bitmap.recycle()
                                val file = File(context.appTempFolder, "imggen_ref_${Uuid.random()}.png")
                                file.writeBytes(pngBytes)
                                file.absolutePath
                            }.getOrNull()
                        }
                    }
                    vm.addReferenceImages(paths)
                }
            }
        }

    GenerationComposer(modifier) {
        if (referenceImages.isNotEmpty()) {
            ReferenceImagesRow(
                images = referenceImages,
                onRemove = vm::removeReferenceImage
            )
        }

        // Local, IME-safe state; the collected StateFlow value lags a frame behind the IME.
        val promptField = rememberSyncedTextField(prompt, key = Unit, onValueChange = vm::updatePrompt)
        GenerationPromptField(
            value = promptField.value,
            onValueChange = promptField::onValueChange,
            hint = stringResource(R.string.imggen_page_prompt_placeholder),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModelSelector(
                modelId = settings.imageGenerationModelId,
                providers = settings.providers,
                type = ModelType.IMAGE,
                onlyIcon = true,
                onSelect = { model ->
                    scope.launch {
                        vm.settingsStore.update { oldSettings ->
                            oldSettings.copy(imageGenerationModelId = model.id)
                        }
                    }
                }
            )

            IconButton(
                onClick = onShowSettings
            ) {
                Icon(HugeIcons.Tools, null)
            }

            IconButton(
                onClick = { imagePickerLauncher.launch("image/*") }
            ) {
                Icon(
                    imageVector = HugeIcons.Add01,
                    contentDescription = stringResource(R.string.accessibility_add_reference_image)
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            val canSend = prompt.isNotBlank()
            Surface(
                onClick = {
                    if (!isGenerating) {
                        if (referenceImages.isEmpty()) {
                            vm.generateImage()
                        } else {
                            vm.editImage()
                        }
                    } else {
                        vm.cancelGeneration()
                    }
                },
                enabled = isGenerating || canSend,
                modifier = Modifier.size(40.dp),
                shape = CircleShape,
                color = when {
                    isGenerating -> MaterialTheme.colorScheme.errorContainer
                    !canSend -> MaterialTheme.colorScheme.surfaceContainerHigh
                    else -> MaterialTheme.colorScheme.primary
                },
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isGenerating) HugeIcons.Cancel01 else HugeIcons.ArrowUp02,
                        contentDescription = stringResource(R.string.imggen_page_generate_image),
                        tint = when {
                            isGenerating -> MaterialTheme.colorScheme.onErrorContainer
                            !canSend -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            else -> MaterialTheme.colorScheme.onPrimary
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ReferenceImagesRow(
    images: List<String>,
    onRemove: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        images.forEach { image ->
            Surface(
                modifier = Modifier.size(56.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Box {
                    AsyncImage(
                        model = File(image),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )

                    Surface(
                        onClick = { onRemove(image) },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(3.dp)
                            .size(20.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = HugeIcons.Delete01,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.inverseOnSurface,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImageGalleryScreen(
    vm: ImgGenVM,
    isActive: Boolean,
) {
    val generatedImages = vm.generatedImages.collectAsLazyPagingItems()
    val context = LocalContext.current
    val filesManager: FilesManager = koinInject()
    @Suppress("DEPRECATION")  // LocalClipboard requires a suspend-friendly callsite refactor
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val pullToRefreshState = rememberPullToRefreshState()
    var selectionMode by remember { mutableStateOf(false) }
    var selectedImages by remember { mutableStateOf<Map<Int, GeneratedImage>>(emptyMap()) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }

    fun clearSelection() {
        selectionMode = false
        selectedImages = emptyMap()
        showDeleteDialog = false
    }

    fun toggleSelection(image: GeneratedImage) {
        if (!isDeleting) {
            selectedImages = if (image.id in selectedImages) {
                selectedImages - image.id
            } else {
                selectedImages + (image.id to image)
            }
        }
    }

    BackHandler(enabled = isActive && selectionMode) {
        if (!isDeleting) clearSelection()
    }
    LaunchedEffect(isActive) {
        if (!isActive && !isDeleting) clearSelection()
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.imggen_page_delete_images_title)) },
            text = { Text(stringResource(R.string.imggen_page_delete_images_message, selectedImages.size)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    isDeleting = true
                    val images = selectedImages.values.toList()
                    scope.launch {
                        try {
                            val failed = vm.deleteImages(images)
                            selectedImages = failed.associateBy { it.id }
                            selectionMode = failed.isNotEmpty()
                            toaster.show(
                                message = if (failed.isEmpty()) context.getString(R.string.imggen_page_delete_images_success, images.size)
                                else context.getString(
                                    R.string.imggen_page_delete_images_failed,
                                    images.size - failed.size,
                                    failed.size
                                ),
                                type = if (failed.isEmpty()) ToastType.Success else ToastType.Error
                            )
                        } finally {
                            isDeleting = false
                        }
                    }
                }) { Text(stringResource(R.string.imggen_page_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text(stringResource(R.string.imggen_page_cancel)) }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (selectionMode) {
            GenerationSelectionBar(
                summary = if (isDeleting) stringResource(R.string.imggen_page_deleting)
                    else stringResource(R.string.imggen_page_selected_count, selectedImages.size),
                cancelText = stringResource(R.string.imggen_page_cancel),
                deleteText = stringResource(R.string.imggen_page_delete),
                onCancel = { clearSelection() },
                onDelete = { showDeleteDialog = true },
                canCancel = !isDeleting,
                canDelete = selectedImages.isNotEmpty() && !isDeleting,
            )
        }

        PullToRefreshBox(
            isRefreshing = false,
            onRefresh = { generatedImages.refresh() },
            state = pullToRefreshState
        ) {
            if (generatedImages.itemCount == 0) {
                GenerationGalleryEmpty(
                    icon = HugeIcons.Image03,
                    title = stringResource(R.string.imggen_page_no_generated_images),
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(SettingsDesign.PageInset),
                    horizontalArrangement = Arrangement.spacedBy(SettingsDesign.GroupGap),
                    verticalArrangement = Arrangement.spacedBy(SettingsDesign.GroupGap),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(
                        count = generatedImages.itemCount,
                        key = generatedImages.itemKey { it.id },
                        contentType = generatedImages.itemContentType { "GeneratedImage" }
                    ) { index ->
                        val image = generatedImages[index]
                        image?.let {
                            var showPreview by remember { mutableStateOf(false) }

                            Card(
                                shape = SettingsDesign.CardShape,
                                colors = CardDefaults.cardColors(containerColor = SettingsDesign.card()),
                                modifier = Modifier.fillMaxWidth().combinedClickable(
                                    onClick = {
                                        if (selectionMode) toggleSelection(it) else showPreview = true
                                    },
                                    onLongClick = {
                                        if (!isDeleting) {
                                            selectionMode = true
                                            selectedImages = selectedImages + (it.id to it)
                                        }
                                    },
                                    onLongClickLabel = stringResource(R.string.imggen_page_select_image)
                                ),
                                border = if (it.id in selectedImages) {
                                    BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                                } else null
                            ) {
                                Column {
                                    Box {
                                        AsyncImage(
                                            model = File(it.filePath),
                                            contentDescription = null,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(1f),
                                            contentScale = ContentScale.Crop
                                        )
                                        if (selectionMode) {
                                            Checkbox(
                                                checked = it.id in selectedImages,
                                                onCheckedChange = { _ -> toggleSelection(it) },
                                                enabled = !isDeleting,
                                                modifier = Modifier.align(Alignment.TopEnd)
                                            )
                                        }
                                    }

                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Column {
                                            Text(
                                                text = it.model,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = it.prompt.take(20) + if (it.prompt.length > 20) "..." else "",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2
                                            )
                                        }

                                        if (!selectionMode) Row {
                                            IconButton(
                                                onClick = {
                                                    clipboardManager.setText(AnnotatedString(it.prompt))
                                                    toaster.show(
                                                        message = "Prompt copied to clipboard",
                                                        type = ToastType.Success
                                                    )
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    imageVector = HugeIcons.Copy01,
                                                    contentDescription = stringResource(R.string.accessibility_copy_prompt),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }

                                            IconButton(
                                                onClick = {
                                                    scope.launch {
                                                        if (!File(it.filePath).exists()) {
                                                            toaster.show(
                                                                message = context.getString(R.string.imggen_page_image_missing),
                                                                type = ToastType.Error
                                                            )
                                                            return@launch
                                                        }
                                                        try {
                                                            filesManager.saveMessageImage(context, "file://${it.filePath}")
                                                            toaster.show(
                                                                message = context.getString(R.string.imggen_page_image_saved_success),
                                                                type = ToastType.Success
                                                            )
                                                        } catch (e: Exception) {
                                                            toaster.show(
                                                                message = context.getString(
                                                                    R.string.imggen_page_save_failed,
                                                                    e.userMessage(context)
                                                                ),
                                                                type = ToastType.Error
                                                            )
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    imageVector = HugeIcons.FloppyDisk,
                                                    contentDescription = stringResource(R.string.imggen_page_save),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }

                                            IconButton(
                                                onClick = { vm.deleteImage(it) },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    imageVector = HugeIcons.Delete01,
                                                    contentDescription = stringResource(R.string.imggen_page_delete),
                                                    modifier = Modifier.size(16.dp),
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (showPreview) {
                                ImagePreviewDialog(
                                    images = listOf(it.filePath),
                                    onDismissRequest = { showPreview = false }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsBottomSheet(
    vm: ImgGenVM,
    settings: Settings,
    numberOfImages: Int,
    aspectRatio: ImageAspectRatio,
    scope: CoroutineScope,
    sheetState: SheetState,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        shape = SettingsDesign.CardShape,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SettingsDesign.PageInset, vertical = 8.dp)
                .imePadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(SettingsDesign.GroupGap)
        ) {
            Text(
                text = stringResource(R.string.imggen_page_settings_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            GenerationOptionsGroup {
                FormItem(
                    label = { Text(stringResource(R.string.imggen_page_model_selection)) },
                    description = { Text(stringResource(R.string.imggen_page_model_selection_desc)) }
                ) {
                    ModelSelector(
                        modelId = settings.imageGenerationModelId,
                        providers = settings.providers,
                        type = ModelType.IMAGE,
                        onlyIcon = false,
                        onSelect = { model ->
                            scope.launch {
                                vm.settingsStore.update { oldSettings ->
                                    oldSettings.copy(imageGenerationModelId = model.id)
                                }
                            }
                        }
                    )
                }

                GenerationOptionDivider()
                FormItem(
                    label = { Text(stringResource(R.string.imggen_page_generation_count)) },
                    description = { Text(stringResource(R.string.imggen_page_generation_count_desc)) }
                ) {
                    OutlinedNumberInput(
                        value = numberOfImages,
                        onValueChange = vm::updateNumberOfImages,
                        modifier = Modifier.width(120.dp)
                    )
                }

                GenerationOptionDivider()
                FormItem(
                    label = { Text(stringResource(R.string.imggen_page_aspect_ratio)) },
                    description = { Text(stringResource(R.string.imggen_page_aspect_ratio_desc)) }
                ) {
                    SettingsSegmentedRow {
                        ImageAspectRatio.entries.forEach { ratio ->
                            SettingsSegment(
                                selected = aspectRatio == ratio,
                                onClick = { vm.updateAspectRatio(ratio) },
                                label = {
                                    Text(
                                        stringResource(
                                            when (ratio) {
                                                ImageAspectRatio.SQUARE -> R.string.imggen_page_aspect_ratio_square
                                                ImageAspectRatio.LANDSCAPE -> R.string.imggen_page_aspect_ratio_landscape
                                                ImageAspectRatio.PORTRAIT -> R.string.imggen_page_aspect_ratio_portrait
                                            }
                                        )
                                    )
                                }
                            )
                        }
                    }
                }

            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}


/** Shared chrome for the two standalone generation canvases, not the chat composer. */
@Composable
internal fun GenerationComposer(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SettingsDesign.CardShape,
        color = SettingsDesign.card(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) { content() }
    }
}

@Composable
internal fun GenerationPromptField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    hint: String,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(hint) },
        modifier = Modifier.fillMaxWidth().heightIn(max = 140.dp),
        minLines = 1,
        maxLines = 5,
        shape = SettingsDesign.SearchShape,
        textStyle = MaterialTheme.typography.bodyMedium,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
internal fun GenerationOptionsGroup(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = SettingsDesign.CardShape,
        color = SettingsDesign.card(),
    ) {
        Column(
            modifier = Modifier.padding(SettingsDesign.RowInset),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { content() }
    }
}

@Composable
internal fun GenerationOptionDivider() {
    HorizontalDivider(color = SettingsDesign.divider())
}


@Composable
internal fun GenerationSelectionBar(
    summary: String,
    cancelText: String,
    deleteText: String,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    canCancel: Boolean = true,
    canDelete: Boolean = true,
) {
    Surface(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = SettingsDesign.PageInset, vertical = 8.dp),
        shape = SettingsDesign.CardShape,
        color = SettingsDesign.card(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onCancel, enabled = canCancel) { Text(cancelText) }
            Text(
                text = summary,
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                color = SettingsDesign.primary(),
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDelete, enabled = canDelete) {
                Text(deleteText, color = if (canDelete) MaterialTheme.colorScheme.error else Color.Unspecified)
            }
        }
    }
}

@Composable
internal fun GenerationGalleryEmpty(icon: ImageVector, title: String) {
    val tint = SettingsDesign.badgeTint(0)
    Box(
        modifier = Modifier.fillMaxSize().padding(SettingsDesign.PageInset),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(shape = SettingsDesign.SearchShape, color = tint.copy(alpha = 0.14f)) {
                Box(modifier = Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = SettingsDesign.secondary(),
            )
        }
    }
}
