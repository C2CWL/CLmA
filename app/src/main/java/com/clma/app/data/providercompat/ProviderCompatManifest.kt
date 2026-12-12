package com.clma.app.data.providercompat

import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

internal data class ProviderCompatManifest(
    val revision: Long,
    val codex: String,
    val antigravity: String,
    val grok: String,
)

internal object ProviderCompatProtocol {
    const val MAX_BYTES = 4096
    private const val PROTOCOL = "CLMA-PROVIDER-COMPAT/1"
    private val version = Regex("""(?:0|[1-9][0-9]{0,4})(?:\.(?:0|[1-9][0-9]{0,4})){2}""")
    private val positiveRevision = Regex("[1-9][0-9]{0,17}")
    private val base64 = Base64.getDecoder()

    fun publicKey(encoded: String): PublicKey? = runCatching {
        require(encoded.length in 1..256)
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(base64.decode(encoded)))
    }.getOrNull()

    fun verify(bytes: ByteArray, key: PublicKey, afterRevision: Long = 0): ProviderCompatManifest? = runCatching {
        require(bytes.size in 1..MAX_BYTES)
        require(bytes.all { it == 10.toByte() || it.toInt() in 32..126 })
        val lines = bytes.toString(Charsets.US_ASCII).split('\n')
        require(lines.size == 7 && lines[0] == PROTOCOL && lines[6].isEmpty())
        require(lines[1].matches(positiveRevision) && lines.subList(2, 5).all { it.matches(version) })
        val revision = lines[1].toLong()
        require(revision > afterRevision)
        val signed = lines.take(5).joinToString("\n", postfix = "\n").toByteArray(Charsets.US_ASCII)
        require(Signature.getInstance("SHA256withECDSA").run {
            initVerify(key)
            update(signed)
            verify(base64.decode(lines[5]))
        })
        ProviderCompatManifest(revision, lines[2], lines[3], lines[4])
    }.getOrNull()
}
