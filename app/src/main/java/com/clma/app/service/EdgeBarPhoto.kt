package com.clma.app.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.graphics.Canvas
import java.io.ByteArrayOutputStream
import android.net.Uri
import android.util.AtomicFile
import coil3.asDrawable
import android.os.Build
import coil3.ImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.size.Scale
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

/** The service and settings share one private image, not a persistent URI grant. */
internal object EdgeBarPhoto {
    private const val SIZE = 192
    private val lock = Mutex()
    private const val LIMIT = 8 * 1024 * 1024
    class Asset(val preview: Bitmap, val animation: Drawable?)
    private val current = MutableStateFlow<Asset?>(null)
    val photo = current.asStateFlow()
    private var loaded = false

    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "edge-avatar.png"))

    // The overlay may start before RouteActivity configures the application loader.
    private var loader: ImageLoader? = null

    private suspend fun decode(context: Context, bytes: ByteArray): Asset {
        val request = ImageRequest.Builder(context)
            .data(bytes).size(SIZE, SIZE).scale(Scale.FIT).allowHardware(false)
            .diskCachePolicy(CachePolicy.DISABLED).memoryCachePolicy(CachePolicy.DISABLED)
            .build()
        val decoder = loader ?: ImageLoader.Builder(context.applicationContext)
            .components {
                if (Build.VERSION.SDK_INT >= 28) add(AnimatedImageDecoder.Factory()) else add(GifDecoder.Factory())
            }.build().also { loader = it }
        val result = decoder.execute(request) as? SuccessResult
            ?: throw IOException("Unsupported image")
        val drawable = result.image.asDrawable(context.resources)
        val w = drawable.intrinsicWidth.coerceAtLeast(1)
        val h = drawable.intrinsicHeight.coerceAtLeast(1)
        val scale = SIZE.toFloat() / maxOf(w, h)
        val bitmap = Bitmap.createBitmap(maxOf(1, (w * scale).toInt()), maxOf(1, (h * scale).toInt()), Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, bitmap.width, bitmap.height)
        drawable.draw(Canvas(bitmap))
        return Asset(bitmap, drawable.takeIf { it is Animatable })
    }

    suspend fun load(context: Context) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!loaded) {
                current.value = try {
                    decode(context, file(context).openRead().use { it.readBytes() })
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
                val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(16384)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        require(out.size() + count <= LIMIT)
                        out.write(buffer, 0, count)
                    }
                    out.toByteArray()
                } ?: throw IOException("Cannot read photo")
                val asset = decode(context, bytes)
                val stream = target.startWrite()
                try {
                    if (asset.animation != null) {
                        stream.write(bytes)
                    } else if (!asset.preview.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                        throw IOException("PNG write failed")
                    }
                    target.finishWrite(stream)
                } catch (e: Exception) {
                    target.failWrite(stream)
                    throw e
                }
                current.value = asset
            }
            loaded = true
        }
    }
}
