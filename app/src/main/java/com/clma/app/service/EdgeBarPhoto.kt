package com.clma.app.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.util.AtomicFile
import coil3.BitmapImage
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The service and settings share one private thumbnail, not a persistent URI grant. */
internal object EdgeBarPhoto {
    private const val SIZE = 192
    private val lock = Mutex()
    private val current = MutableStateFlow<Bitmap?>(null)
    val photo = current.asStateFlow()
    private var loaded = false

    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "edge-avatar.png"))

    suspend fun load(context: Context) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!loaded) {
                current.value = try {
                    file(context).openRead().use { BitmapFactory.decodeStream(it) }
                } catch (_: IOException) {
                    null
                }
                loaded = true
            }
        }
    }

    suspend fun replace(context: Context, uri: Uri?) = withContext(Dispatchers.IO) {
        lock.withLock {
            val target = file(context)
            if (uri == null) {
                target.delete()
                if (target.baseFile.exists()) throw IOException("Cannot remove avatar")
                current.value = null
            } else {
                require(uri.scheme == "content")
                val request = ImageRequest.Builder(context)
                    .data(uri).size(SIZE, SIZE).allowHardware(false)
                    .diskCachePolicy(CachePolicy.DISABLED).memoryCachePolicy(CachePolicy.DISABLED)
                    .build()
                val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
                val source = (result?.image as? BitmapImage)?.bitmap ?: throw IOException("Unsupported avatar")
                val side = minOf(source.width, source.height)
                val x = (source.width - side) / 2
                val y = (source.height - side) / 2
                val thumbnail = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
                Canvas(thumbnail).drawBitmap(
                    source, Rect(x, y, x + side, y + side), Rect(0, 0, SIZE, SIZE), Paint(Paint.FILTER_BITMAP_FLAG),
                )
                val stream = target.startWrite()
                try {
                    if (!thumbnail.compress(Bitmap.CompressFormat.PNG, 100, stream)) throw IOException("PNG write failed")
                    target.finishWrite(stream)
                } catch (e: Exception) {
                    target.failWrite(stream)
                    throw e
                }
                current.value = thumbnail
            }
            loaded = true
        }
    }
}
