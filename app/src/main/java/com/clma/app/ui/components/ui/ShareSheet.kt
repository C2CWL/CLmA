package com.clma.app.ui.components.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.ai.provider.ProviderSetting
import com.clma.app.R
import com.clma.app.utils.JsonInstant
import kotlin.io.encoding.Base64
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Share03

private const val SHARE_PREFIX = "ai-provider:v1:"

/** Serializes a provider (without its models) as "ai-provider:v1:" + base64 JSON. Format is shared with imports. */
fun ProviderSetting.encodeForShare(): String {
    val withoutModels = copyProvider(models = emptyList())
    val json = JsonInstant.encodeToString(withoutModels)
    return SHARE_PREFIX + Base64.encode(json.encodeToByteArray())
}

/** Inverse of [encodeForShare]. Throws if the prefix is missing or the payload is invalid. */
fun decodeProviderSetting(value: String): ProviderSetting {
    require(value.startsWith(SHARE_PREFIX)) { "Invalid provider setting string" }
    val json = Base64.decode(value.substring(SHARE_PREFIX.length)).decodeToString()
    return JsonInstant.decodeFromString<ProviderSetting>(json)
}

class ShareSheetState {
    private var show by mutableStateOf(false)
    val isShow: Boolean get() = show

    private var provider by mutableStateOf<ProviderSetting?>(null)
    val currentProvider: ProviderSetting? get() = provider

    fun show(provider: ProviderSetting) {
        this.provider = provider
        this.show = true
    }

    fun dismiss() {
        show = false
    }
}

@Composable
fun rememberShareSheetState(): ShareSheetState = ShareSheetState()

/** Bottom sheet with a QR code of the provider share string and a button to share it as text. */
@Composable
fun ShareSheet(
    state: ShareSheetState,
) {
    if (!state.isShow) return
    val context = LocalContext.current
    val shareText = state.currentProvider?.encodeForShare() ?: ""
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    AppBottomSheet(onDismissRequest = { state.dismiss() }, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.share_sheet_title), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, shareText)
                    }
                    try {
                        context.startActivity(Intent.createChooser(send, null))
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }) {
                    Icon(HugeIcons.Share03, contentDescription = null)
                }
            }
            QRCode(
                value = shareText,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .fillMaxWidth()
                    .aspectRatio(1f),
            )
        }
    }
}
