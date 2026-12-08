package com.clma.app.data.ai.local.opensource

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale

/** One immutable production model set from Mozilla's MPL-2.0 registry. */
internal data class BergamotArtifact(
    val fileName: String,
    val remoteName: String,
    val packedBytes: Long,
    val bytes: Long,
    val sha256: String,
)

internal data class BergamotPack(
    val source: String,
    val target: String,
    val remoteDirectory: String,
    val weights: BergamotArtifact,
    val shortlist: BergamotArtifact,
    val vocabs: List<BergamotArtifact>,
) {
    val localId: String get() = "$source-$target-${weights.sha256.take(16)}"
    val artifacts: List<BergamotArtifact> get() = listOf(weights, shortlist) + vocabs
    val packedBytes: Long get() = artifacts.sumOf { it.packedBytes }
    val unpackedBytes: Long get() = artifacts.sumOf { it.bytes }
    fun url(artifact: BergamotArtifact): String = "${BergamotPacks.HOST}/$remoteDirectory/${artifact.remoteName}"
}

internal object BergamotPacks {
    const val HOST = "https://storage.googleapis.com/moz-fx-translations-data--303e-prod-translations-data"
    private val englishToChinese = BergamotPack(
        source = "en",
        target = "zh",
        remoteDirectory = "models/en-zh/llmaat_finetune10M_qe8_f2_ByQcSxGXQRqGi-UTxYE43g/exported",
        weights = BergamotArtifact("model.intgemm.alphas.bin", "model.enzh.intgemm.alphas.bin.gz", 33_375_922, 43_849_787,
            "4e5accc141373565ddc8fa1565bceaa8d0c3482a82cab8131c719ebcc6c2157c"),
        shortlist = BergamotArtifact("shortlist.bin", "lex.50.50.enzh.s2t.bin.gz", 2_536_039, 4_485_184,
            "8575d8daa10e2dbff316dcdf8e1ce475357bcc2c92bdc63b736a2d5add22f681"),
        vocabs = listOf(
            BergamotArtifact("source.spm", "srcvocab.enzh.spm.gz", 407_784, 806_952,
                "bd9b65504acc6d9726dd281f7defc2adb7c2c22d0688fe2f84697de25197c8c5"),
            BergamotArtifact("target.spm", "trgvocab.enzh.spm.gz", 425_748, 772_004,
                "aded6993c36e440284d11cec3f6b8aef9c0e43188a772d80be342a713adf223d"),
        ),
    )
    private val chineseToEnglish = BergamotPack(
        source = "zh",
        target = "en",
        remoteDirectory = "models/zh-en/cjk_retrain_base-memory_cNY_yaJCStGwnTeXgW8A5w/exported",
        weights = BergamotArtifact("model.intgemm.alphas.bin", "model.zhen.intgemm.alphas.bin.gz", 32_726_806, 43_977_787,
            "5cd149601802fc8a18124a1c1306144dbbedc058630c4ddb2d53aa76fa9c7c06"),
        shortlist = BergamotArtifact("shortlist.bin", "lex.50.50.zhen.s2t.bin.gz", 4_822_158, 9_219_192,
            "8524dd4c93ffd7f0ae7be32f77a7c14fea7cdbbebe34ea6ad0ec368d5ddd8b13"),
        vocabs = listOf(
            BergamotArtifact("shared.spm", "vocab.zhen.spm.gz", 738_862, 1_359_697,
                "dff594318ab7d8b7b60b844ab98ebe6b932ae8045fab15235404c787715965b3"),
        ),
    )

    private val direct = (listOf(englishToChinese, chineseToEnglish) + bergamotAdditionalPacks)
        .associateBy { it.source to it.target }

    fun forPair(source: String, target: String): BergamotPack? {
        val from = normalize(source) ?: return null
        val to = normalize(target) ?: return null
        return direct[from to to]
    }

    /** Prefer a direct model. Otherwise both verified, on-device legs run via English. */
    fun route(source: String, target: String): List<BergamotPack>? {
        val from = normalize(source) ?: return null
        val to = normalize(target) ?: return null
        if (from == to) return null
        direct[from to to]?.let { return listOf(it) }
        val first = direct[from to "en"] ?: return null
        val second = direct["en" to to] ?: return null
        return listOf(first, second)
    }

    private fun normalize(languageTag: String): String? {
        val locale = Locale.forLanguageTag(languageTag.trim().replace('_', '-'))
        return when (locale.language) {
            "en", "ja", "ko", "de" -> locale.language
            "zh" -> when {
                locale.script.equals("Hans", ignoreCase = true) -> "zh"
                locale.script.isNotEmpty() -> null
                locale.country in setOf("TW", "HK", "MO", "TR") -> null
                else -> "zh"
            }
            else -> null
        }
    }
}

/** Verifies length and SHA-256 while streaming, with a hard decompression bound. */
internal suspend fun verifyBergamotBytes(
    input: InputStream,
    artifact: BergamotArtifact,
    output: OutputStream? = null,
    beforeRead: () -> Unit = {},
) {
    val buffer = ByteArray(128 * 1024)
    val digest = MessageDigest.getInstance("SHA-256")
    var counted = 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        beforeRead()
        val n = input.read(buffer)
        if (n < 0) break
        counted += n
        check(counted <= artifact.bytes) { "Translation model exceeds its pinned length" }
        digest.update(buffer, 0, n)
        output?.write(buffer, 0, n)
    }
    val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    check(counted == artifact.bytes && actual == artifact.sha256) { "Translation model integrity check failed" }
}

internal data class BergamotModelStamp(val name: String, val length: Long, val lastModified: Long) {
    companion object {
        fun of(artifact: BergamotArtifact, file: File): BergamotModelStamp? =
            if (file.isFile && file.length() == artifact.bytes) {
                BergamotModelStamp(artifact.fileName, file.length(), file.lastModified())
            } else null
    }
}
