package com.clma.app.ui.pages.setting

import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Package01
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.Refresh03
import me.rerere.hugeicons.stroke.Tools
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Image03
import me.rerere.hugeicons.stroke.MusicNote03
import me.rerere.hugeicons.stroke.Text
import me.rerere.hugeicons.stroke.Video01
import me.rerere.hugeicons.stroke.Share01
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.Tick02
import me.rerere.hugeicons.stroke.CheckmarkSquare02
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Settings03
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.util.fastForEach
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FloatingToolbarDefaults.ScreenOffset
import androidx.compose.material3.FloatingToolbarDefaults.floatingToolbarVerticalNestedScroll
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.clma.app.ui.theme.SettingsTabBar
import com.clma.app.ui.theme.SettingsTab
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import com.clma.app.ui.theme.SettingsScrollingTabs
import com.clma.app.ui.theme.SettingsSegment
import com.clma.app.ui.theme.SettingsSegmentedRow
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import com.clma.app.ui.theme.SettingsSwitch as Switch
import com.clma.app.ui.theme.SettingsScrollingTab
import androidx.compose.material3.Text
import com.clma.app.ui.theme.SettingsTopBar
import com.clma.app.ui.theme.SettingsDesign
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dokar.sonner.ToastType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.ai.provider.BuiltInTools
import com.clma.ai.provider.supportsNativeWebSearch
import com.clma.ai.provider.Modality
import com.clma.ai.provider.Model
import com.clma.ai.provider.ModelAbility
import com.clma.ai.provider.ModelType
import com.clma.ai.provider.ProviderManager
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.registry.ContextWindowCatalog
import com.clma.ai.registry.ModelRegistry
import com.clma.ai.provider.reportedContextLength
import com.clma.ai.provider.withRefreshedContextWindows
import com.clma.app.R
import com.clma.app.ui.components.ai.ModelAbilityTag
import com.clma.app.ui.components.ai.ModelModalityTag
import com.clma.app.ui.components.ai.ProviderBalanceDisplayMode
import com.clma.app.ui.components.ai.ProviderBalanceText
import com.clma.app.ui.components.nav.BackButton
import com.clma.app.ui.components.ui.AutoAIIcon
import com.clma.app.ui.components.ui.ShareSheet
import com.clma.app.ui.components.ui.SiliconFlowPowerByIcon
import com.clma.app.ui.components.ui.Tag
import com.clma.app.ui.components.ui.rememberShareSheetState
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.hooks.useEditState
import com.clma.app.ui.pages.assistant.detail.CustomBodies
import com.clma.app.ui.pages.assistant.detail.CustomHeaders
import com.clma.app.ui.pages.setting.components.ProviderConfigure
import com.clma.app.ui.pages.setting.components.rememberProviderDrafts
import com.clma.app.ui.pages.setting.components.rememberProviderDestinationGate
import com.clma.app.ui.pages.setting.components.ProviderFilledTextField
import com.clma.app.ui.components.miuix.MiuixInlineSearchBar
import com.clma.app.ui.pages.setting.components.CodexProviderConfigure
import com.clma.app.ui.pages.setting.components.GeminiProviderConfigure
import com.clma.app.ui.pages.setting.components.GrokProviderConfigure
import com.clma.app.ui.pages.setting.components.ProviderConnectionTester
import com.clma.app.ui.pages.setting.components.SettingProviderBalanceOption
import com.clma.app.ui.pages.setting.components.isUsingDefaultBaseUrl
import com.clma.app.ui.pages.setting.components.ProviderCatalogSnapshot
import com.clma.app.ui.pages.setting.components.sameCatalogInputs
import com.clma.app.ui.pages.setting.components.resetBaseUrlToDefault
import com.clma.app.ui.pages.setting.components.ProviderFormCard
import com.clma.app.ui.pages.setting.components.ProviderFormAction
import com.clma.app.utils.plus
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.uuid.Uuid
import com.clma.app.ui.pages.setting.components.ModelPricingPage

@Composable
fun SettingProviderDetailPage(id: Uuid, vm: SettingVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val navController = LocalNavController.current
    val provider = settings.providers.find { it.id == id } ?: return
    val pager = rememberPagerState { 3 }
    val catalog = remember(provider.id) { ProviderCatalogState() }
    val toaster = LocalToaster.current
    val context = LocalContext.current

    // 模型列表：多选批量删除 / 一键清空
    var modelSelectionMode by rememberSaveable(provider.id) { mutableStateOf(false) }
    var selectedModelIds by remember(provider.id) { mutableStateOf(emptySet<Uuid>()) }
    var showClearAllModelsDialog by remember { mutableStateOf(false) }
    var showDeleteSelectedModelsDialog by remember { mutableStateOf(false) }
    val exitModelSelection = {
        modelSelectionMode = false
        selectedModelIds = emptySet()
    }

    val onEdit = { newProvider: ProviderSetting ->
        val newSettings = settings.copy(
            providers = settings.providers.map {
                if (newProvider.id == it.id) {
                    newProvider
                } else {
                    it
                }
            }
        )
        vm.updateSettings(newSettings)
    }
    val onDelete = {
        val newSettings = settings.copy(
            providers = settings.providers - provider
        )
        vm.updateSettings(newSettings)
        navController.popBackStack()
    }

    Scaffold(
        containerColor = settingsPageContainerColor(),
        topBar = {
            SettingsTopBar(
                navigationIcon = {
                    BackButton()
                },

                title = {
                    if (modelSelectionMode && pager.currentPage == 1) {
                        Text(
                            text = stringResource(
                                R.string.setting_provider_page_selected_models_count,
                                selectedModelIds.size
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AutoAIIcon(provider.name, modifier = Modifier.size(22.dp))
                            Text(text = provider.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                },
                actions = {
                    if (
                        !modelSelectionMode &&
                        provider !is ProviderSetting.Codex &&
                        provider !is ProviderSetting.Grok &&
                        provider !is ProviderSetting.GeminiOAuth
                    ) {
                        val shareSheetState = rememberShareSheetState()
                        ShareSheet(shareSheetState)
                        IconButton(
                            onClick = {
                                shareSheetState.show(provider)
                            }
                        ) {
                            Icon(HugeIcons.Share01, null)
                        }
                    }
                    if (pager.currentPage == 1 && provider.models.isNotEmpty()) {
                        val allSelected = selectedModelIds.size == provider.models.size
                        if (modelSelectionMode) {
                            IconButton(
                                onClick = {
                                    selectedModelIds = if (allSelected) {
                                        emptySet()
                                    } else {
                                        provider.models.map { it.id }.toSet()
                                    }
                                }
                            ) {
                                Icon(
                                    HugeIcons.Tick02,
                                    stringResource(
                                        if (allSelected) R.string.setting_provider_page_unselect_all
                                        else R.string.setting_provider_page_select_all_models
                                    )
                                )
                            }
                            IconButton(
                                onClick = { showDeleteSelectedModelsDialog = true },
                                enabled = selectedModelIds.isNotEmpty()
                            ) {
                                Icon(
                                    HugeIcons.Delete01,
                                    stringResource(R.string.setting_provider_page_delete_selected_models)
                                )
                            }
                            IconButton(onClick = { exitModelSelection() }) {
                                Icon(HugeIcons.Cancel01, stringResource(R.string.cancel))
                            }
                        } else {
                            IconButton(onClick = { modelSelectionMode = true }) {
                                Icon(
                                    HugeIcons.CheckmarkSquare02,
                                    stringResource(R.string.setting_provider_page_select_models)
                                )
                            }
                            IconButton(onClick = { showClearAllModelsDialog = true }) {
                                Icon(
                                    HugeIcons.Delete01,
                                    stringResource(R.string.setting_provider_page_clear_all_models)
                                )
                            }
                        }
                    }
                }
            )
        },
        bottomBar = { ProviderDetailTabs(pager) }
    ) {
        HorizontalPager(
            state = pager,
            modifier = Modifier
                .padding(it)
                .consumeWindowInsets(it)
                .fillMaxSize()
                .clipToBounds()
        ) { page ->
            when (page) {
                0 -> {
                    SettingProviderConfigPage(
                        provider = provider,
                        onEdit = {
                            onEdit(it)
                            toaster.show(
                                context.getString(R.string.setting_provider_page_save_success),
                                type = ToastType.Success
                            )
                        },
                        onDelete = {
                            onDelete()
                        }
                    )
                }

                1 -> {
                    SettingProviderModelPage(
                        provider = provider,
                        catalog = catalog,
                        onEdit = onEdit,
                        selectionMode = modelSelectionMode,
                        selectedModelIds = selectedModelIds,
                        onToggleSelection = { modelId ->
                            selectedModelIds = if (modelId in selectedModelIds) {
                                selectedModelIds - modelId
                            } else {
                                selectedModelIds + modelId
                            }
                        },
                        onSelectAll = {
                            selectedModelIds = provider.models.map { it.id }.toSet()
                        },
                        onClearSelection = {
                            selectedModelIds = emptySet()
                        },
                        onRequestDeleteSelected = {
                            showDeleteSelectedModelsDialog = true
                        },
                        onExitSelection = { exitModelSelection() },
                    )
                }

                2 -> {
                    SettingProviderAdvancedPage(
                        provider = provider,
                        onEdit = onEdit
                    )
                }
            }
        }
    }

    if (showClearAllModelsDialog) {
        AppAlertDialog(
            onDismissRequest = { showClearAllModelsDialog = false },
            title = { Text(stringResource(R.string.confirm_delete)) },
            text = {
                Text(
                    stringResource(
                        R.string.setting_provider_page_clear_all_models_dialog_text,
                        provider.models.size
                    )
                )
            },
            dismissButton = {
                DialogSecondaryButton(onClick = { showClearAllModelsDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
            confirmButton = {
                DialogPrimaryButton(
                    destructive = true,
                    onClick = {
                        showClearAllModelsDialog = false
                        exitModelSelection()
                        onEdit(provider.copyProvider(models = emptyList()))
                    }
                ) {
                    Text(stringResource(R.string.delete))
                }
            }
        )
    }

    if (showDeleteSelectedModelsDialog) {
        AppAlertDialog(
            onDismissRequest = { showDeleteSelectedModelsDialog = false },
            title = { Text(stringResource(R.string.confirm_delete)) },
            text = {
                Text(
                    stringResource(
                        R.string.setting_provider_page_delete_selected_models_dialog_text,
                        selectedModelIds.size
                    )
                )
            },
            dismissButton = {
                DialogSecondaryButton(onClick = { showDeleteSelectedModelsDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
            confirmButton = {
                DialogPrimaryButton(
                    destructive = true,
                    onClick = {
                        val deleting = selectedModelIds
                        showDeleteSelectedModelsDialog = false
                        exitModelSelection()
                        onEdit(
                            provider.copyProvider(
                                models = provider.models.filterNot { it.id in deleting }
                            )
                        )
                    }
                ) {
                    Text(stringResource(R.string.delete))
                }
            }
        )
    }
}

@Composable
internal fun ProviderDetailTabs(pager: PagerState) {
    // Taps are selections, not gestures. Snap to the target without exposing a sliding
    // intermediate page or a full-cell press overlay; users can still swipe the pager.
    SettingsTabBar {
        SettingsTab(
            selected = pager.currentPage == 0,
            label = { Text(stringResource(R.string.setting_provider_page_configuration)) },
            icon = { Icon(HugeIcons.Tools, null) },
            onClick = { pager.requestScrollToPage(0) },
            showPressOverlay = false,
        )
        SettingsTab(
            selected = pager.currentPage == 1,
            label = { Text(stringResource(R.string.setting_provider_page_models)) },
            icon = { Icon(HugeIcons.Package01, null) },
            onClick = { pager.requestScrollToPage(1) },
            showPressOverlay = false,
        )
        SettingsTab(
            selected = pager.currentPage == 2,
            label = { Text(stringResource(R.string.setting_provider_page_advanced_settings)) },
            icon = { Icon(HugeIcons.Settings03, null) },
            onClick = { pager.requestScrollToPage(2) },
            showPressOverlay = false,
        )
    }
}

@Composable
private fun SettingProviderConfigPage(
    provider: ProviderSetting,
    onEdit: (ProviderSetting) -> Unit,
    onDelete: () -> Unit
) {
    if (provider is ProviderSetting.Codex) {
        CodexProviderConfigure(
            provider = provider,
            onEdit = onEdit,
        )
        return
    }
    if (provider is ProviderSetting.Grok) {
        GrokProviderConfigure(
            provider = provider,
            onEdit = onEdit,
        )
        return
    }
    if (provider is ProviderSetting.GeminiOAuth) {
        GeminiProviderConfigure(
            provider = provider,
            onEdit = onEdit,
        )
        return
    }
    var internalProvider by remember(provider) { mutableStateOf(provider) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showResetAddress by remember { mutableStateOf(false) }
    var balancePreview by remember(provider) { mutableStateOf<ProviderSetting?>(null) }
    val drafts = rememberProviderDrafts()
    val localEdit: (ProviderSetting) -> Unit = {
        internalProvider = it
        balancePreview = null
    }
    // Both the inline "apply address" action and the bottom Save share this confirmation.
    val gatedLocalEdit = rememberProviderDestinationGate(internalProvider, localEdit)
    val gatedSave = rememberProviderDestinationGate(internalProvider) { onEdit(it) }
    val toaster = LocalToaster.current
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ProviderConfigure(
            provider = internalProvider,
            drafts = drafts,
            onEdit = gatedLocalEdit,
        )

        if (internalProvider is ProviderSetting.OpenAI) {
            ProviderFormCard {
                SettingProviderBalanceOption(
                    provider = internalProvider,
                    balanceOption = internalProvider.balanceOption,
                    onEdit = { internalProvider = internalProvider.copyProvider(balanceOption = it) },
                )
                ProviderFormAction(stringResource(R.string.provider_balance_test), onClick = { balancePreview = internalProvider })
            }
            ProviderBalanceText(
                providerSetting = balancePreview ?: provider,
                style = MaterialTheme.typography.labelSmall,
                allowRefresh = true,
                displayMode = ProviderBalanceDisplayMode.Card,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProviderConnectionTester(
                internalProvider = internalProvider,
            )

            Spacer(Modifier.weight(1f))

            if (!internalProvider.builtIn) {
                Surface(
                    onClick = { showDeleteDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(HugeIcons.Delete01, null, modifier = Modifier.size(18.dp))
                    }
                }
            }

            Surface(
                onClick = {
                    showResetAddress = true
                },
                enabled = !internalProvider.isUsingDefaultBaseUrl(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = HugeIcons.Refresh03,
                        contentDescription = stringResource(R.string.setting_model_page_reset_to_default),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Button(
                onClick = {
                    // Save commits an unapplied address draft first, so typing a new base URL
                    // and tapping Save no longer silently keeps the old one.
                    if (drafts.hasInvalid) {
                        toaster.show(
                            context.getString(R.string.provider_address_invalid),
                            type = ToastType.Error,
                        )
                        return@Button
                    }
                    val providerToSave: ProviderSetting = drafts.applyTo(internalProvider)
                    gatedSave(providerToSave.copyProvider(name = providerToSave.name.trim()))
                },
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(stringResource(R.string.setting_provider_page_save))
            }
        }

        // 硅基流动图标
        if (provider is ProviderSetting.OpenAI && provider.baseUrl.contains("siliconflow.cn")) {
            SiliconFlowPowerByIcon(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(vertical = 16.dp)
            )
        }
    }

    // Delete confirmation dialog
    if (showResetAddress) {
        AppAlertDialog(
            onDismissRequest = { showResetAddress = false },
            title = { Text(stringResource(R.string.setting_model_page_reset_to_default)) },
            text = { Text(stringResource(R.string.provider_destination_change_warning)) },
            confirmButton = {
                DialogPrimaryButton(onClick = {
                    internalProvider = internalProvider.resetBaseUrlToDefault()
                    balancePreview = null
                    showResetAddress = false
                }) { Text(stringResource(R.string.provider_destination_apply)) }
            },
            dismissButton = {
                DialogSecondaryButton(onClick = { showResetAddress = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (showDeleteDialog) {
        AppAlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = {
                Text(stringResource(R.string.confirm_delete))
            },
            text = {
                Text(stringResource(R.string.setting_provider_page_delete_dialog_text))
            },
            dismissButton = {
                DialogSecondaryButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
            confirmButton = {
                DialogPrimaryButton(
                    destructive = true,
                    onClick = {
                        showDeleteDialog = false
                        onDelete()
                    }
                ) {
                    Text(stringResource(R.string.delete))
                }
            }
        )
    }
}

@Composable
private fun SettingProviderModelPage(
    provider: ProviderSetting,
    catalog: ProviderCatalogState,
    onEdit: (ProviderSetting) -> Unit,
    selectionMode: Boolean,
    selectedModelIds: Set<Uuid>,
    onToggleSelection: (Uuid) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onRequestDeleteSelected: () -> Unit,
    onExitSelection: () -> Unit,
) {
    ModelList(
        providerSetting = provider,
        catalog = catalog,
        onUpdateProvider = onEdit,
        selectionMode = selectionMode,
        selectedModelIds = selectedModelIds,
        onToggleSelection = onToggleSelection,
        onSelectAll = onSelectAll,
        onClearSelection = onClearSelection,
        onRequestDeleteSelected = onRequestDeleteSelected,
        onExitSelection = onExitSelection,
    )
}

@Composable
private fun SettingProviderAdvancedPage(
    provider: ProviderSetting,
    onEdit: (ProviderSetting) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ProviderFormCard {
            CustomHeaders(
                headers = provider.customHeaders,
                onUpdate = { headers -> onEdit(provider.copyProvider(customHeaders = headers)) },
            )
        }
    }
}

private class ProviderCatalogState {
    var snapshot by mutableStateOf(ProviderCatalogSnapshot())
    var loading by mutableStateOf(false)
}

@Composable
private fun ModelList(
    providerSetting: ProviderSetting,
    catalog: ProviderCatalogState,
    onUpdateProvider: (ProviderSetting) -> Unit,
    selectionMode: Boolean = false,
    selectedModelIds: Set<Uuid> = emptySet(),
    onToggleSelection: (Uuid) -> Unit = {},
    onSelectAll: () -> Unit = {},
    onClearSelection: () -> Unit = {},
    onRequestDeleteSelected: () -> Unit = {},
    onExitSelection: () -> Unit = {},
) {
    val providerManager = koinInject<ProviderManager>()
    val scope = rememberCoroutineScope()
    val modelList = catalog.snapshot.modelsFor(providerSetting)
    val failed = catalog.snapshot.failedFor(providerSetting)
    val latestProvider by rememberUpdatedState(providerSetting)
    val updateProvider by rememberUpdatedState(onUpdateProvider)
    fun refreshModels() {
        if (catalog.loading) return
        catalog.loading = true
        catalog.snapshot = catalog.snapshot.start()
        scope.launch {
            try {
                val fetched = providerManager.getProviderByType(providerSetting).listModels(providerSetting)
                catalog.snapshot = catalog.snapshot.success(providerSetting, fetched)
                val current = latestProvider
                if (current.id == providerSetting.id && sameCatalogInputs(providerSetting, current)) {
                    val updatedModels = current.models.withRefreshedContextWindows(fetched)
                    if (updatedModels != current.models) updateProvider(current.copyProvider(models = updatedModels))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A failing refresh never replaces the last success or exposes the provider error body.
                catalog.snapshot = catalog.snapshot.failure(providerSetting)
            } finally {
                catalog.loading = false
            }
        }
    }
    var expanded by rememberSaveable { mutableStateOf(true) }
    val lazyListState = rememberLazyListState()
    val reorderableLazyListState = rememberReorderableLazyListState(lazyListState) { from, to ->
        val first = providerSetting.models.indexOfFirst { it.id == from.key }
        val last = providerSetting.models.indexOfFirst { it.id == to.key }
        if (first >= 0 && last >= 0) onUpdateProvider(providerSetting.moveMove(first, last))
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .floatingToolbarVerticalNestedScroll(
                    expanded = expanded,
                    onExpand = { expanded = true },
                    onCollapse = { expanded = false },
                ),
            contentPadding = PaddingValues(16.dp) + PaddingValues(bottom = 128.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            state = lazyListState
        ) {
            if (!selectionMode) {
                item {
                    Column(Modifier.fillMaxWidth()) {
                        ProviderFormAction(
                            text = stringResource(if (catalog.loading) R.string.provider_catalog_refreshing else R.string.provider_catalog_refresh),
                            onClick = { refreshModels() }, enabled = !catalog.loading,
                        )
                        if (failed) Text(
                            stringResource(if (modelList.isEmpty()) R.string.provider_catalog_refresh_failed else R.string.provider_catalog_refresh_kept),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            // 模型列表
            if (providerSetting.models.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillParentMaxHeight(0.8f)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = stringResource(R.string.setting_provider_page_no_models),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(R.string.setting_provider_page_add_models_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
            } else {
                items(providerSetting.models, key = { it.id }) { item ->
                    ReorderableItem(
                        state = reorderableLazyListState,
                        key = item.id
                    ) { isDragging ->
                        ModelCard(
                            model = item,
                            onDelete = {
                                onUpdateProvider(providerSetting.delModel(item))
                            },
                            onEdit = { editedModel ->
                                onUpdateProvider(providerSetting.editModel(editedModel))
                            },
                            parentProvider = providerSetting,
                            selectionMode = selectionMode,
                            selected = item.id in selectedModelIds,
                            onToggleSelection = { onToggleSelection(item.id) },
                            modifier = Modifier
                                .then(
                                    if (selectionMode) Modifier
                                    else Modifier.longPressDraggableHandle()
                                )
                                .graphicsLayer {
                                    if (isDragging) {
                                        scaleX = 1.05f
                                        scaleY = 1.05f
                                    } else {
                                        scaleX = 1f
                                        scaleY = 1f
                                    }
                                },
                        )
                    }
                }
            }
        }
        if (selectionMode) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .offset(y = -ScreenOffset),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 6.dp,
                tonalElevation = 0.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.setting_provider_page_selected_models_count,
                            selectedModelIds.size,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val allSelected = selectedModelIds.size == providerSetting.models.size &&
                        providerSetting.models.isNotEmpty()
                    Surface(
                        onClick = { if (allSelected) onClearSelection() else onSelectAll() },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Text(
                            text = stringResource(
                                if (allSelected) R.string.setting_provider_page_unselect_all
                                else R.string.setting_provider_page_select_all_models
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                    Surface(
                        onClick = onRequestDeleteSelected,
                        enabled = selectedModelIds.isNotEmpty(),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                        contentColor = MaterialTheme.colorScheme.error,
                    ) {
                        Text(
                            text = stringResource(R.string.setting_provider_page_delete_selected_models),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                    Surface(
                        onClick = onExitSelection,
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Icon(
                            HugeIcons.Cancel01,
                            contentDescription = stringResource(R.string.cancel),
                            modifier = Modifier.padding(8.dp).size(18.dp),
                        )
                    }
                }
            }
        } else {
            HorizontalFloatingToolbar(
                expanded = expanded,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .offset(y = -ScreenOffset),
            ) {
                AddModelButton(
                    models = modelList,
                    catalogLoading = catalog.loading,
                    catalogFailed = failed,
                    onRefreshCatalog = ::refreshModels,
                    selectedModels = providerSetting.models,
                    onAddModel = {
                        onUpdateProvider(providerSetting.addModel(it))
                    },
                    onRemoveModel = {
                        onUpdateProvider(providerSetting.delModel(it))
                    },
                    expanded = expanded,
                    parentProvider = providerSetting,
                    onUpdateProvider = onUpdateProvider,
                )
            }
        }
    }
}

@Composable
private fun ModelSettingsForm(
    model: Model,
    onModelChange: (Model) -> Unit,
    isEdit: Boolean,
    parentProvider: ProviderSetting? = null
) {
    val pagerState = rememberPagerState { 4 }
    val scope = rememberCoroutineScope()

    fun setModelId(id: String) {
        val inputModality = ModelRegistry.MODEL_INPUT_MODALITIES.getData(id)
        val outputModality = ModelRegistry.MODEL_OUTPUT_MODALITIES.getData(id)
        val abilities = ModelRegistry.MODEL_ABILITIES.getData(id)
        onModelChange(
            model.copy(
                modelId = id,
                displayName = id,
                inputModalities = inputModality,
                outputModalities = outputModality,
                abilities = abilities,
            )
        )
    }

    Column {
        SettingsScrollingTabs {
            SettingsScrollingTab(
                selected = pagerState.currentPage == 0,
                onClick = {
                    scope.launch {
                        pagerState.animateScrollToPage(0)
                    }
                },
                text = { Text(stringResource(R.string.setting_provider_page_basic_settings)) }
            )
            SettingsScrollingTab(
                selected = pagerState.currentPage == 1,
                onClick = {
                    scope.launch {
                        pagerState.animateScrollToPage(1)
                    }
                },
                text = { Text(stringResource(R.string.setting_provider_page_advanced_settings)) }
            )
            SettingsScrollingTab(
                selected = pagerState.currentPage == 2,
                onClick = {
                    scope.launch {
                        pagerState.animateScrollToPage(2)
                    }
                },
                text = { Text(stringResource(R.string.setting_page_built_in_tools)) }
            )
            SettingsScrollingTab(
                selected = pagerState.currentPage == 3,
                onClick = {
                    scope.launch {
                        pagerState.animateScrollToPage(3)
                    }
                },
                text = { Text(stringResource(R.string.setting_provider_page_pricing)) }
            )
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth()
        ) { page ->
            when (page) {
                0 -> {
                    // 基本设置页面
                    Column(
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 16.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        ProviderFilledTextField(
                            value = model.modelId,
                            onValueChange = {
                                if (!isEdit) {
                                    setModelId(it.trim())
                                }
                            },
                            label = stringResource(R.string.setting_provider_page_model_id),
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = if (isEdit) null else stringResource(
                                R.string.setting_provider_page_model_id_placeholder
                            ),
                            enabled = !isEdit
                        )

                        ProviderFilledTextField(
                            value = model.displayName,
                            onValueChange = {
                                onModelChange(model.copy(displayName = it))
                            },
                            label = stringResource(if (isEdit) R.string.setting_provider_page_model_name else R.string.setting_provider_page_model_display_name),
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = if (isEdit) null else stringResource(
                                R.string.setting_provider_page_model_display_name_placeholder
                            )
                        )

                        ModelTypeSelector(
                            selectedType = model.type,
                            onTypeSelected = {
                                onModelChange(model.copy(type = it))
                            }
                        )

                        ContextLengthInput(
                            contextLength = model.contextLength,
                            advertisedWindow = model.reportedContextLength(),
                            registryWindow = ContextWindowCatalog.lookup(
                                modelId = model.modelId,
                                nativeCodex = (model.providerOverwrite ?: parentProvider) is ProviderSetting.Codex,
                            ),
                            onUpdate = { onModelChange(model.copy(contextLength = it)) },
                        )

                        ModelModalitySelector(
                            model = model,
                            inputModalities = model.inputModalities,
                            onUpdateInputModalities = {
                                onModelChange(model.copy(inputModalities = it))
                            },
                            outputModalities = model.outputModalities,
                            onUpdateOutputModalities = {
                                onModelChange(model.copy(outputModalities = it))
                            }
                        )

                        if (model.type == ModelType.CHAT) {
                            ModalAbilitySelector(
                                modelId = model.modelId,
                                abilities = model.abilities,
                                onUpdateAbilities = {
                                    onModelChange(model.copy(abilities = it))
                                }
                            )
                            // Codex always exposes Standard/Fast; relays opt in with this switch.
                            if (parentProvider !is ProviderSetting.Codex) {
                                SpeedTiersOptInRow(
                                    checked = model.supportsSpeedTiers,
                                    onCheckedChange = { enabled ->
                                        onModelChange(
                                            model.copy(
                                                supportsSpeedTiers = enabled,
                                                serviceTier = if (enabled) model.serviceTier else null,
                                            )
                                        )
                                    },
                                )
                            }
                        }
                    }
                }

                1 -> {
                    // 高级设置页面
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        ProviderOverrideSettings(
                            providerOverride = model.providerOverwrite,
                            onUpdateProviderOverride = { providerOverride ->
                                onModelChange(model.copy(providerOverwrite = providerOverride))
                            },
                            parentProvider = parentProvider
                        )

                        CustomHeaders(
                            headers = model.customHeaders,
                            onUpdate = { headers ->
                                onModelChange(model.copy(customHeaders = headers))
                            }
                        )

                        CustomBodies(
                            customBodies = model.customBodies,
                            onUpdate = { bodies ->
                                onModelChange(model.copy(customBodies = bodies))
                            }
                        )
                    }
                }

                2 -> {
                    // 内置工具页面
                    BuiltInToolsSettings(
                        tools = model.tools,
                        supportsSearch = (model.providerOverwrite ?: parentProvider).supportsNativeWebSearch(),
                        onUpdateTools = { tools ->
                            onModelChange(model.copy(tools = tools))
                        }
                    )
                }

                3 -> {
                    // 价格页面
                    ModelPricingPage(
                        model = model,
                        onModelChange = onModelChange
                    )
                }
            }
        }
    }
}

@Composable
private fun AddModelButton(
    models: List<Model>,
    catalogLoading: Boolean,
    catalogFailed: Boolean,
    onRefreshCatalog: () -> Unit,
    selectedModels: List<Model>,
    expanded: Boolean,
    onAddModel: (Model) -> Unit,
    onRemoveModel: (Model) -> Unit,
    parentProvider: ProviderSetting,
    onUpdateProvider: (ProviderSetting) -> Unit
) {
    val dialogState = useEditState<Model> {
        onAddModel(it.copy(displayName = it.displayName.trim()))
    }
    val scope = rememberCoroutineScope()

    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModelPicker(
            models = models,
            catalogLoading = catalogLoading,
            catalogFailed = catalogFailed,
            onRefreshCatalog = onRefreshCatalog,
            selectedModels = selectedModels,
            onModelSelected = { model ->
                onAddModel(model.enrichCapabilities())
            },
            onModelDeselected = { model ->
                onRemoveModel(model)
            },
            onAllModelSelected = { available ->
                val existing = parentProvider.models.mapTo(HashSet()) { it.modelId }
                onUpdateProvider(
                    parentProvider.copyProvider(
                        models = parentProvider.models + available.filter { existing.add(it.modelId) }
                            .map { it.enrichCapabilities() }
                    )
                )
            },
            onAllModelDeselected = { filteredModels ->
                val idsToRemove = filteredModels.mapTo(HashSet()) { it.modelId }
                onUpdateProvider(
                    parentProvider.copyProvider(
                        models = parentProvider.models.filterNot { it.modelId in idsToRemove }
                    )
                )
            }
        )

        Button(
            onClick = {
                dialogState.open(Model())
            },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    HugeIcons.Add01,
                    contentDescription = stringResource(R.string.setting_provider_page_add_model)
                )
                AnimatedVisibility(expanded) {
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        stringResource(R.string.setting_provider_page_add_new_model),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }
    }

    if (dialogState.isEditing) {
        dialogState.currentState?.let { modelState ->
            val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
            ModalBottomSheet(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 0.dp,
                onDismissRequest = {
                    dialogState.dismiss()
                },
                sheetState = sheetState,
                sheetGesturesEnabled = false,
                dragHandle = {
                    IconButton(
                        onClick = {
                            scope.launch {
                                sheetState.hide()
                                dialogState.dismiss()
                            }
                        }
                    ) {
                        Icon(HugeIcons.ArrowDown01, null)
                    }
                }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.95f)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.setting_provider_page_add_model),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        ModelSettingsForm(
                            model = modelState,
                            onModelChange = { dialogState.currentState = it },
                            isEdit = false,
                            parentProvider = parentProvider
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        ProviderFormAction(
                            text = stringResource(R.string.cancel),
                            onClick = {
                                dialogState.dismiss()
                            },
                        )
                        ProviderFormAction(
                            text = stringResource(R.string.setting_provider_page_add),
                            onClick = {
                                if (modelState.modelId.isNotBlank() && modelState.displayName.isNotBlank()) {
                                    dialogState.confirm()
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelPicker(
    models: List<Model>,
    catalogLoading: Boolean,
    catalogFailed: Boolean,
    onRefreshCatalog: () -> Unit,
    selectedModels: List<Model>,
    onModelSelected: (Model) -> Unit,
    onModelDeselected: (Model) -> Unit,
    onAllModelSelected: (List<Model>) -> Unit,
    onAllModelDeselected: (List<Model>) -> Unit
) {
    var showModal by remember { mutableStateOf(false) }
    if (showModal) {
        ModalBottomSheet(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 0.dp,
            onDismissRequest = { showModal = false },
            sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
        ) {
            var filterText by rememberSaveable { mutableStateOf("") }
            var expandedGroups by remember { mutableStateOf(setOf<ProviderModelBrand>()) }
            var collapsedSearchGroups by remember(filterText) { mutableStateOf(setOf<ProviderModelBrand>()) }
            val other = stringResource(R.string.provider_model_group_other)
            val catalog = remember(models) {
                models.distinctBy(Model::modelId)
                    .groupBy { ProviderModelBrand.infer(it.modelId, it.displayName) }
                    .entries.sortedWith(compareBy({ it.key == ProviderModelBrand.OTHER }, { it.key.label }))
            }
            val selectedById = remember(selectedModels) { selectedModels.associateBy(Model::modelId) }
            val keywords = remember(filterText) { providerModelSearchTerms(filterText) }
            val filteredGroups = remember(catalog, keywords, other) {
                catalog.mapNotNull { (brand, models) ->
                    val name = if (brand == ProviderModelBrand.OTHER) other else brand.label
                    val matches = models.filter { providerModelMatches(keywords, name, it.modelId, it.displayName) }
                    if (matches.isEmpty()) null else Triple(brand, name, matches)
                }
            }
            val visibleModels = remember(filteredGroups) { filteredGroups.flatMap { it.third } }
            val unselectedCount = remember(visibleModels, selectedById) {
                visibleModels.count { it.modelId !in selectedById }
            }

            Column(
                modifier = Modifier.fillMaxWidth().fillMaxHeight(0.9f).imePadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.setting_provider_page_avaliable_models),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (visibleModels.isNotEmpty()) {
                        ProviderFormAction(
                            text = if (unselectedCount > 0) {
                                stringResource(R.string.setting_provider_page_select_all, unselectedCount)
                            } else {
                                stringResource(R.string.setting_provider_page_deselect_models)
                            },
                            onClick = {
                                if (unselectedCount > 0) onAllModelSelected(visibleModels)
                                else onAllModelDeselected(visibleModels)
                            },
                        )
                    }
                }
                MiuixInlineSearchBar(
                    query = filterText,
                    onQueryChange = { filterText = it },
                    label = stringResource(R.string.setting_provider_page_filter_placeholder),
                    modifier = Modifier.padding(horizontal = 16.dp),
                    clearLabel = stringResource(R.string.accessibility_clear_text),
                )

                if (catalogLoading || catalogFailed) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(when {
                                catalogLoading -> R.string.provider_catalog_refreshing
                                models.isEmpty() -> R.string.provider_catalog_refresh_failed
                                else -> R.string.provider_catalog_refresh_kept
                            }),
                            color = if (catalogLoading) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        if (!catalogLoading) {
                            ProviderFormAction(
                                text = stringResource(R.string.provider_catalog_refresh),
                                onClick = onRefreshCatalog,
                            )
                        }
                    }
                }
                if (filteredGroups.isEmpty() && (models.isNotEmpty() || (!catalogLoading && !catalogFailed))) {
                    Text(
                        text = stringResource(
                            if (keywords.isEmpty()) R.string.provider_model_group_empty
                            else R.string.provider_model_group_no_matches
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    filteredGroups.forEach { (brand, title, groupModels) ->
                        val expanded = if (keywords.isEmpty()) brand in expandedGroups else brand !in collapsedSearchGroups
                        val pending = groupModels.count { it.modelId !in selectedById }
                        item(key = "brand:${brand.name}", contentType = "model-brand") {
                            ProviderModelGroupHeader(
                                name = title,
                                count = groupModels.size,
                                expanded = expanded,
                                canAdd = pending > 0,
                                onToggle = {
                                    if (keywords.isEmpty()) {
                                        expandedGroups = if (expanded) expandedGroups - brand else expandedGroups + brand
                                    } else {
                                        collapsedSearchGroups = if (expanded) collapsedSearchGroups + brand
                                            else collapsedSearchGroups - brand
                                    }
                                },
                                onAdd = { onAllModelSelected(groupModels) },
                            )
                        }
                        if (expanded) {
                            items(
                                groupModels,
                                key = { "model:${it.modelId}" },
                                contentType = { "provider-model" },
                            ) { model ->
                                val selected = selectedById[model.modelId]
                                ProviderCatalogModelRow(
                                    model = model,
                                    selected = selected != null,
                                    onToggle = {
                                        if (selected != null) onModelDeselected(selected)
                                        else onModelSelected(model)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    BadgedBox(
        badge = {
            if (models.isNotEmpty()) {
                Badge {
                    Text(models.size.toString())
                }
            }
        }
    ) {
        IconButton(
            onClick = {
                showModal = true
                onRefreshCatalog()
            }
        ) {
            Icon(HugeIcons.Package01, stringResource(R.string.setting_model_page_title))
        }
    }
}

@Composable
private fun ProviderModelGroupHeader(
    name: String,
    count: Int,
    expanded: Boolean,
    canAdd: Boolean,
    onToggle: () -> Unit,
    onAdd: () -> Unit,
) {
    val state = stringResource(
        if (expanded) R.string.provider_model_group_expanded else R.string.provider_model_group_collapsed
    )
    Surface(shape = SettingsDesign.CardShape, color = SettingsDesign.card()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f)
                    .clickable(role = Role.Button, onClick = onToggle)
                    .semantics { stateDescription = state }
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    if (expanded) HugeIcons.ArrowDown01 else HugeIcons.ArrowRight01,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(count.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium)
            }
            IconButton(onClick = onAdd, enabled = canAdd) {
                Icon(
                    if (canAdd) HugeIcons.Add01 else HugeIcons.Tick02,
                    contentDescription = stringResource(
                        if (canAdd) R.string.provider_model_group_add_all else R.string.provider_model_group_added,
                        name,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ProviderCatalogModelRow(model: Model, selected: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AutoAIIcon(model.modelId, Modifier.size(32.dp))
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.weight(1f),
        ) {
            Text(model.modelId, style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val modelMeta = remember(model) { model.enrichCapabilities() }
                ModelModalityTag(model = modelMeta)
                ModelAbilityTag(model = modelMeta)
            }
        }
        IconButton(onClick = onToggle) {
            Icon(
                if (selected) HugeIcons.Cancel01 else HugeIcons.Add01,
                contentDescription = stringResource(if (selected) R.string.delete else R.string.add),
            )
        }
    }
}

@Composable
private fun ModelTypeSelector(
    selectedType: ModelType,
    onTypeSelected: (ModelType) -> Unit
) {
    Text(
        stringResource(R.string.setting_provider_page_model_type),
        style = MaterialTheme.typography.titleSmall
    )
    SettingsSegmentedRow(
        modifier = Modifier.fillMaxWidth()
    ) {
        ModelType.entries.forEachIndexed { index, type ->
            SettingsSegment(

                label = {
                    Text(
                        text = stringResource(
                            when (type) {
                                ModelType.CHAT -> R.string.setting_provider_page_chat_model
                                ModelType.EMBEDDING -> R.string.setting_provider_page_embedding_model
                                ModelType.IMAGE -> R.string.setting_provider_page_image_model
                                ModelType.VIDEO -> R.string.setting_provider_page_video_model
                            }
                        )
                    )
                },
                selected = selectedType == type,
                onClick = { onTypeSelected(type) }
            )
        }
    }
}

@Composable
private fun ModelModalitySelector(
    model: Model,
    inputModalities: List<Modality>,
    onUpdateInputModalities: (List<Modality>) -> Unit,
    outputModalities: List<Modality>,
    onUpdateOutputModalities: (List<Modality>) -> Unit
) {
    if (model.type == ModelType.CHAT) {
        Text(
            stringResource(R.string.setting_provider_page_input_modality),
            style = MaterialTheme.typography.titleSmall
        )
        SettingsSegmentedRow(
            modifier = Modifier.fillMaxWidth(),
        ) {
            Modality.entries.forEachIndexed { index, modality ->
                SettingsSegment(
                    checked = modality in inputModalities,

                    onCheckedChange = {
                        if (it) {
                            onUpdateInputModalities(inputModalities + modality)
                        } else {
                            onUpdateInputModalities(inputModalities - modality)
                        }
                    }
                ) {
                    Text(
                        text = stringResource(
                            when (modality) {
                                Modality.TEXT -> R.string.setting_provider_page_text
                                Modality.IMAGE -> R.string.setting_provider_page_image
                                Modality.AUDIO -> R.string.setting_provider_page_audio
                                Modality.VIDEO -> R.string.setting_provider_page_video
                            }
                        )
                    )
                }
            }
        }

        Text(
            stringResource(R.string.setting_provider_page_output_modality),
            style = MaterialTheme.typography.titleSmall
        )
        SettingsSegmentedRow(
            modifier = Modifier.fillMaxWidth(),
        ) {
            Modality.entries.forEachIndexed { index, modality ->
                SettingsSegment(
                    checked = modality in outputModalities,

                    onCheckedChange = {
                        if (it) {
                            onUpdateOutputModalities(outputModalities + modality)
                        } else {
                            onUpdateOutputModalities(outputModalities - modality)
                        }
                    }
                ) {
                    Text(
                        text = stringResource(
                            when (modality) {
                                Modality.TEXT -> R.string.setting_provider_page_text
                                Modality.IMAGE -> R.string.setting_provider_page_image
                                Modality.AUDIO -> R.string.setting_provider_page_audio
                                Modality.VIDEO -> R.string.setting_provider_page_video
                            }
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeedTiersOptInRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.setting_provider_page_supports_speed_tiers),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = stringResource(R.string.setting_provider_page_supports_speed_tiers_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
fun ModalAbilitySelector(
    modelId: String,
    abilities: List<ModelAbility>,
    onUpdateAbilities: (List<ModelAbility>) -> Unit
) {
    // A model id the built-in registry has never heard of gets Tool assumed for it (see
    // ModelRegistry.MODEL_ABILITIES), so this row has to say that out loud — otherwise the one
    // setting that decides whether the model is sent any tools at all is a guess the user cannot
    // see.
    val registryKnowsModel = remember(modelId) { ModelRegistry.hasEntryFor(modelId) }
    Text(
        stringResource(R.string.setting_provider_page_abilities),
        style = MaterialTheme.typography.titleSmall
    )
    SettingsSegmentedRow(
        modifier = Modifier.fillMaxWidth(),
    ) {
        ModelAbility.entries.forEachIndexed { index, ability ->
            SettingsSegment(
                checked = ability in abilities,

                onCheckedChange = {
                    if (it) {
                        onUpdateAbilities(abilities + ability)
                    } else {
                        onUpdateAbilities(abilities - ability)
                    }
                },
                label = {
                    Text(
                        text = stringResource(
                            when (ability) {
                                ModelAbility.TOOL -> R.string.setting_provider_page_tool
                                ModelAbility.REASONING -> R.string.setting_provider_page_reasoning
                            }
                        )
                    )
                }
            )
        }
    }

    // What turning Tool off actually does is invisible from here, and so is the assumption made
    // for an unrecognised id. Either one leaves the user with a model that "just doesn't use
    // tools", so both get said.
    if (ModelAbility.TOOL !in abilities) {
        Text(
            text = stringResource(R.string.setting_provider_page_abilities_tool_off_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!registryKnowsModel) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.setting_provider_page_abilities_unknown_model_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                ProviderFormAction(
                    text = stringResource(R.string.setting_provider_page_abilities_assume_tool),
                    onClick = { onUpdateAbilities(abilities + ModelAbility.TOOL) },
                )
            }
        }
    } else if (!registryKnowsModel) {
        Text(
            text = stringResource(R.string.setting_provider_page_abilities_assumed_tool_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ModelCard(
    model: Model,
    modifier: Modifier = Modifier,
    onDelete: () -> Unit,
    onEdit: (Model) -> Unit,
    parentProvider: ProviderSetting,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelection: () -> Unit = {}
) {
    val dialogState = useEditState<Model> {
        onEdit(it.copy(displayName = it.displayName.trim()))
    }
    val swipeToDismissBoxState = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()

    if (dialogState.isEditing) {
        dialogState.currentState?.let { editingModel ->
            val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
            ModalBottomSheet(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 0.dp,
                onDismissRequest = {
                    dialogState.dismiss()
                },
                sheetState = sheetState,
                sheetGesturesEnabled = false,
                dragHandle = null,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.95f)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    sheetState.hide()
                                    dialogState.dismiss()
                                }
                            },
                            modifier = Modifier.align(Alignment.CenterStart)
                        ) {
                            Icon(HugeIcons.Cancel01, null)
                        }
                        Text(
                            text = stringResource(R.string.setting_provider_page_edit_model),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        ModelSettingsForm(
                            model = editingModel,
                            onModelChange = { dialogState.currentState = it },
                            isEdit = true,
                            parentProvider = parentProvider
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        ProviderFormAction(
                            text = stringResource(R.string.cancel),
                            onClick = {
                                dialogState.dismiss()
                            },
                        )
                        ProviderFormAction(
                            text = stringResource(R.string.confirm),
                            onClick = {
                                if (editingModel.displayName.isNotBlank()) {
                                    dialogState.confirm()
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    SwipeToDismissBox(
        state = swipeToDismissBoxState,
        backgroundContent = {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        scope.launch {
                            swipeToDismissBoxState.reset()
                        }
                    }
                ) {
                    Icon(HugeIcons.Cancel01, null)
                }
                FilledIconButton(
                    onClick = {
                        scope.launch {
                            onDelete()
                            swipeToDismissBoxState.reset()
                        }
                    }
                ) {
                    Icon(
                        HugeIcons.Delete01,
                        contentDescription = stringResource(R.string.chat_page_delete)
                    )
                }
            }
        },
        enableDismissFromStartToEnd = false,
        gesturesEnabled = !selectionMode,
        modifier = modifier
    ) {
        val colors = MaterialTheme.colorScheme
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (selectionMode && selected) {
                    colors.primaryContainer.copy(alpha = 0.45f)
                } else {
                    colors.surfaceContainerHigh
                },
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (selectionMode) Modifier.clickable { onToggleSelection() }
                        else Modifier
                    )
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selectionMode) {
                    ModelCardCheckmark(checked = selected)
                }
                Surface(
                    color = colors.surfaceContainerHighest,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    AutoAIIcon(
                        name = model.modelId,
                        modifier = Modifier.size(36.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = model.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    ModelCardMutedAbilityRow(model = model)
                }

                if (!selectionMode) {
                    Surface(
                        onClick = { dialogState.open(model.copy()) },
                        shape = RoundedCornerShape(10.dp),
                        color = colors.surfaceContainerHighest,
                        contentColor = colors.onSurfaceVariant,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                HugeIcons.Tools,
                                stringResource(R.string.accessibility_edit_model),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelCardCheckmark(checked: Boolean) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(shape)
            .background(if (checked) colors.primary else colors.surfaceContainerHighest),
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

/** Provider-detail-only muted chips — does not touch shared [Tag]. */
@Composable
private fun ModelCardMutedChip(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(colors.surfaceContainerHighest)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}

@Composable
private fun ModelCardMutedAbilityRow(model: Model) {
    val colors = MaterialTheme.colorScheme
    val iconSize = 13.dp
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (model.providerOverwrite != null) {
            ModelCardMutedChip {
                Text(
                    text = model.providerOverwrite?.javaClass?.simpleName
                        ?: model.providerOverwrite?.name
                        ?: "ProviderOverwrite",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        ModelCardMutedChip {
            Text(
                text = stringResource(
                    when (model.type) {
                        ModelType.CHAT -> R.string.setting_provider_page_chat_model
                        ModelType.EMBEDDING -> R.string.setting_provider_page_embedding_model
                        ModelType.IMAGE -> R.string.setting_provider_page_image_model
                        ModelType.VIDEO -> R.string.setting_provider_page_video_model
                    }
                ),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
        ModelCardMutedChip {
            model.inputModalities.fastForEach { modality ->
                Icon(
                    imageVector = when (modality) {
                        Modality.TEXT -> HugeIcons.Text
                        Modality.IMAGE -> HugeIcons.Image03
                        Modality.AUDIO -> HugeIcons.MusicNote03
                        Modality.VIDEO -> HugeIcons.Video01
                    },
                    contentDescription = null,
                    modifier = Modifier.size(iconSize),
                    tint = colors.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = HugeIcons.ArrowRight01,
                contentDescription = null,
                modifier = Modifier.size(iconSize),
                tint = colors.onSurfaceVariant,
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
                    modifier = Modifier.size(iconSize),
                    tint = colors.onSurfaceVariant,
                )
            }
        }
        model.abilities.fastForEach { ability ->
            when (ability) {
                ModelAbility.TOOL -> ModelCardMutedChip {
                    Icon(
                        imageVector = HugeIcons.Tools,
                        contentDescription = null,
                        modifier = Modifier.size(iconSize),
                        tint = colors.onSurfaceVariant,
                    )
                }
                ModelAbility.REASONING -> ModelCardMutedChip {
                    Icon(
                        painter = painterResource(R.drawable.deepthink),
                        contentDescription = null,
                        modifier = Modifier.size(iconSize),
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun BuiltInToolsSettings(
    tools: Set<BuiltInTools>,
    supportsSearch: Boolean,
    onUpdateTools: (Set<BuiltInTools>) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = stringResource(R.string.setting_page_built_in_tools),
            style = MaterialTheme.typography.titleMedium
        )

        Text(
            text = stringResource(R.string.setting_page_built_in_tools_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        val availableTools = listOf(
            BuiltInTools.Search to Pair(
                stringResource(R.string.setting_page_built_in_tools_search),
                stringResource(R.string.setting_page_built_in_tools_search_desc)
            ),
            BuiltInTools.UrlContext to Pair(
                stringResource(R.string.setting_page_built_in_tools_url_context),
                stringResource(R.string.setting_page_built_in_tools_url_context_desc)
            ),
            BuiltInTools.ImageGeneration to Pair(
                stringResource(R.string.setting_page_built_in_tools_image_generation),
                stringResource(R.string.setting_page_built_in_tools_image_generation_desc)
            )
        )

        availableTools.forEach { (tool, info) ->
            val (title, description) = info
            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = tool in tools,
                        enabled = tool != BuiltInTools.Search || supportsSearch || tool in tools,
                        onCheckedChange = { checked ->
                            if (checked) {
                                onUpdateTools(tools + tool)
                            } else {
                                onUpdateTools(tools - tool)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderOverrideSettings(
    providerOverride: ProviderSetting?,
    onUpdateProviderOverride: (ProviderSetting?) -> Unit,
    parentProvider: ProviderSetting?
) {
    var showProviderConfig by remember { mutableStateOf(false) }
    var editingProvider by remember { mutableStateOf<ProviderSetting?>(null) }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.setting_provider_page_provider_override),
            style = MaterialTheme.typography.titleSmall
        )

        Text(
            text = stringResource(R.string.setting_provider_page_provider_override_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (providerOverride != null) {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AutoAIIcon(
                            providerOverride.name,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = stringResource(R.string.ui_override, providerOverride.name),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                editingProvider = providerOverride
                                showProviderConfig = true
                            }
                        ) {
                            Icon(HugeIcons.Tools, contentDescription = stringResource(R.string.accessibility_edit_override))
                        }
                        IconButton(
                            onClick = {
                                onUpdateProviderOverride(null)
                            }
                        ) {
                            Icon(HugeIcons.Cancel01, contentDescription = stringResource(R.string.accessibility_remove_override))
                        }
                    }
                }
            }
        } else {
            Button(
                onClick = {
                    editingProvider = parentProvider?.copyProvider(
                        id = Uuid.random(),
                        builtIn = false,
                        models = emptyList(), // 这里必须设置为空，不然会导致循环依赖JSON
                        description = {},
                    )
                    showProviderConfig = true
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(HugeIcons.Add01, contentDescription = null)
                Spacer(modifier = Modifier.size(8.dp))
                Text(stringResource(R.string.setting_provider_page_add_provider_override))
            }
        }

        // Provider configuration modal
        val currentEditingProvider = editingProvider
        if (showProviderConfig && currentEditingProvider != null) {
            ModalBottomSheet(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 0.dp,
                onDismissRequest = {
                    showProviderConfig = false
                    editingProvider = null
                },
                sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
            ) {
                var internalProvider by remember(currentEditingProvider) { mutableStateOf(currentEditingProvider) }
                val drafts = rememberProviderDrafts()
                val gatedLocalEdit = rememberProviderDestinationGate(internalProvider) { internalProvider = it }
                val gatedSave = rememberProviderDestinationGate(internalProvider) {
                    onUpdateProviderOverride(it.copyProvider(name = it.name.trim()))
                    showProviderConfig = false
                    editingProvider = null
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.9f)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = stringResource(R.string.setting_provider_page_configure_provider_override),
                        style = MaterialTheme.typography.titleLarge,
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        ProviderConfigure(
                            provider = internalProvider,
                            drafts = drafts,
                            onEdit = gatedLocalEdit,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        ProviderFormAction(
                            text = stringResource(R.string.cancel),
                            onClick = {
                                showProviderConfig = false
                                editingProvider = null
                            },
                        )
                        ProviderFormAction(
                            text = stringResource(R.string.setting_provider_page_save),
                            onClick = {
                                if (drafts.hasInvalid) return@ProviderFormAction
                                gatedSave(drafts.applyTo(internalProvider))
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Prefer capabilities auto-detected at fetch time (OpenRouter's /models populates
 * supportedParameters, modalities, abilities and the IMAGE model type); only fall back to
 * the static ModelRegistry lookup for providers that return bare model ids. Without this,
 * the registry lookup clobbered OpenRouter's detected image/tool/reasoning capabilities.
 *
 * Never store an offline context estimate as if the user explicitly set it.
 */
private fun Model.enrichCapabilities(): Model =
    if (supportedParameters.isNotEmpty()) this else copy(
        inputModalities = ModelRegistry.MODEL_INPUT_MODALITIES.getData(modelId),
        outputModalities = ModelRegistry.MODEL_OUTPUT_MODALITIES.getData(modelId),
        abilities = ModelRegistry.MODEL_ABILITIES.getData(modelId),
    )

/**
 * The model's context window, optionally spelled out by hand.
 *
 * Percent-based context features — the `<context_reminder>` threshold and automatic compaction in
 * percent mode — measure against this number, and most providers never publish one, so the field
 * exists rather than leaving those features silently switched off. Empty is a legitimate value: the
 * request-time resolver then uses what the provider published, and the built-in registry entry for
 * this model id after that (`Settings.getEffectiveContextLength`).
 *
 * Kept as raw text so clearing the field does not fight the user, and digits-only so a stray
 * separator can never be stored as a token count.
 */
@Composable
private fun ContextLengthInput(
    contextLength: Int?,
    advertisedWindow: Int?,
    registryWindow: Int?,
    onUpdate: (Int?) -> Unit,
) {
    var text by remember(contextLength) { mutableStateOf(contextLength?.toString().orEmpty()) }
    ProviderFilledTextField(
        value = text,
        onValueChange = { raw ->
            val digits = raw.filter { it.isDigit() }.take(8)
            text = digits
            onUpdate(digits.toIntOrNull()?.takeIf { it > 0 })
        },
        label = stringResource(R.string.setting_provider_page_context_window),
        supportingText = {
            Text(
                text = when {
                    contextLength != null -> stringResource(
                        R.string.setting_provider_page_context_window_set,
                        contextLength.toString(),
                    )
                    advertisedWindow != null -> stringResource(
                        R.string.setting_provider_page_context_window_advertised,
                        advertisedWindow.toString(),
                    )
                    registryWindow != null -> stringResource(
                        R.string.setting_provider_page_context_window_registry,
                        registryWindow.toString(),
                    )
                    else -> stringResource(R.string.setting_provider_page_context_window_unknown)
                }
            )
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}
