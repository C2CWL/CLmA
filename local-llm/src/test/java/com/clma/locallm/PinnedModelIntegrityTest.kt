package com.clma.locallm

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.MessageDigest

class PinnedModelIntegrityTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `whole file is checked even when magic and size match`() = runBlocking {
        val bytes = "GGUF-expected".encodeToByteArray()
        val pin = integrity(bytes)
        val file = temp.newFile("model.gguf")
        file.writeBytes(bytes)
        assertTrue(pin.matches(file))
        bytes[bytes.lastIndex] = 0
        file.writeBytes(bytes)
        assertFalse(pin.matches(file))
        file.writeBytes(bytes.copyOf(4))
        assertFalse(pin.matches(file))
    }

    @Test
    fun `resuming cannot commit a wrong saved prefix over an installed model`() = runBlocking {
        val url = "https://example.com/model.gguf"
        val bytes = "GGUF-expected".encodeToByteArray()
        val target = temp.newFile("model.gguf").apply { writeText("GGUF-old") }
        val partial = ModelDownloadPolicy.partialFile(target, url).apply { writeText("GGUF!wrong") }
        val offset = partial.length().toInt()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("bytes=$offset-", request.header("Range"))
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(206)
                .message("Partial Content")
                .header("Content-Range", "bytes $offset-${bytes.lastIndex}/${bytes.size}")
                .body(bytes.copyOfRange(offset, bytes.size).toResponseBody())
                .build()
        }.build()
        val events = ModelInstall.download(client, url, target, integrity = integrity(bytes)).toList()
        assertTrue(events.last() is ModelInstall.Progress.Failed)
        assertFalse(events.any { it is ModelInstall.Progress.Done })
        assertFalse(partial.exists())
        assertEquals("GGUF-old", target.readText())
    }

    private fun integrity(bytes: ByteArray): ModelInstall.DownloadIntegrity {
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return ModelInstall.DownloadIntegrity(bytes.size.toLong(), sha)
    }
}
