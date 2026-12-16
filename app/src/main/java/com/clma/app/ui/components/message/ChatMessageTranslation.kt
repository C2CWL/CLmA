package com.clma.app.ui.components.message

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.LanguageCircle
import com.clma.app.R
import com.clma.app.ui.components.richtext.MarkdownBlock
import java.util.Locale

internal fun translationChoices(): List<Pair<Locale, Int>> = listOf(
    Locale.SIMPLIFIED_CHINESE to R.string.language_simplified_chinese,
    Locale.ENGLISH to R.string.language_english,
    Locale.TRADITIONAL_CHINESE to R.string.language_traditional_chinese,
    Locale.JAPANESE to R.string.language_japanese,
    Locale.KOREAN to R.string.language_korean,
    Locale.FRENCH to R.string.language_french,
    Locale.GERMAN to R.string.language_german,
    Locale.forLanguageTag("es-ES") to R.string.language_spanish,
    Locale.ITALIAN to R.string.language_italian,
    Locale.forLanguageTag("ar") to R.string.language_arabic,
    Locale.forLanguageTag("fa") to R.string.language_persian,
    Locale.forLanguageTag("ur") to R.string.language_urdu,
)

@Composable
fun LanguageSelectionDialog(
    onLanguageSelected: (Locale) -> Unit,
    onClearTranslation: () -> Unit = {},
    onDismissRequest: () -> Unit
) {
    val options = remember { translationChoices() }
    ModalBottomSheet(
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        onDismissRequest = onDismissRequest,
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                stringResource(R.string.translation_language_selection_title),
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.headlineSmall,
            )
            LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(options, key = { it.first.toLanguageTag() }) { (locale, title) ->
                    TranslationOption(title, { onLanguageSelected(locale) }) {
                        Icon(HugeIcons.LanguageCircle, null, Modifier.size(24.dp))
                    }
                }
                item {
                    TranslationOption(R.string.translation_clear, onClearTranslation) {
                        Icon(HugeIcons.Cancel01, null)
                    }
                }
            }
        }
    }
}

@Composable
private fun TranslationOption(title: Int, choose: () -> Unit, icon: @Composable () -> Unit) {
    Card(shape = MaterialTheme.shapes.medium, onClick = choose) {
        Row(
            Modifier.padding(16.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon()
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
fun CollapsibleTranslationText(
    content: String,
    onClickCitation: (String) -> Unit
) {
    if (content.isBlank()) return
    var collapsed by remember { mutableStateOf(false) }
    Spacer(Modifier.height(12.dp))
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
        modifier = Modifier.padding(vertical = 8.dp),
    )
    TranslationHeading(collapsed) { collapsed = !collapsed }
    AnimatedVisibility(
        visible = !collapsed,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        Card(
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) {
            if (content == stringResource(R.string.translating)) {
                TranslationProgress()
            } else {
                MarkdownBlock(
                    modifier = Modifier.padding(12.dp).animateContentSize(),
                    content = content,
                    onClickCitation = onClickCitation,
                )
            }
        }
    }
}

@Composable
private fun TranslationHeading(collapsed: Boolean, toggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(HugeIcons.LanguageCircle, null, Modifier.size(16.dp), tint = colors.primary)
            Text(
                stringResource(R.string.translation_text),
                color = colors.primary,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.titleSmall,
            )
        }
        IconButton(onClick = toggle, modifier = Modifier.size(32.dp)) {
            val description = if (collapsed) R.string.expand_translation else R.string.collapse_translation
            Icon(
                if (collapsed) HugeIcons.ArrowDown01 else HugeIcons.ArrowUp01,
                stringResource(description),
                Modifier.size(16.dp),
                tint = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TranslationProgress() {
    Row(
        Modifier.padding(12.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CircularProgressIndicator(Modifier.size(16.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 2.dp)
        Text(
            stringResource(R.string.translating),
            Modifier.graphicsLayer(alpha = translationOpacity()),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun translationOpacity(): Float {
    if (com.clma.app.powersave.LocalPowerSaving.current) return 1f
    return rememberInfiniteTransition(label = "loading").animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Reverse),
        label = "alpha",
    ).value
}
