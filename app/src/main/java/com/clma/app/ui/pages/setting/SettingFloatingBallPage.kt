package com.clma.app.ui.pages.setting

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import com.clma.app.service.EdgeBarPhoto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import com.clma.app.ui.theme.SettingsTopBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.ui.theme.SettingsSwitch as Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.data.datastore.EdgeBarColor
import com.clma.app.data.datastore.EdgeBarStyle
import com.clma.app.service.EdgeBarLook
import com.clma.app.service.EdgeBarView
import com.clma.app.service.FloatingBallService
import com.clma.app.ui.components.nav.BackButton
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.components.ui.Select
import com.clma.app.ui.theme.CustomColors
import com.clma.app.utils.plus
import org.koin.androidx.compose.koinViewModel

/**
 * Settings for the always-available edge bar (it replaced the floating ball): master switch, the
 * SYSTEM_ALERT_WINDOW grant it depends on, the colour swatch, and a preview of the bar.
 */
@Composable
fun SettingFloatingBallPage(vm: SettingVM = koinViewModel()) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()

    var overlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }

    fun overlaySettingsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }

    fun applyEnabled(enabled: Boolean) {
        FloatingBallService.setEnabled(context, enabled)
        if (enabled && !Settings.canDrawOverlays(context)) {
            // Can't show anything without the grant: send the user straight to it. Returning to
            // this page re-checks and starts the bar (see the resume observer below).
            context.startActivity(overlaySettingsIntent())
        }
    }

    // Re-check the grant on resume (the user comes back from the system settings page) and, if
    // the switch is on, start the bar now that it can actually be shown.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, settings.floatingBallEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                overlayGranted = Settings.canDrawOverlays(context)
                if (overlayGranted && settings.floatingBallEnabled) {
                    FloatingBallService.start(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            SettingsTopBar(
                title = { Text(stringResource(R.string.setting_floating_ball_page_title)) },
                navigationIcon = { BackButton() },


            )
        },

        containerColor = CustomColors.topBarColors.containerColor,
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding + PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                CardGroup(modifier = Modifier.padding(horizontal = 8.dp)) {
                    item(
                        headlineContent = {
                            Text(stringResource(R.string.setting_floating_ball_enable_title))
                        },
                        supportingContent = {
                            Text(stringResource(R.string.setting_floating_ball_enable_desc))
                        },
                        trailingContent = {
                            Switch(
                                checked = settings.floatingBallEnabled,
                                onCheckedChange = { applyEnabled(it) },
                            )
                        },
                    )
                    item(
                        headlineContent = {
                            Text(stringResource(R.string.setting_floating_ball_task_card_title))
                        },
                        supportingContent = {
                            Text(stringResource(R.string.setting_floating_ball_task_card_desc))
                        },
                        trailingContent = {
                            Switch(
                                checked = settings.displaySetting.edgeBarTaskCard,
                                onCheckedChange = { checked ->
                                    vm.updateSettings {
                                        it.copy(displaySetting = it.displaySetting.copy(edgeBarTaskCard = checked))
                                    }
                                },
                            )
                        },
                    )
                    item(
                        headlineContent = {
                            Text(stringResource(R.string.setting_floating_ball_done_tap_title))
                        },
                        supportingContent = {
                            Text(stringResource(R.string.setting_floating_ball_done_tap_desc))
                        },
                        trailingContent = {
                            Select(
                                options = listOf(true, false),
                                selectedOption = settings.displaySetting.edgeBarDoneTapOpensChatBox,
                                onOptionSelected = { opensChatBox ->
                                    vm.updateSettings {
                                        it.copy(
                                            displaySetting = it.displaySetting.copy(
                                                edgeBarDoneTapOpensChatBox = opensChatBox,
                                            )
                                        )
                                    }
                                },
                                optionToString = { opensChatBox ->
                                    stringResource(
                                        if (opensChatBox) {
                                            R.string.setting_floating_ball_done_tap_chat_box
                                        } else {
                                            R.string.setting_floating_ball_done_tap_app
                                        }
                                    )
                                },
                                containerColor = CustomColors.listItemColors.containerColor,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.width(130.dp),
                            )
                        },
                    )
                    item(
                        onClick = {
                            if (!overlayGranted) context.startActivity(overlaySettingsIntent())
                        },
                        headlineContent = {
                            Text(stringResource(R.string.setting_floating_ball_overlay_title))
                        },
                        supportingContent = {
                            Text(
                                stringResource(
                                    if (overlayGranted) {
                                        R.string.setting_floating_ball_overlay_granted
                                    } else {
                                        R.string.setting_floating_ball_overlay_required
                                    }
                                )
                            )
                        },
                        trailingContent = {
                            if (!overlayGranted) {
                                TextButton(onClick = { context.startActivity(overlaySettingsIntent()) }) {
                                    Text(stringResource(R.string.setting_floating_ball_overlay_grant))
                                }
                            }
                        },
                    )
                }
            }

            item {
                CardGroup(modifier = Modifier.padding(horizontal = 8.dp)) {
                    item(
                        headlineContent = { Text(stringResource(R.string.floating_bar_style_title)) },
                        supportingContent = {
                            Column {
                                val style = settings.displaySetting.edgeBarStyle
                                val select: (EdgeBarStyle) -> Unit = { next ->
                                    vm.updateSettings { it.copy(displaySetting = it.displaySetting.copy(edgeBarStyle = next)) }
                                }
                                EdgeBarGallery(settings.floatingBallBarColor, style, select)
                                EdgePhotoPicker(style, select)
                                EdgeBehavior(settings.displaySetting) { change ->
                                    vm.updateSettings { it.copy(displaySetting = change(it.displaySetting)) }
                                }
                            }
                        },
                    )
                    item(
                        headlineContent = {
                            Text(stringResource(R.string.setting_floating_ball_color_title))
                        },
                        supportingContent = {
                            EdgeBarSwatches(
                                selected = settings.floatingBallBarColor,
                                onSelect = { color ->
                                    vm.updateSettings { it.copy(floatingBallBarColor = color) }
                                },
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        },
                    )
                    item(
                        headlineContent = {
                            Text(stringResource(R.string.setting_floating_ball_preview_title))
                        },
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(stringResource(R.string.setting_floating_ball_preview_desc))
                                EdgeBarPreview(settings.floatingBallBarColor, settings.displaySetting.edgeBarStyle, settings.displaySetting.edgePhotoSize)
                            }
                        },
                    )
                }
            }

            item {
                Text(
                    text = stringResource(R.string.setting_floating_ball_notes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
    }
}

@Composable
private fun EdgeBehavior(look: DisplaySetting, update: ((DisplaySetting) -> DisplaySetting) -> Unit) {
    if (look.edgeBarStyle.usesPhoto) {
        var size by remember(look.edgePhotoSize) { mutableStateOf(look.edgePhotoSize.coerceIn(24, 64).toFloat()) }
        Text(stringResource(R.string.edge_photo_size, size.toInt()))
        Slider(
            value = size,
            onValueChange = { size = it },
            valueRange = 24f..64f,
            steps = 39,
            onValueChangeFinished = { update { it.copy(edgePhotoSize = size.toInt()) } },
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.edge_hide), Modifier.weight(1f))
        Switch(checked = look.edgeHalfHide, onCheckedChange = { enabled -> update { it.copy(edgeHalfHide = enabled) } })
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.edge_fade), Modifier.weight(1f))
        Switch(checked = look.edgeIdleFade, onCheckedChange = { enabled -> update { it.copy(edgeIdleFade = enabled) } })
    }
}

@Composable
private fun EdgePhotoPicker(style: EdgeBarStyle, select: (EdgeBarStyle) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photo by EdgeBarPhoto.photo.collectAsStateWithLifecycle()
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { EdgeBarPhoto.load(context) }
    fun change(uri: Uri?) {
        busy = true
        scope.launch {
            try {
                EdgeBarPhoto.replace(context, uri)
                if (uri != null && !style.usesPhoto) select(EdgeBarStyle.AVATAR)
                if (uri == null && style.usesPhoto) {
                    select(EdgeBarStyle.CAPSULE)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(context, R.string.edge_photo_error, Toast.LENGTH_SHORT).show()
            } finally {
                busy = false
            }
        }
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) change(uri)
    }
    Row {
        TextButton(enabled = !busy, onClick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }) {
            Text(stringResource(if (photo == null) R.string.edge_photo_pick else R.string.edge_photo_change))
        }
        if (photo != null) {
            TextButton(enabled = !busy, onClick = { change(null) }) { Text(stringResource(R.string.edge_photo_remove)) }
        }
    }
    Text(stringResource(R.string.edge_photo_hint), style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun EdgeBarGallery(color: EdgeBarColor, current: EdgeBarStyle, onSelect: (EdgeBarStyle) -> Unit) {
    val photo by EdgeBarPhoto.photo.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EdgeBarStyle.entries.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { style ->
                    val active = style == current
                    Column(
                        modifier = Modifier.weight(1f).clip(shape)
                            .background(if (active) scheme.secondaryContainer else scheme.surfaceContainerHigh)
                            .border(1.dp, if (active) scheme.primary else Color.Transparent, shape)
                            .clickable(role = Role.RadioButton) { onSelect(style) }
                            .semantics { selected = active }
                            .padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.height(32.dp), contentAlignment = Alignment.Center) {
                            AndroidView(
                                factory = { EdgeBarView(it).apply { horizontal = true } },
                                modifier = Modifier.width(style.length.dp).height(style.width.dp),
                                update = {
                                    it.photo = photo
                                    it.barStyle = style
                                    it.barColor = color
                                    it.darkMode = dark
                                },
                            )
                        }
                        Text(
                            text = stringResource(style.labelRes()),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (active) scheme.onSecondaryContainer else scheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

/** Every swatch shows the two theme variants side by side. */
@Composable
private fun EdgeBarSwatches(
    selected: EdgeBarColor,
    onSelect: (EdgeBarColor) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ring = MaterialTheme.colorScheme.primary
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EdgeBarColor.entries.chunked(5).forEach { tones ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                tones.forEach { color ->
                    val isSelected = color == selected
                    val label = stringResource(color.labelRes())
                    Box(
                        modifier = Modifier
                            .weight(1f).height(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .border(
                                width = if (isSelected) 2.dp else 0.dp,
                                color = if (isSelected) ring else Color.Transparent,
                                shape = RoundedCornerShape(16.dp),
                            )
                            .clickable(role = Role.RadioButton) { onSelect(color) }
                            .semantics {
                                contentDescription = label
                                this.selected = isSelected
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        EdgeBarToneSwatch(color)
                    }
                }
            }
        }
        Text(stringResource(selected.labelRes()), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun EdgeBarToneSwatch(color: EdgeBarColor) {
    Canvas(modifier = Modifier.size(30.dp)) {
        drawArc(Color(0xFFF1F1F4), 90f, 180f, useCenter = true)
        drawArc(Color(0xFF1E1E22), 270f, 180f, useCenter = true)
        drawArc(Color(color.colors(false).face), 90f, 180f, useCenter = true)
        drawArc(Color(color.colors(true).face), 270f, 180f, useCenter = true)
        val stroke = 1.dp.toPx()
        drawCircle(
            color = Color(color.colors(false).rim),
            radius = size.minDimension / 2f - stroke / 2f,
            style = Stroke(width = stroke),
        )
    }
}

/** Use the actual overlay renderer so orientation, thickness, highlights and rim cannot drift. */
@Composable
private fun EdgeBarPreview(color: EdgeBarColor, style: EdgeBarStyle, size: Int) {
    val photo by EdgeBarPhoto.photo.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(false, true).forEach { dark ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val backdrop = if (dark) Color(0xFF1E1E22) else Color(0xFFF1F1F4)
                AndroidView(
                    factory = { context -> EdgeBarView(context) },
                    modifier = Modifier.fillMaxWidth().height((EdgeBarLook.TOUCH_HEIGHT_DP + 12f).dp)
                        .clip(RoundedCornerShape(12.dp)).background(backdrop),
                    update = { view ->
                        view.imageSize = size
                        view.photo = photo
                        view.barColor = color
                        view.barStyle = style
                        view.darkMode = dark
                    },
                )
                Text(
                    text = stringResource(if (dark) R.string.setting_page_color_mode_dark else R.string.setting_page_color_mode_light),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun EdgeBarStyle.labelRes(): Int = when (this) {
    EdgeBarStyle.CAPSULE -> R.string.floating_bar_style_capsule
    EdgeBarStyle.LINE -> R.string.floating_bar_style_line
    EdgeBarStyle.GLASS -> R.string.floating_bar_style_glass
    EdgeBarStyle.RECTANGLE -> R.string.floating_bar_style_rectangle
    EdgeBarStyle.DOT -> R.string.floating_bar_style_dot
    EdgeBarStyle.GRIP -> R.string.floating_bar_style_grip
    EdgeBarStyle.BEADS -> R.string.floating_bar_style_beads
    EdgeBarStyle.STICKER -> R.string.floating_bar_style_sticker
    EdgeBarStyle.ISLAND -> R.string.floating_bar_style_island
    EdgeBarStyle.AVATAR -> R.string.floating_bar_style_avatar
    EdgeBarStyle.TILE -> R.string.floating_bar_style_tile
    EdgeBarStyle.WAVE -> R.string.floating_bar_style_wave
}

private fun EdgeBarColor.labelRes(): Int = when (this) {
    EdgeBarColor.FOLLOW_THEME -> R.string.setting_floating_ball_color_follow_theme
    EdgeBarColor.LIGHT_GRAY -> R.string.setting_floating_ball_color_light_gray
    EdgeBarColor.BLACK -> R.string.setting_floating_ball_color_black
    EdgeBarColor.WHITE -> R.string.setting_floating_ball_color_white
    EdgeBarColor.BLUE -> R.string.setting_floating_ball_color_blue
    EdgeBarColor.TEAL -> R.string.setting_floating_ball_color_teal
    EdgeBarColor.IRIS -> R.string.setting_floating_ball_color_iris
    EdgeBarColor.ROSE -> R.string.setting_floating_ball_color_rose
    EdgeBarColor.APRICOT -> R.string.setting_floating_ball_color_apricot
    EdgeBarColor.SAGE -> R.string.setting_floating_ball_color_sage
}
