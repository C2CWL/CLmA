package com.clma.app.data.ai.tools.local

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.clma.app.service.VirtualDisplayPreviewWindow
import com.clma.app.virtualdisplay.IVirtualDisplayService
import com.clma.app.virtualdisplay.VirtualDisplayLauncher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Manages virtual display lifecycle, delegating to a privileged daemon process via Shizuku/Root
 * (Aether agent mode approach) so displays carry privileged system flags (FLAG_PUBLIC, FLAG_TRUSTED,
 * FLAG_OWN_FOCUS, FLAG_SUPPORTS_TOUCH, etc.) needed to run arbitrary apps and inject touch.
 *
 * If the privileged launcher is unavailable (e.g. Shizuku not active and no Root), it seamlessly
 * falls back to a local unprivileged VirtualDisplay in the app process.
 *
 * Frame pipeline: every display (privileged or local) renders into a single app-owned
 * [ImageReader] that is handed over as the display surface. One drain listener keeps the newest
 * frame latched, and both screenshots ([captureFrame]) and the live preview ([copyFrame]) read
 * from that same image. Because nobody ever swaps the display surface, a screenshot taken while
 * the preview is up still returns the live picture — the earlier design, where the preview window
 * took over the surface, froze captures on the frame from before the switch.
 *
 * Thread-safety: display bookkeeping is synchronized on an internal lock; frames are synchronized
 * per display, so a slow copy never blocks creating or destroying another display.
 * Created displays survive until [destroy] is called or the process dies.
 */
object VirtualDisplayController {

    private const val TAG = "VirtualDisplayCtrl"

    /** Frames buffered by the reader. 4 matches the privileged service's own pipeline. */
    private const val MAX_IMAGES = 4

    /** Managed display entries, keyed by display id. */
    private val displays = mutableMapOf<Int, DisplayEntry>()

    private val _activeDisplays = MutableStateFlow<List<DisplayInfo>>(emptyList())
    val activeDisplays = _activeDisplays.asStateFlow()

    /** Lock for [displays]. */
    private val lock = Any()
    private val lifecycleLock = Any()
    @Volatile
    private var displayManager: DisplayManager? = null
    private var sessionPreferences: SharedPreferences? = null

    @Volatile
    private var interruptedDisplayIds = emptySet<String>()
    val interruptedPreviousSession: Boolean get() = interruptedDisplayIds.isNotEmpty()

    fun wasInterruptedDisplay(displayId: Int): Boolean =
        needsDisplayRecreation(displayId, interruptedDisplayIds, contains(displayId))

    fun initialize(context: Context) {
        synchronized(lifecycleLock) {
            if (sessionPreferences != null) return
            val prefs = context.getSharedPreferences("virtual_display_session", Context.MODE_PRIVATE)
            interruptedDisplayIds = prefs.getStringSet("active_display_ids", emptySet()).orEmpty().toSet()
            sessionPreferences = prefs
            prefs.edit().remove("active_display_ids").apply()
        }
    }

    private fun persistActiveDisplayIds() {
        val ids = list().map { it.displayId.toString() }.toSet()
        sessionPreferences?.edit()?.putStringSet("active_display_ids", ids)?.commit()
    }

    private val cleanupScope = CoroutineScope(Dispatchers.IO)

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) = Unit

        override fun onDisplayRemoved(displayId: Int) {
            cleanupScope.launch {
                synchronized(lifecycleLock) {
                    if (displayManager?.getDisplay(displayId) == null) destroy(displayId)
                }
            }
        }
    }

    /** Drains ImageReader callbacks off the main thread. */
    private val frameHandler: Handler by lazy {
        val thread = HandlerThread("VDFrames").apply { start() }
        Handler(thread.looper)
    }

    private sealed class DisplayEntry {
        abstract var info: DisplayInfo
        abstract val imageReader: ImageReader

        /** Guards [latestImage] and [seq]; every pixel copy happens inside it. */
        val frameLock = Any()

        /** Newest latched frame. Closed on swap, on destroy, or when the entry is replaced. */
        var latestImage: Image? = null
        var closed = false

        /** Bumped whenever a new frame is latched, so the preview can skip unchanged frames. */
        @Volatile
        var seq: Long = 0L

        data class Privileged(
            override var info: DisplayInfo,
            override val imageReader: ImageReader,
            val service: IVirtualDisplayService,
        ) : DisplayEntry()

        data class Local(
            override var info: DisplayInfo,
            override val imageReader: ImageReader,
            val display: VirtualDisplay,
        ) : DisplayEntry()
    }

    /**
     * Create a virtual display. Width/height are aligned to 16 (MediaCodec requirement; also
     * avoids odd-sized buffers on some GPUs). Returns the display id, or an error string.
     *
     * [showPreview] pops up the floating live-preview window for watching the agent work. It
     * needs SYSTEM_ALERT_WINDOW; without it the preview is silently skipped, the display is not.
     */
    fun create(
        context: Context,
        width: Int,
        height: Int,
        densityDpi: Int,
        showPreview: Boolean = true,
        owner: Owner = Owner.MANUAL,
    ): Result<Int> = synchronized(lifecycleLock) {
        if (validateCreateParams(width, height, densityDpi) == null) {
            return@synchronized Result.Error(
                "invalid_spec",
                "Width and height must be 1–4096, and density must be 1–640 DPI.",
            )
        }
        initialize(context.applicationContext)
        val alignedW = alignDisplaySide(width)
        val alignedH = alignDisplaySide(height)
        val existing = list()
        val capacityError = displayCapacityError(
            existing.map { it.width * it.height },
            alignedW * alignedH,
        )
        if (capacityError != null) {
            return@synchronized Result.Error(
                capacityError,
                "Close a display or choose a smaller resolution (maximum 4 displays and 8,388,608 total pixels).",
            )
        }
        val dm = context.applicationContext.getSystemService(DisplayManager::class.java)
            ?: return@synchronized Result.Error("display_manager_unavailable", "Android DisplayManager is unavailable.")
        if (displayManager == null) {
            dm.registerDisplayListener(displayListener, frameHandler)
            displayManager = dm
        }
        val name = "CLmA-VD-${System.currentTimeMillis()}"

        // 1. Try the privileged virtual display service via Shizuku/Root first. Our own reader is
        //    handed over as the display surface, so privileged flags and app-side frames both work.
        try {
            val service = VirtualDisplayLauncher.getOrLaunch(context)
            val reader = newReader(alignedW, alignedH)
            val displayId = try {
                service.createDisplay(name, alignedW, alignedH, densityDpi, reader.surface)
            } catch (t: Throwable) {
                runCatching { reader.close() }
                throw t
            }
            if (displayId > 0) {
                val info = DisplayInfo(displayId, name, alignedW, alignedH, densityDpi, true, owner)
                register(displayId, DisplayEntry.Privileged(info, reader, service), context, showPreview)
                Log.i(TAG, "Created privileged virtual display id=$displayId ${alignedW}x${alignedH} density=$densityDpi")
                return@synchronized Result.Ok(displayId)
            }
            runCatching { reader.close() }
            Log.w(TAG, "createDisplay returned invalid displayId: $displayId")
        } catch (t: Throwable) {
            Log.w(TAG, "Privileged VirtualDisplayLauncher failed: ${t.message}. Falling back to local VirtualDisplay.")
        }

        // 2. Fall back to a local unprivileged VirtualDisplay in the app process.
        try {
            val reader = newReader(alignedW, alignedH)
            val display = try {
                createLocalVirtualDisplay(dm, name, alignedW, alignedH, densityDpi, reader.surface)
            } catch (t: Throwable) {
                runCatching { reader.close() }
                throw t
            }
            val id = display.display.displayId
            val info = DisplayInfo(id, name, alignedW, alignedH, densityDpi, false, owner)
            register(id, DisplayEntry.Local(info, reader, display), context, showPreview)
            Log.i(TAG, "Created local fallback virtual display id=$id ${alignedW}x${alignedH} density=$densityDpi")
            Result.Ok(id)
        } catch (t: Throwable) {
            Log.e(TAG, "createLocalVirtualDisplay failed", t)
            Result.Error("create_failed", t.message ?: t::class.java.simpleName)
        }
    }

    private fun newReader(width: Int, height: Int): ImageReader =
        ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, MAX_IMAGES)

    private fun register(
        displayId: Int,
        entry: DisplayEntry,
        context: Context,
        showPreview: Boolean,
    ) {
        try {
            attachFrameListener(entry)
        } catch (failure: Exception) {
            releaseDisplay(entry)
            closeEntry(entry)
            throw failure
        }
        synchronized(lock) {
            displays[displayId] = entry
            _activeDisplays.value = displays.values.map { it.info }
        }
        persistActiveDisplayIds()
        if (showPreview) {
            VirtualDisplayPreviewWindow.show(context.applicationContext, entry.info)
        }
    }

    /**
     * Drains the reader continuously so the producer never blocks, and latches the newest frame
     * for both consumers. Acquiring only on demand would let the queue fill with stale frames and
     * stall rendering, which is why the drain is unconditional.
     */
    private fun attachFrameListener(entry: DisplayEntry) {
        entry.imageReader.setOnImageAvailableListener({ reader ->
            val image = runCatching { reader.acquireLatestImage() }.getOrNull()
                ?: return@setOnImageAvailableListener
            val previous: Image?
            synchronized(entry.frameLock) {
                if (entry.closed) {
                    image.close()
                    return@setOnImageAvailableListener
                }
                previous = entry.latestImage
                entry.latestImage = image
                entry.seq++
            }
            // Safe to close: every reader copies pixels while holding frameLock.
            runCatching { previous?.close() }
        }, frameHandler)
    }

    /**
     * Destroy a virtual display by id. Returns true if found and destroyed.
     */
    fun destroy(displayId: Int): Boolean = synchronized(lifecycleLock) {
        val entry = entryFor(displayId) ?: return@synchronized false
        val released = releaseDisplay(entry)
        val stillPresent = !released && displayManager?.getDisplay(displayId) != null
        if (!canForgetDisplay(released, stillPresent)) return@synchronized false
        synchronized(lock) {
            displays.remove(displayId)
            _activeDisplays.value = displays.values.map { it.info }
        }
        persistActiveDisplayIds()
        VirtualDisplayPreviewWindow.hideIfShowing(displayId)
        closeEntry(entry)
        true
    }

    private fun releaseDisplay(entry: DisplayEntry): Boolean {
        val displayId = entry.info.displayId
        return when (entry) {
            is DisplayEntry.Privileged -> runCatching { entry.service.releaseDisplay(displayId) }
            is DisplayEntry.Local -> runCatching { entry.display.release() }
        }.onFailure { Log.w(TAG, "Display $displayId release failed", it) }.isSuccess
    }

    internal fun serviceFor(displayId: Int): IVirtualDisplayService? =
        (entryFor(displayId) as? DisplayEntry.Privileged)?.service

    private fun closeEntry(entry: DisplayEntry) {
        runCatching { entry.imageReader.setOnImageAvailableListener(null, null) }
        synchronized(entry.frameLock) {
            entry.closed = true
            runCatching { entry.latestImage?.close() }
            entry.latestImage = null
            entry.seq++
        }
        runCatching { entry.imageReader.close() }
    }

    fun destroyAll(): Boolean = synchronized(lifecycleLock) {
        list().map { destroy(it.displayId) }.all { it }
    }

    fun recordLaunch(displayId: Int, packageName: String) {
        synchronized(lock) {
            val entry = displays[displayId] ?: return
            entry.info = entry.info.copy(launchedApps = entry.info.launchedApps + packageName)
            _activeDisplays.value = displays.values.map { it.info }
        }
    }

    /** List all managed virtual displays. */
    fun list(): List<DisplayInfo> = synchronized(lock) {
        displays.values.map { it.info }
    }

    internal fun geometry(displayId: Int): DisplayGeometry? {
        val entry = entryFor(displayId) ?: return null
        val display = when (entry) {
            is DisplayEntry.Local -> entry.display.display
            is DisplayEntry.Privileged -> displayManager?.getDisplay(displayId)
        } ?: return null
        if (!display.isValid) return null
        val size = Point()
        @Suppress("DEPRECATION")
        display.getRealSize(size)
        return DisplayGeometry(size.x, size.y, display.rotation)
    }

    internal data class DisplayGeometry(val width: Int, val height: Int, val rotation: Int)

    internal fun canUseFrameCoordinates(displayId: Int): Boolean {
        val geometry = geometry(displayId) ?: return false
        val info = entryFor(displayId)?.info ?: return false
        return frameCoordinatesMatch(geometry.width, geometry.height, geometry.rotation, info.width, info.height)
    }

    /** True if a display with the given id is managed by this controller. */
    fun contains(displayId: Int): Boolean = synchronized(lock) {
        displayId in displays
    }

    /** Show the floating live preview for an existing display (no-op if the id is unknown). */
    fun showPreview(context: Context, displayId: Int) {
        val info = synchronized(lock) { displays[displayId]?.info } ?: return
        VirtualDisplayPreviewWindow.show(context.applicationContext, info)
    }

    /** Close the floating live preview for [displayId]; the display keeps running. */
    fun hidePreview(displayId: Int) {
        VirtualDisplayPreviewWindow.hideIfShowing(displayId)
    }

    /**
     * Geometry of the newest frame, or null when the display is unknown or nothing has rendered
     * yet. The preview polls this cheaply to decide whether it needs to copy anything.
     */
    fun frameSpec(displayId: Int): FrameSpec? {
        val entry = entryFor(displayId) ?: return null
        synchronized(entry.frameLock) {
            val image = entry.latestImage ?: return null
            val bufferWidth = bufferWidthOf(image)
            return FrameSpec(
                width = image.width,
                height = image.height,
                bufferWidth = bufferWidth,
                bufferHeight = image.height,
                seq = entry.seq,
            )
        }
    }

    /**
     * Copy the newest frame into [target] without allocating. [target] must already be
     * `bufferWidth x bufferHeight` for this display (see [frameSpec]); returns false when the
     * geometry does not match or no frame is available yet.
     */
    fun copyFrame(displayId: Int, target: Bitmap): Boolean {
        val entry = entryFor(displayId) ?: return false
        synchronized(entry.frameLock) {
            val image = entry.latestImage ?: return false
            if (target.isRecycled ||
                target.width != bufferWidthOf(image) ||
                target.height != image.height
            ) {
                return false
            }
            return try {
                val buffer = image.planes[0].buffer
                buffer.rewind()
                target.copyPixelsFromBuffer(buffer)
                true
            } catch (t: Throwable) {
                Log.w(TAG, "copyFrame failed: ${t.message}")
                false
            }
        }
    }

    /**
     * Capture the latest rendered frame from a virtual display.
     *
     * Returns a software [Bitmap] (ARGB_8888) sized to the display, or null when the display
     * is unknown or no frame has been rendered yet (callers may retry after a short delay).
     * The caller owns the bitmap and must recycle it when done. Works while the live preview is
     * up, because both read the same latched image.
     */
    fun captureFrame(displayId: Int): Bitmap? {
        val entry = entryFor(displayId) ?: return null
        synchronized(entry.frameLock) {
            val image = entry.latestImage ?: return null
            return try {
                val plane = image.planes[0]
                val width = image.width
                val height = image.height
                val bufferWidth = bufferWidthOf(image)
                val padded = Bitmap.createBitmap(bufferWidth, height, Bitmap.Config.ARGB_8888)
                try {
                    val buffer = plane.buffer
                    buffer.rewind()
                    padded.copyPixelsFromBuffer(buffer)
                    if (bufferWidth == width) {
                        padded
                    } else {
                        Bitmap.createBitmap(padded, 0, 0, width, height).also {
                            if (it !== padded) padded.recycle()
                        }
                    }
                } catch (failure: Throwable) {
                    padded.recycle()
                    throw failure
                }
            } catch (t: Throwable) {
                Log.w(TAG, "captureFrame failed: ${t.message}")
                null
            }
        }
    }

    /** Row padding makes buffers wider than the display; both consumers must agree on it. */
    private fun bufferWidthOf(image: Image): Int {
        val plane = image.planes[0]
        val stride = if (plane.pixelStride > 0) plane.rowStride / plane.pixelStride else image.width
        return stride.coerceAtLeast(image.width)
    }

    private fun entryFor(displayId: Int): DisplayEntry? = synchronized(lock) {
        displays[displayId]
    }

    private fun createLocalVirtualDisplay(
        dm: DisplayManager,
        name: String,
        width: Int,
        height: Int,
        densityDpi: Int,
        surface: Surface,
    ): VirtualDisplay {
        return if (android.os.Build.VERSION.SDK_INT >= 34) {
            val config = android.hardware.display.VirtualDisplayConfig.Builder(name, width, height, densityDpi)
                .setSurface(surface)
                .build()
            dm.createVirtualDisplay(config)
                ?: throw RuntimeException("createVirtualDisplay returned null")
        } else {
            @Suppress("DEPRECATION")
            dm.createVirtualDisplay(name, width, height, densityDpi, surface, 0)
                ?: throw RuntimeException("createVirtualDisplay returned null")
        }
    }

    data class DisplayInfo(
        val displayId: Int,
        val name: String,
        val width: Int,
        val height: Int,
        val densityDpi: Int,
        val privileged: Boolean,
        val owner: Owner,
        val createdAtMs: Long = SystemClock.elapsedRealtime(),
        val launchedApps: Set<String> = emptySet(),
    )

    enum class Owner { MANUAL, TOOL, BOT, BROWSER }

    /** Newest frame geometry; [bufferWidth] may exceed [width] because of row padding. */
    data class FrameSpec(
        val width: Int,
        val height: Int,
        val bufferWidth: Int,
        val bufferHeight: Int,
        val seq: Long,
    )

    sealed class Result<out T> {
        data class Ok<T>(val value: T) : Result<T>()
        data class Error(val code: String, val message: String) : Result<Nothing>()
    }
}
