package com.clma.app.ui.pages.translator

import android.content.ClipData
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Clipboard
import me.rerere.hugeicons.stroke.LanguageCircle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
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
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dokar.sonner.ToastType
import kotlinx.coroutines.launch
import com.clma.ai.provider.ModelType
import com.clma.app.ui.hooks.rememberSyncedTextField
import com.clma.app.R
import com.clma.app.ui.components.ui.AppDropdownMenuItem
import com.clma.app.ui.components.ui.AppExposedDropdownMenu
import com.clma.app.ui.components.ai.ModelSelector
import com.clma.app.ui.components.nav.BackButton
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.SettingsTopBar
import com.clma.app.utils.getText
import org.koin.androidx.compose.koinViewModel
import java.util.Locale

@Composable
fun TranslatorPage(vm: TranslatorVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val inputText by vm.inputText.collectAsStateWithLifecycle()
    val translatedText by vm.translatedText.collectAsStateWithLifecycle()
    val targetLanguage by vm.targetLanguage.collectAsStateWithLifecycle()
    val translating by vm.translating.collectAsStateWithLifecycle()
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
                actions = {
                    ModelSelector(
                        modelId = settings.translateModeId,
                        onSelect = {
                            vm.updateSettings(settings.copy(translateModeId = it.id))
                        },
                        providers = settings.providers,
                        type = ModelType.CHAT,
                        onlyIcon = true,
                        allowClear = true,
                    )
                }
            )
        },
        bottomBar = {
            BottomBar(
                translating = translating,
                onTranslate = {
                    vm.translate()
                },
                onCancelTranslation = {
                    vm.cancelTranslation()
                },
                onLanguageSelected = {
                    vm.updateTargetLanguage(it)
                },
                targetLanguage = targetLanguage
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
            // Local, IME-safe state; the collected StateFlow value lags a frame behind the IME.
            val inputField = rememberSyncedTextField(inputText, key = Unit) { vm.updateInputText(it) }
            TranslationCard {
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
private fun LanguageSelector(
    targetLanguage: Locale,
    onLanguageSelected: (Locale) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    @Composable
    fun getLanguageDisplayName(locale: Locale): String {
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

    Box(
        modifier = modifier
    ) {
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it }
        ) {
            OutlinedTextField(
                value = getLanguageDisplayName(targetLanguage),
                onValueChange = {},
                readOnly = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth(),
                singleLine = true,
                shape = SettingsDesign.SearchShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    disabledBorderColor = Color.Transparent
                )
            )

            AppExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                Locales.forEach { language ->
                    AppDropdownMenuItem(
                        text = { Text(getLanguageDisplayName(language)) },
                        selected = language == targetLanguage,
                        onClick = {
                            onLanguageSelected(language)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomBar(
    targetLanguage: Locale,
    onLanguageSelected: (Locale) -> Unit,
    translating: Boolean,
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
            LanguageSelector(
                targetLanguage = targetLanguage,
                onLanguageSelected = onLanguageSelected,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = if (translating) onCancelTranslation else onTranslate,
                shape = SettingsDesign.SearchShape,
                modifier = Modifier.heightIn(min = 48.dp),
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
                    stringResource(if (translating) R.string.translator_page_cancel else R.string.translator_page_translate),
                    modifier = Modifier.padding(start = if (translating) 0.dp else 6.dp),
                )
            }
        }
    }
}
