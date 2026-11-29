// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/SkillRequestPreview.tsx
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE).
// Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.actions

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.clma.app.data.files.SkillFrontmatterParser
import com.clma.app.skills.SkillZipImporter
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.file.Files
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.serialization.Serializable

@Serializable
internal data class BotSkillFile(val content: String, val base64: Boolean = false)

internal class BotSkillPackages(private val context: Context) {
    private val files = linkedMapOf<String, BotSkillFile>()
    private var remaining = 256 * 1024
    private var entries = 0

    fun read(uri: Uri, folder: Boolean): Pair<String, Map<String, BotSkillFile>> {
        if (folder) {
            val root = DocumentFile.fromTreeUri(context, uri) ?: throw IOException("No directory")
            readFolder(root, "", 0)
        } else {
            val archive = open(uri).use { it.readBounded(2 * 1024 * 1024) }
            val staging = Files.createTempDirectory(context.cacheDir.toPath(), "bot-skill-").toFile()
            try {
                val root = SkillZipImporter.extractZipToDir(archive.inputStream(), staging).getOrElse {
                    throw IOException("Invalid skill archive", it)
                }
                root.walkTopDown().forEach { file ->
                    if (file == root) return@forEach
                    val path = file.relativeTo(root).invariantSeparatorsPath
                    countEntry(path)
                    if (file.isFile) file.inputStream().use { add(path, it) }
                }
            } finally {
                staging.deleteRecursively()
            }
        }
        val manifest = files.remove("SKILL.md")?.takeUnless { it.base64 }?.content
            ?: throw IOException("Missing UTF-8 SKILL.md")
        check(manifest.isNotBlank()) { "Empty SKILL.md" }
        val name = SkillFrontmatterParser.parse(manifest.removePrefix("\uFEFF"))["name"]
            ?.trim()?.takeIf(String::isNotEmpty)
            ?: throw IOException("Missing skill name")
        return name to (linkedMapOf("SKILL.md" to BotSkillFile(manifest)) + files.toSortedMap())
    }

    private fun readFolder(directory: DocumentFile, prefix: String, depth: Int) {
        check(depth <= 12) { "Skill folder nesting is too deep" }
        directory.listFiles().forEach { child ->
            val name = child.name ?: throw IOException("Unnamed skill file")
            check('/' !in name)
            val path = prefix + name
            countEntry(path)
            when {
                child.isDirectory -> readFolder(child, "$path/", depth + 1)
                child.isFile -> open(child.uri).use { add(path, it) }
                else -> throw IOException("Unreadable package entry")
            }
        }
    }

    private fun countEntry(path: String) {
        check(++entries <= 200 && path.length <= 240 && path.none { it == '\\' || it.isISOControl() })
        check(path.split('/').none { it == "." || it == ".." || it.isBlank() })
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun add(path: String, input: InputStream) {
        val key = if (path.equals("SKILL.md", ignoreCase = true)) "SKILL.md" else path
        check(key !in files) { "Duplicate package file" }
        val bytes = input.readBounded(remaining)
        remaining -= bytes.size
        val text = try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            null
        }
        files[key] = if (text != null && '\u0000' !in text) BotSkillFile(text)
            else BotSkillFile(Base64.encode(bytes), base64 = true)
    }

    private fun open(uri: Uri) = context.contentResolver.openInputStream(uri)
        ?: throw IOException("File unavailable")

    private fun InputStream.readBounded(limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val read = read(buffer)
            if (read < 0) return output.toByteArray()
            if (read > limit - output.size()) throw IOException("Skill package is too large")
            output.write(buffer, 0, read)
        }
    }
}
