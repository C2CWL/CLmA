package com.clma.app.ui.components.ai

import com.clma.app.utils.userMessage
import com.clma.app.R
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toFile
import com.dokar.sonner.ToastType
import com.yalantis.ucrop.UCrop
import com.yalantis.ucrop.UCropActivity
import com.clma.common.android.Logging
import com.clma.common.android.appTempFolder
import com.clma.app.ui.context.LocalToaster
import java.io.File
import kotlinx.coroutines.launch

@Composable
internal fun useCropLauncher(
    onCroppedImageReady: suspend (Uri) -> Unit,
    onCleanup: (() -> Unit)? = null,
    aspectRatio: Pair<Float, Float>? = null,
    freeStyleCropEnabled: Boolean = true
): Pair<ActivityResultLauncher<Intent>, (Uri) -> Unit> {
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Uri?>(null) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val destination = pending
        pending = null
        scope.launch {
            try {
                if (result.resultCode == android.app.Activity.RESULT_OK) {
                    if (destination != null) onCroppedImageReady(destination)
                } else if (result.resultCode == UCrop.RESULT_ERROR) {
                    val cause = result.data?.let { UCrop.getError(it) }
                    Logging.log(
                        "CropLauncher",
                        "crop failed: ${cause?.message} | ${cause?.stackTraceToString()}"
                    )
                    toaster.show(context.getString(R.string.ui_crop_failed, cause?.userMessage(context) ?: context.getString(R.string.ui_unknown)), type = ToastType.Error)
                }
            } finally {
                destination?.toFile()?.delete()
                onCleanup?.invoke()
            }
        }
    }

    val start: (Uri) -> Unit = { input ->
        val file = File(context.appTempFolder, "crop_output_${System.currentTimeMillis()}.jpg")
        val output = Uri.fromFile(file)
        pending = output
        val request = cropRequest(input, output, freeStyleCropEnabled, aspectRatio)
        launcher.launch(request.getIntent(context))
    }
    return launcher to start
}

private fun cropRequest(source: Uri, target: Uri, free: Boolean, ratio: Pair<Float, Float>?): UCrop {
    val crop = UCrop.of(source, target)
    val options = UCrop.Options()
    options.setFreeStyleCropEnabled(free)
    options.setAllowedGestures(UCropActivity.SCALE, UCropActivity.ROTATE, UCropActivity.NONE)
    options.setCompressionFormat(Bitmap.CompressFormat.PNG)
    val configured = crop.withOptions(options).withMaxResultSize(4096, 4096)
    return if (ratio == null) configured else configured.withAspectRatio(ratio.first, ratio.second)
}
