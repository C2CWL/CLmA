package com.clma.app.ui.components.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import top.yukonga.miuix.kmp.window.WindowListPopup

/** Miuix dialog that is shown while composed; buttons are laid out at the end and wrap if needed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatActionDialog(
    onDismissRequest: () -> Unit,
    title: String? = null,
    confirmButton: @Composable () -> Unit,
    text: (@Composable () -> Unit)? = null,
    dismissButton: (@Composable () -> Unit)? = null,
    insideMargin: DpSize = DialogDefaults.insideMargin,
) {
    WindowDialog(
        show = true,
        title = title,
        onDismissRequest = onDismissRequest,
        insideMargin = insideMargin,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (text != null) {
                Box(Modifier.weight(1f, fill = false)) { text() }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                dismissButton?.invoke()
                confirmButton()
            }
        }
    }
}

@Composable
internal fun ChatActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    MiuixButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        minWidth = 48.dp,
        minHeight = 48.dp,
        cornerRadius = 14.dp,
        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        content = { content() },
    )
}

// Keep the existing draft state, input filters and password transformation at the call sites.
/**
 * Miuix text field. When both [label] and [placeholder] are given, the label is drawn above the
 * field and the placeholder is used inside it; otherwise [label] is the field's own label.
 */
@Suppress("DEPRECATION")
@Composable
internal fun ChatActionTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "",
    placeholder: String? = null,
    supportingText: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    isError: Boolean = false,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    textStyle: TextStyle = MiuixTheme.textStyles.main,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val colors = MiuixTheme.colorScheme
        val separateLabel = label.isNotEmpty() && placeholder != null
        if (separateLabel) {
            MiuixText(label, style = MiuixTheme.textStyles.footnote1)
        }
        MiuixTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (separateLabel) Modifier.semantics { contentDescription = label } else Modifier),
            label = placeholder ?: label,
            useLabelAsPlaceholder = placeholder != null,
            enabled = enabled,
            colors = if (isError) {
                TextFieldDefaults.textFieldColors(
                    backgroundColor = colors.errorContainer,
                    labelColor = colors.onErrorContainer,
                    borderColor = colors.error,
                )
            } else {
                TextFieldDefaults.textFieldColors()
            },
            keyboardOptions = keyboardOptions,
            visualTransformation = visualTransformation,
            textStyle = textStyle,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
        )
        if (supportingText != null) {
            CompositionLocalProvider(
                LocalContentColor provides
                    if (isError) colors.error else colors.onSurfaceVariantSummary,
                content = supportingText,
            )
        }
    }
}

@Composable
internal fun ChatActionFilterButton(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    MiuixButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .padding(vertical = 2.dp)
            .semantics { this.selected = selected },
        minWidth = 40.dp,
        minHeight = 36.dp,
        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        colors = if (selected) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leadingIcon?.invoke()
            label()
        }
    }
}

@Composable
internal fun ChatActionMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    WindowListPopup(show = expanded, onDismissRequest = onDismissRequest, enableWindowDim = false) {
        ListPopupColumn(content = content)
    }
}

@Composable
internal fun ChatActionMenuItem(
    text: @Composable () -> Unit,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    BasicComponent(
        modifier = if (enabled) Modifier else Modifier.semantics { disabled() },
        onClick = onClick,
        role = Role.Button,
        enabled = enabled,
    ) {
        if (enabled) {
            text()
        } else {
            CompositionLocalProvider(
                LocalContentColor provides MiuixTheme.colorScheme.disabledOnSurface,
                content = text,
            )
        }
    }
}
