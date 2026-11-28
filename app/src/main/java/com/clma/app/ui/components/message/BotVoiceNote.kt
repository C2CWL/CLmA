// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/VoiceNoteBubble.tsx,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.components.message

import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.clma.app.R
import com.clma.app.data.files.FileFolders
import com.clma.app.ui.context.LocalTTSState
import java.io.File

@Composable
internal fun BotVoiceNote(url: String) {
    val context = LocalContext.current
    val root = File(context.filesDir, FileFolders.TOOL_OUTPUTS)
    val file = remember(url, root) {
        val uri = url.toUri()
        val path = uri.path?.let(::File)
        path?.takeIf { uri.scheme == "file" && it.parentFile == root && it.name.startsWith("voice-") }
    } ?: return
    val tts = LocalTTSState.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var requested by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }

    DisposableEffect(lifecycle, url) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) requested = false
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    if (requested) {
        LaunchedEffect(url) { tts.stop() }
        DisposableEffect(url) {
            val player = MediaPlayer()
            try {
                player.setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build())
                player.setDataSource(file.path)
                player.setOnPreparedListener { it.start() }
                player.setOnCompletionListener { requested = false }
                player.setOnErrorListener { _, _, _ ->
                    failed = true
                    requested = false
                    true
                }
                player.prepareAsync()
            } catch (_: Exception) {
                failed = true
                requested = false
            }
            onDispose { player.release() }
        }
    }

    TextButton(onClick = {
        failed = false
        requested = !requested
    }) {
        Text(stringResource(if (requested) R.string.bot_voice_note_stop else R.string.bot_voice_note_play))
    }
    if (failed) Text(stringResource(R.string.attachment_open_failed))
}
