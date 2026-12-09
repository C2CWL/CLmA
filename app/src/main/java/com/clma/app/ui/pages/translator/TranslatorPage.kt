package com.clma.app.ui.pages.translator

import android.content.ClipData
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Clipboard
import me.rerere.hugeicons.stroke.LanguageCircle
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Tick01
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dokar.sonner.ToastType
import kotlinx.coroutines.launch
import com.clma.ai.provider.ModelType
import com.clma.app.ui.hooks.rememberSyncedTextField
import com.clma.app.R
import com.clma.app.data.ai.local.OfflinePackState
import com.clma.app.data.ai.local.TranslationEngineChoice
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.components.ai.ModelListSheet
import com.clma.app.ui.components.ai.rememberModelListState
import com.clma.app.ui.components.nav.BackButton
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.theme.SettingsChrome
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.SettingsTopBar
import com.clma.app.utils.getText
import org.koin.androidx.compose.koinViewModel
import java.util.Locale

@Composable
fun TranslatorPage(vm: TranslatorVM = koinViewModel()) = SettingsChrome {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val inputText by vm.inputText.collectAsStateWithLifecycle()
    val translatedText by vm.translatedText.collectAsStateWithLifecycle()
    val targetLanguage by vm.targetLanguage.collectAsStateWithLifecycle()
    val translating by vm.translating.collectAsStateWithLifecycle()
    val downloading by vm.downloading.collectAsStateWithLifecycle()
    val packInfo by vm.packInfo.collectAsStateWithLifecycle()
    val engine = settings.translationEngine
    val sourceTag = settings.translationOfflineSourceTag
    val currentPack = packInfo?.takeIf {
        it.choice == engine && it.source == sourceTag && it.target == targetLanguage
    }
    val packState = currentPack?.state
    val modelPicker = rememberModelListState(settings.translateModeId, settings.providers, ModelType.CHAT)
    if (engine == TranslationEngineChoice.MODEL) {
        ModelListSheet(state = modelPicker, onSelect = { vm.setTranslationModel(it.id) })
    }
    LaunchedEffect(engine, sourceTag, targetLanguage, downloading) {
        if (!downloading) vm.refreshPackState(engine, sourceTag, targetLanguage)
    }
    val clipboard = LocalClipboard.current
    val toaster = LocalToaster.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    // 处理错误
    LaunchedEffect(Unit) {
        vm.errorFlow.collect { error ->
            toaster.show(
                error.message ?: context.getString(R.string.translator_error_generic),
                type = ToastType.Error,
            )
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            SettingsTopBar(
                title = {
                    Text(stringResource(R.string.translator_page_title))
                },
                navigationIcon = {
                    BackButton()
                },
            )
        },
        bottomBar = {
            BottomBar(
                translating = translating,
                canTranslate = engine == TranslationEngineChoice.MODEL || (packState == OfflinePackState.READY && !downloading),
                onTranslate = {
                    vm.translate()
                },
                onCancelTranslation = {
                    vm.cancelTranslation()
                },
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(SettingsDesign.PageInset),
            verticalArrangement = Arrangement.spacedBy(SettingsDesign.GroupGap),
        ) {
            EngineSelector(
                engine = engine,
                sourceLanguage = Locale.forLanguageTag(sourceTag),
                targetLanguage = targetLanguage,
                packState = packState,
                downloadBytes = currentPack?.downloadBytes,
                downloading = downloading,
                modelName = modelPicker.currentModel?.let { it.displayName.ifBlank { it.modelId } },
                onSelectModel = modelPicker::open,
                onEngine = vm::setTranslationEngine,
                onSource = vm::setSourceLanguage,
                onTarget = vm::updateTargetLanguage,
                onDownload = vm::downloadTranslationPack,
                onCancelDownload = vm::cancelDownload,
            )
            // Local, IME-safe state; the collected StateFlow value lags a frame behind the IME.
            val inputField = rememberSyncedTextField(inputText, key = Unit) { vm.updateInputText(it) }
            TranslationCard {
                TranslationSectionLabel(stringResource(R.string.translator_layout_input))
                OutlinedTextField(
                    value = inputField.value,
                    onValueChange = inputField::onValueChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(stringResource(R.string.translator_page_input_placeholder), color = SettingsDesign.secondary())
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        disabledBorderColor = Color.Transparent,
                    ),
                    minLines = 4,
                    maxLines = 10,
                    textStyle = MaterialTheme.typography.bodyLarge,
                )
                HorizontalDivider(Modifier.padding(horizontal = SettingsDesign.RowInset), color = SettingsDesign.divider())
                TextButton(
                    onClick = {
                        scope.launch {
                            clipboard.getClipEntry()?.clipData?.getText()?.let { vm.updateInputText(it) }
                        }
                    },
                    modifier = Modifier.padding(horizontal = 8.dp),
                    shape = SettingsDesign.SearchShape,
                ) {
                    Icon(HugeIcons.Clipboard, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.translator_paste_text), modifier = Modifier.padding(start = 6.dp))
                }
            }

            AnimatedVisibility(translating) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            TranslationCard {
                TranslationSectionLabel(stringResource(R.string.translator_layout_output))
                SelectionContainer {
                    Text(
                        text = translatedText.ifEmpty { stringResource(R.string.translator_page_result_placeholder) },
                        color = if (translatedText.isEmpty()) SettingsDesign.secondary() else SettingsDesign.primary(),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp).padding(SettingsDesign.RowInset),
                    )
                }
                AnimatedVisibility(translatedText.isNotBlank()) {
                    Column {
                        HorizontalDivider(Modifier.padding(horizontal = SettingsDesign.RowInset), color = SettingsDesign.divider())
                        TextButton(
                            onClick = {
                                scope.launch {
                                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(null, translatedText)))
                                }
                            },
                            modifier = Modifier.padding(horizontal = 8.dp),
                            shape = SettingsDesign.SearchShape,
                        ) {
                            Icon(HugeIcons.Clipboard, null, Modifier.size(18.dp))
                            Text(stringResource(R.string.translator_copy_result), modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TranslationCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = SettingsDesign.card(),
        contentColor = SettingsDesign.primary(),
        shape = SettingsDesign.CardShape,
    ) {
        Column { content() }
    }
}

@Composable
private fun EngineSelector(
    engine: TranslationEngineChoice,
    sourceLanguage: Locale,
    targetLanguage: Locale,
    packState: OfflinePackState?,
    downloadBytes: Long?,
    downloading: Boolean,
    modelName: String?,
    onSelectModel: () -> Unit,
    onEngine: (TranslationEngineChoice) -> Unit,
    onSource: (Locale) -> Unit,
    onTarget: (Locale) -> Unit,
    onDownload: (Boolean) -> Unit,
    onCancelDownload: () -> Unit,
) {
    var languageRole by remember(engine) { mutableStateOf<LanguageRole?>(null) }
    var chooseNetwork by remember(engine, sourceLanguage, targetLanguage) { mutableStateOf(false) }
    val context = LocalContext.current
    CardGroup {
        item(
            modifier = Modifier.semantics { selected = engine == TranslationEngineChoice.MODEL },
            headlineContent = { Text(stringResource(R.string.translator_layout_ai)) },
            supportingContent = { Text(stringResource(R.string.translator_layout_ai_description)) },
            trailingContent = { EngineCheck(engine == TranslationEngineChoice.MODEL) },
            onClick = { if (engine != TranslationEngineChoice.MODEL) onEngine(TranslationEngineChoice.MODEL) },
        )
        if (engine == TranslationEngineChoice.MODEL) {
            item(
                headlineContent = { Text(stringResource(R.string.translator_layout_select_ai_model)) },
                supportingContent = {
                    Text(modelName ?: stringResource(R.string.translator_layout_no_model))
                },
                trailingContent = { TranslatorChevron() },
                onClick = onSelectModel,
            )
        }
    }
    CardGroup {
        item(
            modifier = Modifier.semantics { selected = engine == TranslationEngineChoice.OPEN_SOURCE },
            headlineContent = { Text(stringResource(R.string.translator_layout_offline)) },
            supportingContent = { Text(stringResource(R.string.translator_layout_offline_description)) },
            trailingContent = { EngineCheck(engine == TranslationEngineChoice.OPEN_SOURCE) },
            onClick = {
                if (engine != TranslationEngineChoice.OPEN_SOURCE) onEngine(TranslationEngineChoice.OPEN_SOURCE)
            },
        )
        if (engine == TranslationEngineChoice.OPEN_SOURCE) {
            item(
                headlineContent = {
                    Text(stringResource(
                        when {
                            downloading -> R.string.translator_offline_downloading
                            packState == OfflinePackState.READY -> R.string.translator_offline_ready
                            packState == OfflinePackState.UNSUPPORTED -> R.string.translator_offline_unsupported
                            packState == OfflinePackState.NOT_DOWNLOADED -> R.string.translator_offline_missing
                            else -> R.string.translator_offline_checking
                        }
                    ))
                },
                supportingContent = {
                    if (downloading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                },
                trailingContent = {
                    if (downloading) {
                        TextButton(onClick = onCancelDownload) { Text(stringResource(R.string.translator_page_cancel)) }
                    } else if (packState == OfflinePackState.NOT_DOWNLOADED) {
                        TextButton(onClick = { chooseNetwork = true }) {
                            Text(stringResource(R.string.translator_offline_download))
                        }
                    }
                },
            )
        }
    }
    CardGroup {
        item(
            headlineContent = { Text(stringResource(R.string.translator_source_language)) },
            supportingContent = {
                Text(if (engine == TranslationEngineChoice.OPEN_SOURCE) languageName(sourceLanguage)
                else stringResource(R.string.translator_layout_automatic_source))
            },
            trailingContent = { if (engine == TranslationEngineChoice.OPEN_SOURCE) TranslatorChevron() },
            onClick = if (engine == TranslationEngineChoice.OPEN_SOURCE) ({ languageRole = LanguageRole.Source }) else null,
        )
        item(
            headlineContent = { Text(stringResource(R.string.translator_layout_target)) },
            supportingContent = { Text(languageName(targetLanguage)) },
            trailingContent = { TranslatorChevron() },
            onClick = { languageRole = LanguageRole.Target },
        )
    }
    languageRole?.let { role ->
        val isSource = role == LanguageRole.Source
        LanguagePickerDialog(
            title = stringResource(if (isSource) R.string.translator_source_language else R.string.translator_layout_target),
            selectedLocale = if (isSource) sourceLanguage else targetLanguage,
            options = if (engine == TranslationEngineChoice.OPEN_SOURCE) OfflineLocales else Locales,
            onDismiss = { languageRole = null },
            onSelect = { locale ->
                if (isSource) onSource(locale) else onTarget(locale)
                languageRole = null
            },
        )
    }
    if (chooseNetwork && packState == OfflinePackState.NOT_DOWNLOADED && !downloading) {
        AppAlertDialog(
            onDismissRequest = { chooseNetwork = false },
            title = { Text(stringResource(R.string.translator_offline_download)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.translator_offline_oss_download))
                    if (downloadBytes != null && downloadBytes > 0L) {
                        Text(
                            stringResource(
                                R.string.translator_offline_download_size,
                                android.text.format.Formatter.formatShortFileSize(context, downloadBytes),
                            ),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { chooseNetwork = false; onDownload(true) }) {
                    Text(stringResource(R.string.translator_offline_wifi))
                }
            },
            dismissButton = {
                TextButton(onClick = { chooseNetwork = false; onDownload(false) }) {
                    Text(stringResource(R.string.translator_offline_any_network))
                }
            },
        )
    }
}

private enum class LanguageRole { Source, Target }

@Composable
private fun EngineCheck(active: Boolean) {
    if (active) Icon(HugeIcons.Tick01, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
}

@Composable
private fun TranslatorChevron() {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Icon(
        HugeIcons.ArrowRight01, null,
        Modifier.size(18.dp).scale(scaleX = if (rtl) -1f else 1f, scaleY = 1f),
        tint = SettingsDesign.secondary(),
    )
}

@Composable
private fun TranslationSectionLabel(label: String) {
    Text(
        text = label,
        modifier = Modifier.padding(start = SettingsDesign.RowInset, top = 12.dp, end = SettingsDesign.RowInset),
        color = SettingsDesign.secondary(),
        style = MaterialTheme.typography.labelLarge,
    )
}

private val OfflineLocales = listOf(
    Locale.SIMPLIFIED_CHINESE, Locale.ENGLISH, Locale.JAPANESE, Locale.KOREAN, Locale.GERMAN,
)

private val Locales by lazy {
    listOf(
        Locale.SIMPLIFIED_CHINESE,
        Locale.ENGLISH,
        Locale.TRADITIONAL_CHINESE,
        Locale.JAPANESE,
        Locale.KOREAN,
        Locale.FRENCH,
        Locale.GERMAN,
        Locale.ITALIAN,
        Locale.forLanguageTag("es-ES"),
        Locale.forLanguageTag("ar"),
        Locale.forLanguageTag("fa"),
        Locale.forLanguageTag("ur")
    )
}

@Composable
private fun languageName(locale: Locale): String {
    return when (locale) {
        Locale.SIMPLIFIED_CHINESE -> stringResource(R.string.language_simplified_chinese)
        Locale.ENGLISH -> stringResource(R.string.language_english)
        Locale.TRADITIONAL_CHINESE -> stringResource(R.string.language_traditional_chinese)
        Locale.JAPANESE -> stringResource(R.string.language_japanese)
        Locale.KOREAN -> stringResource(R.string.language_korean)
        Locale.FRENCH -> stringResource(R.string.language_french)
        Locale.GERMAN -> stringResource(R.string.language_german)
        Locale.ITALIAN -> stringResource(R.string.language_italian)
        Locale.forLanguageTag("es-ES") -> stringResource(R.string.language_spanish)
        Locale.forLanguageTag("ar") -> stringResource(R.string.language_arabic)
        Locale.forLanguageTag("fa") -> stringResource(R.string.language_persian)
        Locale.forLanguageTag("ur") -> stringResource(R.string.language_urdu)
        else -> locale.getDisplayLanguage(Locale.getDefault())
    }
}


@Composable
private fun LanguagePickerDialog(
    title: String,
    selectedLocale: Locale,
    options: List<Locale>,
    onDismiss: () -> Unit,
    onSelect: (Locale) -> Unit,
) {
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                CardGroup {
                    options.forEach { option ->
                        val active = option == selectedLocale
                        item(
                            modifier = Modifier.semantics { selected = active },
                            headlineContent = { Text(languageName(option)) },
                            trailingContent = { EngineCheck(active) },
                            onClick = { onSelect(option) },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.translator_page_cancel)) } },
    )
}

@Composable
private fun BottomBar(
    translating: Boolean,
    canTranslate: Boolean,
    onTranslate: () -> Unit,
    onCancelTranslation: () -> Unit
) {
    Column(Modifier.fillMaxWidth().background(SettingsDesign.card())) {
        HorizontalDivider(color = SettingsDesign.divider())
        Row(
            modifier = Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = SettingsDesign.PageInset, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = if (translating) onCancelTranslation else onTranslate,
                enabled = translating || canTranslate,
                shape = SettingsDesign.SearchShape,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                colors = if (translating) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                } else ButtonDefaults.buttonColors(),
            ) {
                if (!translating) {
                    Icon(HugeIcons.LanguageCircle, null, Modifier.size(18.dp))
                }
                Text(
                    stringResource(
                        when {
                            translating -> R.string.translator_page_cancel
                            else -> R.string.translator_page_translate
                        }
                    ),
                    modifier = Modifier.padding(start = if (translating) 0.dp else 6.dp),
                )
            }
        }
    }
}
