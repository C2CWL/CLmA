package com.clma.app.ui.hooks

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.clma.app.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Uses SAF for exports. A [writeZip] callback owns and closes its destination stream. */
@Composable
fun rememberTextFileExport(
    filePrefix: String,
    writeZip: ((OutputStream) -> Unit)? = null,
    content: () -> String = { "" },
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentContent by rememberUpdatedState(content)
    val currentZipWriter by rememberUpdatedState(writeZip)
    val zip = writeZip != null
    val mimeType = if (zip) "application/zip" else "text/plain"
    val extension = if (zip) "zip" else "txt"
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mimeType)) { uri ->
        if (uri != null) scope.launch {
            val message = try {
                withContext(Dispatchers.IO) {
                    val output = context.contentResolver.openOutputStream(uri)
                        ?: throw IOException("Cannot open export destination")
                    val writer = currentZipWriter
                    if (writer != null) {
                        writer(output)
                    } else {
                        output.bufferedWriter(Charsets.UTF_8).use { it.write(currentContent()) }
                    }
                }
                R.string.diagnostic_export_saved
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                R.string.diagnostic_export_failed
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
    return {
        val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        launcher.launch("$filePrefix-$timestamp.$extension")
    }
}
