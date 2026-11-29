package com.clma.app.data.plugins

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.PosixFilePermission

/**
 * File-level rules for APKs that are passed to `DexClassLoader`.
 *
 * Android 14+ rejects dynamically loaded code whose file is still writable. The final
 * APK therefore has to be created read-only *before* its bytes are written, not made
 * read-only afterwards. Keeping this in one place also lets already-installed plugins
 * be repaired on the next start instead of staying broken forever.
 */
internal object PluginApkFiles {
    /**
     * Creates [target] read-only and then copies [input] into it. On any failure the
     * partial file is removed so a broken APK can never end up in the registry.
     */
    fun writeReadOnly(target: File, input: InputStream) {
        if (target.exists() && !target.delete()) {
            error("Cannot replace the existing plugin file: ${target.name}")
        }
        val output = try {
            FileOutputStream(target)
        } catch (t: Throwable) {
            throw IllegalStateException("Cannot create plugin file: ${t.message}", t)
        }
        try {
            check(target.setReadOnly()) { "Cannot make plugin APK read-only" }
            input.copyTo(output)
        } catch (t: Throwable) {
            runCatching { output.close() }
            target.delete()
            throw t
        } finally {
            output.close()
        }
    }

    /** Repairs a plugin APK written by an older CLmA version, preserving its bytes. */
    fun ensureReadOnly(file: File) {
        if (!writable(file)) return
        val bytes = try {
            file.readBytes()
        } catch (t: Throwable) {
            throw IllegalStateException("Cannot read plugin APK for migration: ${t.message}", t)
        }
        bytes.inputStream().use { writeReadOnly(file, it) }
        check(!writable(file)) { "Plugin APK is still writable after migration" }
    }

    /** True when any write bit is set; POSIX bits are what the loader actually checks. */
    fun writable(file: File): Boolean = runCatching {
        Files.getPosixFilePermissions(file.toPath()).any {
            it == PosixFilePermission.OWNER_WRITE ||
                it == PosixFilePermission.GROUP_WRITE ||
                it == PosixFilePermission.OTHERS_WRITE
        }
    }.getOrElse { file.canWrite() }

    /** Rejects registry paths that point outside the plugin directory (incl. siblings). */
    fun isUnder(root: File, file: File): Boolean {
        val base = root.canonicalPath
        return file.canonicalPath.startsWith(base + File.separator)
    }
}
