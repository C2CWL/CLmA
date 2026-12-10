package com.clma.app.data.ai.privacy

import android.content.Context
import android.util.AtomicFile
import com.clma.ai.provider.NativeResponsesCompactionResult
import com.clma.ai.provider.Provider
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.provider.TextGenerationParams
import com.clma.ai.provider.TextGenerationResult
import com.clma.ai.ui.StreamChunk
import com.clma.ai.ui.UIMessage
import kotlinx.coroutines.flow.Flow
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.SecureRandom
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/** The key is device-local. No plaintext or placeholder mappings are written to disk. */
internal class CloudTextMaskingKey(
    context: Context,
) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "cloud-text-masking.key"))
    val key: SecretKey by lazy {
        val bytes =
            try {
                file.readFully()
            } catch (missing: FileNotFoundException) {
                if (file.baseFile.exists()) throw missing
                ByteArray(32).also { bytes ->
                    SecureRandom().nextBytes(bytes)
                    val stream = file.startWrite()
                    try {
                        stream.write(bytes)
                        file.finishWrite(stream)
                    } catch (failure: IOException) {
                        file.failWrite(stream)
                        throw failure
                    }
                }
            }
        if (bytes.size != 32) throw IOException("Invalid cloud text masking key; request not sent")
        SecretKeySpec(bytes, "HmacSHA256")
    }
}

/** Only message payloads are projected, not authentication, tool schemas, or protocol parameters. */
internal class CloudTextMaskingProvider<T : ProviderSetting>(
    private val delegate: Provider<T>,
    private val session: CloudTextMaskingSession,
) : Provider<T> by delegate {
    override suspend fun generateText(
        providerSetting: T,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): TextGenerationResult = delegate.generateText(providerSetting, prepare(providerSetting, messages, params), params)

    override suspend fun compactResponses(
        providerSetting: T,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): NativeResponsesCompactionResult {
        session.requireNativeCompactionAllowed()
        return delegate.compactResponses(providerSetting, messages, params)
    }

    override suspend fun streamText(
        providerSetting: T,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): Flow<StreamChunk> = delegate.streamText(providerSetting, prepare(providerSetting, messages, params), params)

    private suspend fun prepare(
        provider: T,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): List<UIMessage> {
        if (provider is ProviderSetting.LlamaCppLocal) return messages
        return session.maskMessages(messages)
    }
}

@Suppress("UNCHECKED_CAST")
internal fun decorateForCloudTextMasking(
    provider: Provider<*>,
    session: CloudTextMaskingSession,
): Provider<*> = CloudTextMaskingProvider(provider as Provider<ProviderSetting>, session)
