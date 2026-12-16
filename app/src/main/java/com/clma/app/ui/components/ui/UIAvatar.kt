package com.clma.app.ui.components.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import java.security.MessageDigest
import kotlin.math.abs
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.clma.common.android.appTempFolder
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Edit03
import com.clma.app.R
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.files.FilesManager
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.Avatar
import com.clma.app.ui.components.ai.useCropLauncher
import com.clma.app.ui.hooks.rememberAvatarShape
import org.koin.compose.koinInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun TextAvatar(
    text: String,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    color: Color = MaterialTheme.colorScheme.secondaryContainer
) {
    val frame = modifier.then(Modifier.size(32.dp)).clip(rememberAvatarShape(loading)).background(color)
    Box(frame, contentAlignment = Alignment.Center) {
        Text(
            text.take(1).uppercase(),
            color = LocalContentColor.current, maxLines = 1, overflow = TextOverflow.Clip,
            autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 32.sp, stepSize = 1.sp),
            lineHeight = 0.8.em,
        )
    }
}

@Composable
fun UIAvatar(
    name: String,
    value: Avatar,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    onUpdate: ((Avatar) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    modelIconName: String? = null,
) {
    val pickImage = rememberImagePicker(onUpdate)
    var options by remember { mutableStateOf(false) }
    var emojiSheet by remember { mutableStateOf(false) }
    var urlDialog by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }

    Box(modifier.then(Modifier.size(32.dp))) {
        Surface(
            onClick = {
                onClick?.invoke()
                if (onUpdate != null) options = true
            },
            shape = rememberAvatarShape(loading),
            modifier = Modifier.fillMaxSize(),
            tonalElevation = 4.dp,
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                AvatarFace(value, name, modelIconName, loading)
            }
        }
        if (onUpdate != null) EditBadge(Modifier.align(Alignment.BottomEnd))
    }

    if (options) {
        AvatarChoices(
            dismiss = { options = false },
            image = pickImage,
            emoji = { emojiSheet = true },
            url = {
                address = ""
                urlDialog = true
            },
            reset = { onUpdate?.invoke(Avatar.Dummy) },
        )
    }
    if (emojiSheet) {
        ModalBottomSheet(
            onDismissRequest = { emojiSheet = false },
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
        ) {
            EmojiPicker(
                onEmojiSelected = {
                    onUpdate?.invoke(Avatar.Emoji(content = it.emoji))
                    emojiSheet = false
                },
                modifier = Modifier.fillMaxWidth().wrapContentHeight().padding(16.dp),
            )
        }
    }
    if (urlDialog) {
        AddressDialog(
            address = address,
            edit = { address = it },
            dismiss = { urlDialog = false },
            confirm = {
                if (address.isNotBlank()) {
                    onUpdate?.invoke(Avatar.Image(address.trim()))
                    urlDialog = false
                }
            },
        )
    }
}

@Composable
private fun rememberImagePicker(update: ((Avatar) -> Unit)?): () -> Unit {
    val files: FilesManager = koinInject()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<File?>(null) }
    val (_, crop) = useCropLauncher(
        onCroppedImageReady = { uri ->
            val first = files.createChatFilesByContents(listOf(uri)).firstOrNull()
            if (first != null) update?.invoke(Avatar.Image(first.toString()))
        },
        onCleanup = {
            pending?.delete()
            pending = null
        },
        aspectRatio = 1f to 1f,
        freeStyleCropEnabled = false,
    )
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { source: Uri? ->
        if (source != null) scope.launch {
            val copy = File(context.appTempFolder, "avatar_pick_${System.currentTimeMillis()}.jpg")
            runCatching {
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openInputStream(source)
                        ?: error("Failed to open input stream for $source")
                    stream.use { input -> copy.outputStream().use { output -> input.copyTo(output) } }
                }
                pending?.delete()
                pending = copy
                crop(copy.toUri())
            }.onFailure {
                copy.delete()
                crop(source)
            }
        }
    }
    return { picker.launch("image/*") }
}

@Composable
private fun AvatarFace(value: Avatar, name: String, brand: String?, loading: Boolean) {
    val fill = Modifier.fillMaxSize()
    when (value) {
        is Avatar.Dummy -> if (brand == null) {
            GradientFace(name, fill)
        } else {
            AutoAIIconFill(name = brand, modifier = fill, loading = loading)
        }
        is Avatar.Image -> AsyncImage(
            model = value.url, contentDescription = null, modifier = fill, contentScale = ContentScale.Crop,
        )
        is Avatar.Emoji -> Text(
            value.content, Modifier.padding(5.dp),
            autoSize = TextAutoSize.StepBased(minFontSize = 15.sp, maxFontSize = 30.sp),
            lineHeight = 0.8.em, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun EditBadge(modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier.size(14.dp).clip(MaterialTheme.shapes.small).background(scheme.tertiaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            HugeIcons.Edit03, stringResource(R.string.accessibility_edit_avatar),
            Modifier.size(10.dp).padding(1.dp), tint = scheme.onTertiaryContainer,
        )
    }
}

@Composable
private fun AvatarChoices(
    dismiss: () -> Unit,
    image: () -> Unit,
    emoji: () -> Unit,
    url: () -> Unit,
    reset: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.avatar_change_avatar)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice(R.string.avatar_pick_image, dismiss, image)
                Choice(R.string.avatar_pick_emoji, dismiss, emoji)
                Choice(R.string.avatar_input_url, dismiss, url)
                Choice(R.string.avatar_reset, dismiss, reset)
            }
        },
        confirmButton = { CancelAvatarEdit(dismiss) },
    )
}

@Composable
private fun Choice(label: Int, dismiss: () -> Unit, select: () -> Unit) {
    Button(
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            dismiss()
            select()
        },
    ) { Text(stringResource(label)) }
}

@Composable
private fun CancelAvatarEdit(dismiss: () -> Unit) {
    TextButton(onClick = dismiss) { Text(stringResource(R.string.avatar_cancel)) }
}

@Composable
private fun AddressDialog(address: String, edit: (String) -> Unit, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.avatar_url_dialog_title)) },
        text = {
            OutlinedTextField(
                value = address, onValueChange = edit, singleLine = true,
                label = { Text(stringResource(R.string.avatar_url_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = confirm) { Text(stringResource(R.string.avatar_url_confirm)) } },
        dismissButton = { CancelAvatarEdit(dismiss) },
    )
}

@Composable
fun AssistantAvatar(
    assistant: Assistant,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    onUpdate: ((Avatar) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    name: String = assistant.name,
) {
    val settingsStore: SettingsStore = koinInject()
    val settings by settingsStore.settingsFlow.collectAsStateWithLifecycle()
    val modelIconName = remember(
        assistant.avatar,
        assistant.chatModelId,
        settings.chatModelId,
        settings.providers,
    ) {
        if (assistant.avatar !is Avatar.Dummy) return@remember null
        val target = assistant.chatModelId ?: settings.chatModelId
        settings.providers.firstNotNullOfOrNull { provider ->
            provider.models.firstOrNull { it.id == target }
        }?.modelId
    }
    UIAvatar(
        name = name,
        value = assistant.avatar,
        modifier = modifier,
        loading = loading,
        onUpdate = onUpdate,
        onClick = onClick,
        modelIconName = modelIconName,
    )
}

internal fun avatarHue(name: String): Float {
    val digest = MessageDigest.getInstance("SHA-1").digest(name.toByteArray(Charsets.UTF_8))
    return (digest.sumOf { it.toInt() and 0xFF } % 360).toFloat()
}

@Composable
private fun GradientFace(name: String, modifier: Modifier) {
    val colors = remember(name) {
        val hue = avatarHue(name.ifBlank { "?" })
        listOf(hslToColor(hue, 0.65f, 0.55f), hslToColor((hue + 120f) % 360f, 0.65f, 0.55f))
    }
    Canvas(modifier) {
        drawRect(Brush.linearGradient(colors, start = Offset(0f, 0f), end = Offset(size.width, size.height)))
    }
}

private fun hslToColor(h: Float, s: Float, l: Float): Color {
    val c = (1f - abs(2f * l - 1f)) * s
    val hPrime = h / 60f
    val x = c * (1f - abs(hPrime % 2f - 1f))
    val (r1, g1, b1) = when {
        hPrime < 1f -> Triple(c, x, 0f)
        hPrime < 2f -> Triple(x, c, 0f)
        hPrime < 3f -> Triple(0f, c, x)
        hPrime < 4f -> Triple(0f, x, c)
        hPrime < 5f -> Triple(x, 0f, c)
        else        -> Triple(c, 0f, x)
    }
    val m = l - c / 2f
    return Color(r1 + m, g1 + m, b1 + m)
}

@Preview(showBackground = true)
@Composable
private fun PreviewUIAvatar() {
    var loading by remember { mutableStateOf(true) }
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        UIAvatar(
            name = "John Doe",
            value = Avatar.Dummy,
            loading = false
        )

        UIAvatar(
            name = "John Doe",
            value = Avatar.Dummy,
            loading = loading,
        )

        Button(
            onClick = {
                loading = !loading
            }
        ) {
            Text("Toggle Loading")
        }
    }
}
