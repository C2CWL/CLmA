package com.clma.app.data.providercompat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class ProviderCompatProtocolTest {
    private val key = newKey()
    private val payload = "CLMA-PROVIDER-COMPAT/1\n42\n0.177.3\n2.40.0\n1.0.106\n"

    @Test
    fun acceptsExactSignedVersions() {
        val encoded = Base64.getEncoder().encodeToString(key.public.encoded)
        val public = requireNotNull(ProviderCompatProtocol.publicKey(encoded))
        assertEquals(
            ProviderCompatManifest(42, "0.177.3", "2.40.0", "1.0.106"),
            ProviderCompatProtocol.verify(signed(payload), public, afterRevision = 41),
        )
    }

    @Test
    fun rejectsTamperingWrongKeyReplayAndUnknownProtocol() {
        val original = signed(payload)
        assertNull(ProviderCompatProtocol.verify(original, newKey().public))
        assertNull(ProviderCompatProtocol.verify(original, key.public, afterRevision = 42))
        assertNull(ProviderCompatProtocol.verify(original, key.public, afterRevision = 43))
        assertNull(
            ProviderCompatProtocol.verify(
                original.toString(Charsets.US_ASCII).replace("0.177.3", "0.177.4").toByteArray(),
                key.public,
            ),
        )
        assertNull(ProviderCompatProtocol.verify(signed(payload.replace("/1", "/2")), key.public))
    }

    @Test
    fun rejectsMalformedAndOversizedEvenWithValidSignature() {
        assertNull(ProviderCompatProtocol.verify(signed(payload.replace("1.0.106", "1.0.106\nnew=value")), key.public))
        assertNull(ProviderCompatProtocol.verify(signed(payload.replace("1.0.106", "01.0.106")), key.public))
        assertNull(ProviderCompatProtocol.verify(ByteArray(ProviderCompatProtocol.MAX_BYTES + 1), key.public))
        assertNull(ProviderCompatProtocol.publicKey("not a key"))
        assertNotNull(ProviderCompatProtocol.verify(signed(payload), key.public))
    }

    private fun signed(data: String): ByteArray {
        val bytes = data.toByteArray(Charsets.US_ASCII)
        val signature = Signature.getInstance("SHA256withECDSA").run {
            initSign(key.private)
            update(bytes)
            sign()
        }
        return bytes + (Base64.getEncoder().encodeToString(signature) + "\n").toByteArray(Charsets.US_ASCII)
    }

    private fun newKey() = KeyPairGenerator.getInstance("EC").run {
        initialize(ECGenParameterSpec("secp256r1"))
        generateKeyPair()
    }
}
