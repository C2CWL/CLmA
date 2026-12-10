package com.clma.app.ui.components.message

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.clma.app.ui.components.ui.AppBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.clma.ai.provider.Model
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.R
import com.clma.app.ui.theme.SettingsDesign
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.CheckmarkSquare02
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.Edit01
import me.rerere.hugeicons.stroke.FavouriteCircle
import me.rerere.hugeicons.stroke.GitFork
import me.rerere.hugeicons.stroke.Share04
import me.rerere.hugeicons.stroke.WebDesign01
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ChatMessageActionsSheet(
    message: UIMessage,
    model: Model?,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onFork: () -> Unit,
    onSelectAndCopy: () -> Unit,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    isPinnedMessage: Boolean = false,
    onTogglePin: (() -> Unit)? = null,
    onWebViewPreview: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val scheme = MiuixTheme.colorScheme
    val hasText = message.parts.any { it is UIMessagePart.Text && it.text.isNotBlank() }
    val modelLabel = model?.displayName?.takeIf { it.isNotBlank() }
    val dismissThen: (() -> Unit) -> Unit = { action ->
        onDismissRequest()
        action()
    }
    AppBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 3.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.more_options),
                    style = MiuixTheme.textStyles.main,
                    color = scheme.onSurfaceContainerHigh,
                    fontWeight = FontWeight.SemiBold,
                )
                if (modelLabel != null) {
                    Text(
                        text = modelLabel,
                        style = MiuixTheme.textStyles.footnote1,
                        color = SettingsDesign.secondary(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(scheme.outline.copy(alpha = 0.55f)))
            MessageSheetRow(stringResource(R.string.select_and_copy), HugeIcons.CheckmarkSquare02) {
                dismissThen(onSelectAndCopy)
            }
            if (hasText) {
                MessageSheetRow(stringResource(R.string.render_with_webview), HugeIcons.WebDesign01) {
                    dismissThen(onWebViewPreview)
                }
            }
            MessageSheetRow(stringResource(R.string.edit), HugeIcons.Edit01) { dismissThen(onEdit) }
            MessageSheetRow(stringResource(R.string.share), HugeIcons.Share04) { dismissThen(onShare) }
            MessageSheetRow(stringResource(R.string.create_fork), HugeIcons.GitFork) { dismissThen(onFork) }
            if (onTogglePin != null) {
                MessageSheetRow(
                    stringResource(if (isPinnedMessage) R.string.bot_pinned_unpin_message else R.string.bot_pinned_pin_message),
                    null,
                ) { dismissThen(onTogglePin) }
            }
            if (onToggleFavorite != null) {
                MessageSheetRow(
                    stringResource(if (isFavorite) R.string.chat_message_remove_favorite else R.string.chat_message_add_favorite),
                    HugeIcons.FavouriteCircle,
                ) { dismissThen(onToggleFavorite) }
            }
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(scheme.outline.copy(alpha = 0.55f)))
            MessageSheetRow(stringResource(R.string.delete), HugeIcons.Delete01, destructive = true) {
                dismissThen(onDelete)
            }
        }
    }
}

@Composable
private fun MessageSheetRow(
    label: String,
    icon: ImageVector?,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = if (destructive) MiuixTheme.colorScheme.error else SettingsDesign.primary()
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            if (icon != null) {
                Image(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.fillMaxWidth(),
                    colorFilter = ColorFilter.tint(tint),
                )
            }
        }
        Text(label, color = tint, style = MiuixTheme.textStyles.main)
    }
}
