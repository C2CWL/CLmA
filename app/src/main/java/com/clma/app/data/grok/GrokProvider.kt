package com.clma.app.data.grok

import com.clma.ai.util.HttpException
import com.clma.ai.util.withHttpFailureMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import com.clma.ai.core.ReasoningLevel
import com.clma.ai.provider.CustomBody
import com.clma.ai.provider.CustomHeader
import com.clma.ai.provider.ImageEditParams
import com.clma.ai.provider.ImageGenerationParams
import com.clma.ai.provider.Modality
import com.clma.ai.provider.Model
import com.clma.ai.provider.ModelAbility
import com.clma.ai.provider.ModelType
import com.clma.ai.provider.Provider
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.provider.TextGenerationParams
import com.clma.ai.provider.TextGenerationResult
import com.clma.ai.provider.providers.openai.ResponseAPI
import com.clma.ai.provider.providers.openai.buildXaiImageEditRequestBody
import com.clma.ai.provider.providers.openai.xaiImageAspectRatio
import com.clma.ai.ui.ImageGenerationItem
import com.clma.ai.ui.StreamChunk
import com.clma.ai.ui.UIMessage
import com.clma.ai.util.mergeCustomHeaders
import com.clma.common.http.await
import com.clma.app.AppScope
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody.Companion.asResponseBody
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

class GrokProvider(
    private val client: OkHttpClient,
    private val repository: GrokAccountRepository,
    private val json: Json,
    private val scope: AppScope,
) : Provider<ProviderSetting.Grok> {

    override suspend fun listModels(providerSetting: ProviderSetting.Grok): List<Model> =
        withContext(Dispatchers.IO) {
            val account = repository.acquireAccount()
            val request = Request.Builder()
                .url("$API_BASE/models")
                .grokHeaders(account)
                .get()
                .build()
            val modelListBody = try {
                client.newCall(request).await().use { response ->
                    if (!response.isSuccessful) {
                        if (response.code == 401) repository.markInvalid(account.id)
                        throw grokHttpFailure(GrokStage.MODELS, response.code)
                    }
                    response.body.string()
                }
            } catch (failure: GrokFailure) {
                throw failure
            } catch (error: IOException) {
                throw grokTransportFailure(GrokStage.MODELS, error)
            }
            val models = json.parseToJsonElement(modelListBody)
                .jsonObject["data"]?.jsonArray
                ?: return@withContext emptyList()
            models.mapNotNull { element ->
                val item = element.jsonObject
                val id = item["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                // xAI's /models already lists the Grok Imagine image models next to the chat
                // models. Tag the image-generation ones as ModelType.IMAGE so they appear in the
                // image-generation picker (which filters strictly by ModelType.IMAGE), the same
                // way an image-capable OpenRouter model does. Classified by name off the live
                // list, so new Imagine image releases surface automatically with no pinned list.
                if (isGrokImageModel(id)) {
                    Model(
                        modelId = id,
                        displayName = id,
                        type = ModelType.IMAGE,
                        inputModalities = listOf(Modality.TEXT),
                        outputModalities = listOf(Modality.IMAGE),
                    )
                } else {
                    Model(
                        modelId = id,
                        displayName = id,
                        inputModalities = listOf(Modality.TEXT, Modality.IMAGE),
                        abilities = listOf(ModelAbility.TOOL, ModelAbility.REASONING),
                    )
                }
            }
        }

    override suspend fun generateText(
        providerSetting: ProviderSetting.Grok,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): TextGenerationResult {
        val account = repository.acquireAccount()
        val status = AtomicInteger(0)
        return try {
            responseApiFor(account, status).generateText(
                providerSetting = syntheticSetting(providerSetting, account),
                messages = messages,
                params = withGrokParams(params, account),
            )
        } catch (error: Exception) {
            throw inferenceFailure(status.get(), error)
        }
    }

    override suspend fun streamText(
        providerSetting: ProviderSetting.Grok,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): Flow<StreamChunk> = flow {
        val account = repository.acquireAccount()
        val status = AtomicInteger(0)
        val stream = responseApiFor(account, status).streamText(
            providerSetting = syntheticSetting(providerSetting, account),
            messages = messages,
            params = withGrokParams(params, account),
        )
        var emitted = false
        stream.catch { error ->
            // Keep the original exception and its partial-output metadata once streaming began.
            throw if (emitted) error else inferenceFailure(status.get(), error)
        }.collect { chunk ->
            emitted = true
            emit(chunk)
        }
    }

    private fun inferenceFailure(status: Int, error: Throwable): Throwable = when {
        // Quota-aware retries depend on retaining the provider's original exception.
        error is CancellationException || error is HttpException -> error
        status == 401 || status == 403 || status == 408 || status == 504 ->
            grokHttpFailure(GrokStage.INFERENCE, status).also { failure ->
                error.suppressed.forEach(failure::addSuppressed)
            }
        status == 0 && error is IOException -> grokTransportFailure(GrokStage.INFERENCE, error)
        else -> error
    }

    // apiKey = the account's own OAuth token, so ResponseAPI's normal "Authorization: Bearer
    // <apiKey>" header lands on exactly the token grokHeaders used to set by hand.
    private fun syntheticSetting(providerSetting: ProviderSetting.Grok, account: GrokAccount) =
        ProviderSetting.OpenAI(
            id = providerSetting.id,
            enabled = providerSetting.enabled,
            name = providerSetting.name,
            models = providerSetting.models,
            baseUrl = API_BASE,
            apiKey = account.accessToken,
            useResponseApi = true,
        )

    private fun withGrokParams(params: TextGenerationParams, account: GrokAccount): TextGenerationParams {
        val reasoningEffort = params.model.abilities
            .takeIf { it.contains(ModelAbility.REASONING) }
            ?.let { grokReasoningEffort(params.reasoningLevel) }
        return params.copy(
            customHeaders = params.customHeaders + CustomHeader("User-Agent", GrokOAuthManager.clientUserAgent),
            customBody = params.customBody + listOfNotNull(
                reasoningEffort?.let { effort ->
                    CustomBody(
                        key = "reasoning",
                        value = buildJsonObject { put("effort", effort) },
                    )
                },
            ),
        )
    }

    /**
     * Wraps [client] with an account-scoped interceptor so a 401 (invalidated token) on this
     * account is detected from the same response that carries the model reply, without a second
     * network round-trip. Also patches a missing Content-Type so OkHttp's SSE factory recognizes
     * the stream - some xAI backend responses omit it.
     */
    private fun responseApiFor(account: GrokAccount, status: AtomicInteger): ResponseAPI {
        val accountAwareClient = client.newBuilder()
            .addNetworkInterceptor { chain ->
                val response = chain.proceed(chain.request())
                status.set(response.code)
                if (response.code == 401) {
                    scope.launch { repository.markInvalid(account.id) }
                }
                if (response.isSuccessful && response.header("Content-Type") == null) {
                    val body = response.body
                    response.newBuilder()
                        .header("Content-Type", "text/event-stream")
                        .body(
                            body.source().asResponseBody(
                                contentType = "text/event-stream".toMediaType(),
                                contentLength = body.contentLength(),
                            )
                        )
                        .build()
                } else {
                    response
                }
            }
            .build()
        return ResponseAPI(accountAwareClient)
    }

    // xAI's Grok Imagine image generation is OpenAI-compatible: a single POST to
    // /v1/images/generations, authenticated with the same subscription OAuth token used for chat.
    // Unlike OpenAI it takes aspect_ratio + resolution rather than a pixel size string.
    override suspend fun generateImage(
        providerSetting: ProviderSetting,
        params: ImageGenerationParams,
    ): Flow<ImageGenerationItem> = flow {
        val account = repository.acquireAccount()
        val body = buildJsonObject {
            put("model", params.model.modelId)
            put("prompt", params.prompt)
            put("aspect_ratio", xaiImageAspectRatio(params.aspectRatio))
            put("resolution", GROK_IMAGE_RESOLUTION)
            put("n", params.numOfImages.coerceIn(1, 10))
            // Ask for base64 directly; grok-imagine's default URLs are short-lived (imgen.x.ai
            // temp URLs that 404 within minutes). parseGrokImageResponse still falls back to
            // downloading a url if a model ignores this.
            put("response_format", "b64_json")
        }
        val request = Request.Builder()
            .url("$API_BASE/images/generations")
            .grokHeaders(account)
            .addHeader("Content-Type", "application/json")
            .post(json.encodeToString(body).toRequestBody("application/json".toMediaType()))
            .build()
        val items = withContext(Dispatchers.IO) {
            val response = client.newCall(request).await()
            val bodyStr = response.body.string()
            if (!response.isSuccessful) {
                if (response.code == 401) repository.markInvalid(account.id)
                throw checkNotNull(IllegalStateException("Failed to generate image: ${response.code} $bodyStr").withHttpFailureMetadata(response))
            }
            parseGrokImageResponse(bodyStr)
        }
        items.forEach { emit(it) }
    }

    override suspend fun editImage(
        providerSetting: ProviderSetting,
        params: ImageEditParams,
    ): Flow<ImageGenerationItem> = flow {
        val items = withContext(Dispatchers.IO) {
            val body = buildXaiImageEditRequestBody(params)
            val account = repository.acquireAccount()
            val request = Request.Builder()
                .url("$API_BASE/images/edits")
                .headers(providerSetting.mergeCustomHeaders(params.customHeaders))
                .grokHeaders(account)
                .post(body)
                .build()
            client.newCall(request).await().use { response ->
                val bodyStr = response.body.string()
                if (!response.isSuccessful) {
                    if (response.code == 401) repository.markInvalid(account.id)
                    error("Failed to edit Grok image: ${response.code} $bodyStr")
                }
                parseGrokImageResponse(bodyStr)
            }
        }
        items.forEach { emit(it) }
    }

    @OptIn(ExperimentalEncodingApi::class)
    private suspend fun parseGrokImageResponse(bodyStr: String): List<ImageGenerationItem> {
        val data = json.parseToJsonElement(bodyStr).jsonObject["data"]?.jsonArray
            ?: error("No data in Grok image response")
        return data.map { element ->
            val obj = element.jsonObject
            val b64 = obj["b64_json"]?.jsonPrimitive?.contentOrNull
            if (b64 != null) {
                ImageGenerationItem(data = b64, mimeType = "image/png")
            } else {
                // grok-imagine returns short-lived imgen.x.ai URLs that 404 within minutes, so
                // materialise the bytes immediately rather than handing the URL downstream.
                val url = obj["url"]?.jsonPrimitive?.contentOrNull
                    ?: error("Grok image response had neither b64_json nor url")
                downloadImageAsBase64(url)
            }
        }
    }

    @OptIn(ExperimentalEncodingApi::class)
    private suspend fun downloadImageAsBase64(url: String): ImageGenerationItem =
        withContext(Dispatchers.IO) {
            val response = client.newCall(Request.Builder().url(url).get().build()).await()
            if (!response.isSuccessful) {
                error("Failed to download generated image: ${response.code}")
            }
            val respBody = response.body
            val mimeType = respBody.contentType()?.toString() ?: "image/png"
            ImageGenerationItem(data = Base64.encode(respBody.bytes()), mimeType = mimeType)
        }

    private fun Request.Builder.grokHeaders(account: GrokAccount): Request.Builder {
        return header("Authorization", "Bearer ${account.accessToken}")
            .header("User-Agent", GrokOAuthManager.clientUserAgent)
    }

    private companion object {
        const val API_BASE = "https://api.x.ai/v1"

        // Default output resolution for Grok Imagine image generation ("1k" or "2k").
        const val GROK_IMAGE_RESOLUTION = "1k"
    }
}

// The Grok Imagine image-generation models are listed by /models under the "*image*" family
// (e.g. grok-imagine-image, grok-imagine-image-quality). "grok-imagine-video" has no "image"
// substring, so the video-generation models are naturally excluded.
internal fun isGrokImageModel(id: String): Boolean = id.contains("image", ignoreCase = true)

internal fun grokReasoningEffort(level: ReasoningLevel): String? {
    return when (level) {
        ReasoningLevel.AUTO -> null
        ReasoningLevel.OFF -> null
        ReasoningLevel.LOW -> "low"
        ReasoningLevel.MEDIUM -> "medium"
        ReasoningLevel.HIGH -> "high"
        ReasoningLevel.XHIGH -> "high"
        ReasoningLevel.MAX -> "high"
    }
}
