package com.clma.app.ui.components.ai

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import com.clma.search.SearchServiceOptions
import androidx.compose.ui.draw.clip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.clma.app.ui.theme.LocalSettingsChrome
import com.clma.app.ui.theme.SettingsDesign
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.clma.ai.provider.BuiltInTools
import com.clma.ai.provider.Model
import com.clma.ai.provider.effectiveBuiltInSearch
import com.clma.ai.provider.supportsNativeWebSearch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.AiSearch02
import me.rerere.hugeicons.stroke.ArrowLeft01
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.CheckmarkCircle02
import me.rerere.hugeicons.stroke.GlobalSearch
import me.rerere.hugeicons.stroke.Search01
import me.rerere.hugeicons.stroke.Settings03
import com.clma.app.data.ai.tools.SearchMode
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.findProvider
import com.clma.app.ui.components.ui.AutoAIIcon
import com.clma.app.ui.components.ui.AutoAIIconFill
import com.clma.app.ui.components.ui.ToggleSurface
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.pages.setting.SearchAbilityTagLine

@Composable
fun SearchControlCard(
    enableSearch: Boolean,
    settings: Settings,
    modifier: Modifier = Modifier,
    onUpdateSearchMode: (SearchMode) -> Unit,
    onUpdateSearchService: (Int) -> Unit,
    model: Model?,
) {
    SearchLauncher(enableSearch, settings, model, onUpdateSearchMode, onUpdateSearchService) { active, native, service, open ->
        val title = stringResource(R.string.use_web_search)
        val subtitle = when {
            native -> "$title (内置)"
            active && service != null -> service.displayName
            else -> stringResource(R.string.reasoning_off)
        }
        val inset = LocalSettingsChrome.current
        val colors = MaterialTheme.colorScheme
        Surface(
            onClick = open,
            modifier = modifier.fillMaxWidth(),
            shape = SettingsDesign.SearchShape,
            color = when {
                inset -> Color.Transparent
                active -> colors.primaryContainer.copy(alpha = 0.5f)
                else -> colors.surfaceContainerHighest
            },
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                Arrangement.SpaceBetween, Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    SearchBadge(active, inset)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
                Icon(HugeIcons.ArrowRight01, null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun SearchControlChip(
    enableSearch: Boolean,
    settings: Settings,
    modifier: Modifier = Modifier,
    onUpdateSearchMode: (SearchMode) -> Unit,
    onUpdateSearchService: (Int) -> Unit,
    model: Model?,
) {
    SearchLauncher(enableSearch, settings, model, onUpdateSearchMode, onUpdateSearchService) { active, native, service, open ->
        val title = stringResource(R.string.use_web_search)
        val label = when {
            native -> title
            active && service != null -> "$title · ${service.displayName}"
            else -> "$title · ${stringResource(R.string.reasoning_off)}"
        }
        val colors = MaterialTheme.colorScheme
        Surface(
            onClick = open, modifier = modifier, shape = CircleShape,
            color = if (active) colors.primaryContainer else colors.surfaceContainerHighest,
            contentColor = if (active) colors.onPrimaryContainer else colors.onSurface,
        ) {
            Row(
                Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
            ) {
                Icon(searchGlyph(active), null, Modifier.size(14.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

@Composable
fun SearchPickerButton(
    enableSearch: Boolean,
    settings: Settings,
    modifier: Modifier = Modifier,
    onUpdateSearchMode: (SearchMode) -> Unit,
    onUpdateSearchService: (Int) -> Unit,
    model: Model?,
) {
    SearchLauncher(enableSearch, settings, model, onUpdateSearchMode, onUpdateSearchService) { active, native, service, open ->
        ToggleSurface(modifier = modifier.size(30.dp), checked = active, shape = CircleShape, onClick = open) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val size = Modifier.size(20.dp)
                if (!native && active && service != null) {
                    AutoAIIconFill(name = service.displayName, modifier = size, color = Color.Transparent, iconPadding = 2.dp)
                } else {
                    Icon(searchGlyph(native), stringResource(R.string.use_web_search), size)
                }
            }
        }
    }
}

internal fun searchIndicatorActive(builtIn: Boolean, enabled: Boolean, available: Boolean): Boolean =
    builtIn || (enabled && available)

private fun searchGlyph(active: Boolean) = if (active) HugeIcons.AiSearch02 else HugeIcons.Search01

@Composable
private fun SearchBadge(active: Boolean, inset: Boolean) {
    val palette = MaterialTheme.colorScheme
    val fill = when {
        inset && active -> palette.primary.copy(alpha = 0.12f)
        active -> palette.primary
        inset -> palette.surfaceVariant
        else -> palette.surfaceContainer
    }
    val ink = when {
        !active -> palette.onSurfaceVariant
        inset -> palette.primary
        else -> palette.onPrimary
    }
    Box(
        Modifier.size(32.dp).clip(if (inset) SettingsDesign.BadgeShape else CircleShape).background(fill),
        contentAlignment = Alignment.Center,
    ) {
        Icon(searchGlyph(active), null, Modifier.size(18.dp), tint = ink)
    }
}

@Composable
private fun SearchLauncher(
    enableSearch: Boolean,
    settings: Settings,
    model: Model?,
    onUpdateSearchMode: (SearchMode) -> Unit,
    onUpdateSearchService: (Int) -> Unit,
    control: @Composable (Boolean, Boolean, SearchServiceOptions?, () -> Unit) -> Unit,
) {
    var showing by remember { mutableStateOf(false) }
    val service = settings.searchServices.getOrNull(settings.searchServiceSelected)
    val native = model.effectiveBuiltInSearch(model?.findProvider(settings.providers))
    control(searchIndicatorActive(native, enableSearch, service != null), native, service) { showing = true }
    if (!showing) return

    val onDismiss = { showing = false }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        )
    ) {
        var selectingProvider by remember { mutableStateOf(false) }
        AnimatedContent(
            targetState = selectingProvider,
            transitionSpec = {
                val direction = if (targetState) 1 else -1
                (slideInHorizontally { it * direction } + fadeIn()) togetherWith
                    (slideOutHorizontally { -it * direction } + fadeOut())
            },
            label = "SearchPickerPage"
        ) { selecting ->
            if (selecting) {
                SearchProviderPicker(
                    settings = settings,
                    onUpdateSearchService = { index ->
                        onUpdateSearchService(index)
                        selectingProvider = false
                    },
                    onBack = { selectingProvider = false }
                )
            } else {
                SearchPicker(
                    enableSearch = enableSearch,
                    settings = settings,
                    onUpdateSearchMode = onUpdateSearchMode,
                    model = model,
                    onSelectProvider = { selectingProvider = true },
                    onDismiss = onDismiss
                )
            }
        }
    }
}

@Composable
private fun SearchPicker(
    enableSearch: Boolean,
    settings: Settings,
    model: Model?,
    onUpdateSearchMode: (SearchMode) -> Unit,
    onSelectProvider: () -> Unit,
    onDismiss: () -> Unit,
) {
    val navigation = LocalNavController.current
    val provider = model?.findProvider(settings.providers)
    val supportsModel = provider?.enabled == true && provider.supportsNativeWebSearch()
    val native = model.effectiveBuiltInSearch(provider)
    val flagged = model?.tools?.contains(BuiltInTools.Search) == true
    val local = enableSearch && !native

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.search_picker_title), Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            )
            IconButton(onClick = {
                onDismiss()
                navigation.navigate(Screen.SettingSearch)
            }) { Icon(HugeIcons.Settings03, contentDescription = null) }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
            val tile = Modifier.weight(1f).fillMaxHeight()
            ModeOption(tile, SearchMode.LOCAL, local, onUpdateSearchMode)
            if (supportsModel) ModeOption(tile, SearchMode.BUILT_IN, native, onUpdateSearchMode)
        }
        if (enableSearch || flagged) {
            SearchFooter(settings, local, onSelectProvider) { onUpdateSearchMode(SearchMode.OFF) }
        }
    }
}

@Composable
private fun ModeOption(modifier: Modifier, mode: SearchMode, selected: Boolean, update: (SearchMode) -> Unit) {
    val local = mode == SearchMode.LOCAL
    val title = if (local) R.string.search_picker_local_title else R.string.search_picker_model_title
    val detail = if (local) R.string.search_picker_local_description else R.string.search_picker_model_description
    val symbol = if (local) HugeIcons.GlobalSearch else HugeIcons.AiSearch02
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (selected) colors.primaryContainer else colors.surfaceContainerHigh)
    Card(
        onClick = { update(if (selected) SearchMode.OFF else mode) },
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = fill),
        border = if (selected) BorderStroke(2.dp, colors.primary) else null,
    ) {
        Box(Modifier.fillMaxWidth().padding(16.dp)) {
            Column {
                val ink = if (selected) colors.primary else colors.onSurface
                val badge = ink.copy(alpha = if (selected) 0.12f else 0.06f)
                Box(Modifier.size(40.dp).background(badge, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(symbol, null, Modifier.size(22.dp), tint = ink)
                }
                Spacer(Modifier.height(12.dp))
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(stringResource(detail), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (selected) {
                Icon(HugeIcons.CheckmarkCircle02, null, Modifier.align(Alignment.TopEnd).size(20.dp), tint = colors.primary)
            }
        }
    }
}

@Composable
private fun SearchFooter(settings: Settings, local: Boolean, choose: () -> Unit, disable: () -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        if (local) {
            val currentService = settings.searchServices.getOrNull(settings.searchServiceSelected)
            TextButton(onClick = choose) {
                Text(
                    text = buildString {
                        append(stringResource(R.string.search_picker_select_provider))
                        currentService?.let { append(" · ${it.displayName}") }
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = HugeIcons.ArrowRight01,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(16.dp)
                )
            }
        }
        TextButton(
            onClick = disable,
            colors = ButtonDefaults.textButtonColors(
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        ) {
            Icon(
                imageVector = HugeIcons.Cancel01,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = stringResource(R.string.search_picker_turn_off),
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}

@Composable
private fun SearchProviderPicker(
    settings: Settings,
    onUpdateSearchService: (Int) -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.7f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(HugeIcons.ArrowLeft01, contentDescription = null)
            }
            Text(
                text = stringResource(R.string.search_picker_select_provider),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }
        LazyVerticalGrid(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            columns = GridCells.Adaptive(150.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            itemsIndexed(settings.searchServices, key = { _, service -> service.id }) { index, service ->
                ProviderTile(service, settings.searchServiceSelected == index) { onUpdateSearchService(index) }
            }
        }
    }
}

@Composable
private fun ProviderTile(service: SearchServiceOptions, selected: Boolean, choose: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (selected) palette.primaryContainer else palette.surface)
    val ink by animateColorAsState(if (selected) palette.onPrimaryContainer else palette.onSurface)
    Card(
        colors = CardDefaults.cardColors(containerColor = fill, contentColor = ink),
        onClick = choose,
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth(),
            Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
        ) {
            AutoAIIcon(name = service.displayName, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f)) {
                Text(service.displayName, style = MaterialTheme.typography.titleMedium)
                SearchAbilityTagLine(options = service, modifier = Modifier)
            }
        }
    }
}
