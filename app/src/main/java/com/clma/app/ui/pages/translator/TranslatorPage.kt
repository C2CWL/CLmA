package com.clma.app.ui.pages.translator

import android.content.ClipData
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.ai.provider.ModelType
import com.clma.app.R
import com.clma.app.data.ai.local.OfflinePackState
import com.clma.app.data.ai.local.TranslationEngineChoice
import com.clma.app.ui.components.ai.ModelListSheet
import com.clma.app.ui.components.ai.rememberModelListState
import com.clma.app.ui.components.nav.BackButton
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.components.ui.CardGroupScope
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.hooks.rememberSyncedTextField
import com.clma.app.ui.theme.SettingsChrome
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.SettingsTopBar
import com.clma.app.utils.getText
import com.dokar.sonner.ToastType
import java.util.Locale
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Clipboard
import me.rerere.hugeicons.stroke.LanguageCircle
import me.rerere.hugeicons.stroke.Tick01
import org.koin.androidx.compose.koinViewModel

@Composable
fun TranslatorPage(vm: TranslatorVM = koinViewModel()) = SettingsChrome {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val input by vm.inputText.collectAsStateWithLifecycle()
    val output by vm.translatedText.collectAsStateWithLifecycle()
    val target by vm.targetLanguage.collectAsStateWithLifecycle()
    val busy by vm.translating.collectAsStateWithLifecycle()
    val fetching by vm.downloading.collectAsStateWithLifecycle()
    val info by vm.packInfo.collectAsStateWithLifecycle()
    val engine = settings.translationEngine
    val tag = settings.translationOfflineSourceTag
    val pack = info?.takeIf { it.choice == engine && it.source == tag && it.target == target }
    val models = rememberModelListState(settings.translateModeId, settings.providers, ModelType.CHAT)
    val useModel = engine == TranslationEngineChoice.MODEL
    if (useModel) {
        ModelListSheet(onSelect = { vm.setTranslationModel(it.id) }, state = models)
    }

    LaunchedEffect(engine, tag, target, fetching) {
        if (!fetching) vm.refreshPackState(engine, tag, target)
    }
    val clipboard = LocalClipboard.current
    val messages = LocalToaster.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        vm.errorFlow.collect {
            val message = it.message ?: context.getString(R.string.translator_error_generic)
            messages.show(message, type = ToastType.Error)
        }
    }

    Scaffold(
        topBar = {
            SettingsTopBar(
                navigationIcon = { BackButton() },
                title = { Text(stringResource(R.string.translator_page_title)) },
            )
        },
        bottomBar = {
            TranslationActions(
                busy = busy,
                available = useModel || (pack?.state == OfflinePackState.READY && !fetching),
                start = vm::translate,
                cancel = vm::cancelTranslation,
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { insets ->
        Column(
            verticalArrangement = Arrangement.spacedBy(SettingsDesign.GroupGap),
            modifier = Modifier.padding(insets).fillMaxSize()
                .verticalScroll(rememberScrollState()).padding(SettingsDesign.PageInset),
        ) {
            TranslationOptions(
                vm, engine, Locale.forLanguageTag(tag), target, pack, fetching,
                models.currentModel?.let { it.displayName.ifBlank { it.modelId } },
                models::open,
            )
            val editor = rememberSyncedTextField(input, key = Unit, onValueChange = vm::updateInputText)
            TextPanel(R.string.translator_layout_input) {
                OutlinedTextField(
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyLarge,
                    minLines = 4,
                    maxLines = 10,
                    value = editor.value,
                    onValueChange = editor::onValueChange,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        disabledBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                    ),
                    placeholder = {
                        Text(
                            stringResource(R.string.translator_page_input_placeholder),
                            color = SettingsDesign.secondary(),
                        )
                    },
                )
                ClipboardAction(R.string.translator_paste_text) {
                    scope.launch {
                        clipboard.getClipEntry()?.clipData?.getText()?.let(vm::updateInputText)
                    }
                }
            }
            AnimatedVisibility(busy) { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            TextPanel(R.string.translator_layout_output) {
                SelectionContainer {
                    val empty = output.isEmpty()
                    Text(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp).padding(SettingsDesign.RowInset),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (empty) SettingsDesign.secondary() else SettingsDesign.primary(),
                        text = if (empty) stringResource(R.string.translator_page_result_placeholder) else output,
                    )
                }
                AnimatedVisibility(output.isNotBlank()) {
                    Column {
                        ClipboardAction(R.string.translator_copy_result) {
                            scope.launch {
                                val data = ClipData.newPlainText(null, output)
                                clipboard.setClipEntry(ClipEntry(data))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TextPanel(title: Int, body: @Composable () -> Unit) {
    Surface(
        shape = SettingsDesign.CardShape,
        contentColor = SettingsDesign.primary(),
        color = SettingsDesign.card(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            val inset = SettingsDesign.RowInset
            Text(
                stringResource(title),
                style = MaterialTheme.typography.labelLarge,
                color = SettingsDesign.secondary(),
                modifier = Modifier.padding(start = inset, top = 12.dp, end = inset),
            )
            body()
        }
    }
}

@Composable
private fun ClipboardAction(label: Int, action: () -> Unit) {
    HorizontalDivider(color = SettingsDesign.divider(), modifier = Modifier.padding(horizontal = SettingsDesign.RowInset))
    TextButton(shape = SettingsDesign.SearchShape, modifier = Modifier.padding(horizontal = 8.dp), onClick = action) {
        Icon(HugeIcons.Clipboard, null, Modifier.size(18.dp))
        Text(stringResource(label), Modifier.padding(start = 6.dp))
    }
}

private enum class LanguageRole { Source, Target }

@Composable
private fun TranslationOptions(
    vm: TranslatorVM,
    engine: TranslationEngineChoice,
    source: Locale,
    target: Locale,
    pack: OfflinePackInfo?,
    fetching: Boolean,
    model: String?,
    openModels: () -> Unit,
) {
    var picking by remember(engine) { mutableStateOf<LanguageRole?>(null) }
    var network by remember(engine, source, target) { mutableStateOf(false) }
    val context = LocalContext.current
    val offline = engine == TranslationEngineChoice.OPEN_SOURCE
    val state = pack?.state
    EngineGroup(
        engine, TranslationEngineChoice.MODEL, R.string.translator_layout_ai,
        R.string.translator_layout_ai_description, vm::setTranslationEngine,
    ) {
        item(
            onClick = openModels,
            headlineContent = { Text(stringResource(R.string.translator_layout_select_ai_model)) },
            supportingContent = { Text(model ?: stringResource(R.string.translator_layout_no_model)) },
            trailingContent = { ForwardArrow() },
        )
    }
    EngineGroup(
        engine, TranslationEngineChoice.OPEN_SOURCE, R.string.translator_layout_offline,
        R.string.translator_layout_offline_description, vm::setTranslationEngine,
    ) {
        item(
            headlineContent = { Text(stringResource(packLabel(fetching, state))) },
            supportingContent = { if (fetching) LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) },
            trailingContent = {
                if (fetching) {
                    LabelButton(R.string.translator_page_cancel, vm::cancelDownload)
                } else if (state == OfflinePackState.NOT_DOWNLOADED) {
                    LabelButton(R.string.translator_offline_download) { network = true }
                }
            },
        )
    }
    CardGroup {
        item(
            onClick = if (offline) ({ picking = LanguageRole.Source }) else null,
            headlineContent = { Text(stringResource(R.string.translator_source_language)) },
            supportingContent = {
                val auto = R.string.translator_layout_automatic_source
                Text(if (offline) languageName(source) else stringResource(auto))
            },
            trailingContent = { if (offline) ForwardArrow() },
        )
        item(
            onClick = { picking = LanguageRole.Target },
            headlineContent = { Text(stringResource(R.string.translator_layout_target)) },
            supportingContent = { Text(languageName(target)) },
            trailingContent = { ForwardArrow() },
        )
    }

    picking?.let { role ->
        val from = role == LanguageRole.Source
        LanguageMenu(
            title = if (from) R.string.translator_source_language else R.string.translator_layout_target,
            current = if (from) source else target,
            choices = if (offline) OfflineLocales else Locales,
            close = { picking = null },
        ) {
            if (from) vm.setSourceLanguage(it) else vm.updateTargetLanguage(it)
            picking = null
        }
    }
    if (network && state == OfflinePackState.NOT_DOWNLOADED && !fetching) {
        val bytes = pack?.downloadBytes
        val downloadLabel = R.string.translator_offline_download
        fun begin(wifi: Boolean) {
            network = false
            vm.downloadTranslationPack(wifi)
        }
        AppAlertDialog(
            title = { Text(stringResource(downloadLabel)) },
            onDismissRequest = { network = false },
            confirmButton = { LabelButton(R.string.translator_offline_wifi) { begin(true) } },
            dismissButton = { LabelButton(R.string.translator_offline_any_network) { begin(false) } },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.translator_offline_oss_download))
                    if (bytes != null && bytes > 0L) {
                        val size = android.text.format.Formatter.formatShortFileSize(context, bytes)
                        Text(
                            stringResource(R.string.translator_offline_download_size, size),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            },
        )
    }
}

private fun packLabel(fetching: Boolean, state: OfflinePackState?): Int {
    if (fetching) return R.string.translator_offline_downloading
    return when (state) {
        OfflinePackState.READY -> R.string.translator_offline_ready
        OfflinePackState.UNSUPPORTED -> R.string.translator_offline_unsupported
        OfflinePackState.NOT_DOWNLOADED -> R.string.translator_offline_missing
        else -> R.string.translator_offline_checking
    }
}

@Composable
private fun EngineGroup(
    current: TranslationEngineChoice,
    option: TranslationEngineChoice,
    title: Int,
    detail: Int,
    choose: (TranslationEngineChoice) -> Unit,
    extra: CardGroupScope.() -> Unit,
) {
    val active = current == option
    CardGroup {
        item(
            onClick = { if (!active) choose(option) },
            modifier = Modifier.semantics { selected = active },
            headlineContent = { Text(stringResource(title)) },
            supportingContent = { Text(stringResource(detail)) },
            trailingContent = { ChoiceTick(active) },
        )
        if (active) extra()
    }
}

@Composable
private fun ChoiceTick(show: Boolean) {
    if (!show) return
    Icon(HugeIcons.Tick01, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
}

@Composable
private fun ForwardArrow() {
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    Icon(
        HugeIcons.ArrowRight01, null,
        tint = SettingsDesign.secondary(),
        modifier = Modifier.size(18.dp).scale(direction, 1f),
    )
}

@Composable
private fun LabelButton(label: Int, action: () -> Unit) {
    TextButton(onClick = action) { Text(stringResource(label)) }
}

private val OfflineLocales = listOf(
    Locale.SIMPLIFIED_CHINESE, Locale.ENGLISH, Locale.JAPANESE, Locale.KOREAN, Locale.GERMAN,
)

private val languageLabels by lazy {
    linkedMapOf(
        Locale.SIMPLIFIED_CHINESE to R.string.language_simplified_chinese,
        Locale.ENGLISH to R.string.language_english,
        Locale.TRADITIONAL_CHINESE to R.string.language_traditional_chinese,
        Locale.JAPANESE to R.string.language_japanese,
        Locale.KOREAN to R.string.language_korean,
        Locale.FRENCH to R.string.language_french,
        Locale.GERMAN to R.string.language_german,
        Locale.ITALIAN to R.string.language_italian,
        Locale.forLanguageTag("es-ES") to R.string.language_spanish,
        Locale.forLanguageTag("ar") to R.string.language_arabic,
        Locale.forLanguageTag("fa") to R.string.language_persian,
        Locale.forLanguageTag("ur") to R.string.language_urdu,
    )
}

private val Locales by lazy { languageLabels.keys.toList() }

@Composable
private fun languageName(locale: Locale): String {
    val label = languageLabels[locale] ?: return locale.getDisplayLanguage(Locale.getDefault())
    return stringResource(label)
}

@Composable
private fun LanguageMenu(
    title: Int,
    current: Locale,
    choices: List<Locale>,
    close: () -> Unit,
    select: (Locale) -> Unit,
) {
    val heading = stringResource(title)
    AppAlertDialog(
        title = { Text(heading) },
        onDismissRequest = close,
        confirmButton = { LabelButton(R.string.translator_page_cancel, close) },
        text = {
            val scroll = rememberScrollState()
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(scroll)) {
                CardGroup {
                    for (language in choices) {
                        val checked = language == current
                        item(
                            onClick = { select(language) },
                            modifier = Modifier.semantics { selected = checked },
                            trailingContent = { ChoiceTick(checked) },
                            headlineContent = { Text(languageName(language)) },
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun TranslationActions(busy: Boolean, available: Boolean, start: () -> Unit, cancel: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(SettingsDesign.card())) {
        HorizontalDivider(color = SettingsDesign.divider())
        val sides = WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(sides))
                .padding(horizontal = SettingsDesign.PageInset, vertical = 8.dp),
        ) {
            val palette = MaterialTheme.colorScheme
            val colors = if (busy) {
                ButtonDefaults.buttonColors(
                    contentColor = palette.onErrorContainer,
                    containerColor = palette.errorContainer,
                )
            } else {
                ButtonDefaults.buttonColors()
            }
            Button(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = SettingsDesign.SearchShape,
                colors = colors,
                enabled = busy || available,
                onClick = if (busy) cancel else start,
            ) {
                if (!busy) Icon(HugeIcons.LanguageCircle, null, Modifier.size(18.dp))
                val label = if (busy) R.string.translator_page_cancel else R.string.translator_page_translate
                Text(stringResource(label), Modifier.padding(start = if (busy) 0.dp else 6.dp))
            }
        }
    }
}
