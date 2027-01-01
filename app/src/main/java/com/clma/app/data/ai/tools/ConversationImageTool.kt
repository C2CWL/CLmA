package com.clma.app.data.ai.tools

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.clma.ai.core.InputSchema
import com.clma.ai.core.MessageRole
import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.ai.util.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.File

/** References identify a part in a stored message, never an arbitrary path supplied by the model. */
internal fun conversationImageRef(
    message: UIMessage,
    partIndex: Int,
): String = "${message.id}:$partIndex"

fun createConversationImageTool(
    context: Context,
    modelCanSeeImages: Boolean,
    messages: suspend () -> List<UIMessage>,
): Tool =
    Tool(
        name = "conversation_image",
        description =
            "List or view user-uploaded images in the CURRENT conversation's selected branch, including compacted history. " +
                "Without image_ref, lists up to 20 stable image references with dates and nearby text (offset paginates). " +
                "With image_ref, returns one real image for visual inspection, at most 2048px and 2 MiB. " +
                "Use this instead of text search when an older screenshot has been elided. No arbitrary paths or other conversations. " +
                "A sub-agent runs in a separate empty conversation and cannot read these images — " +
                "never dispatch one to look at a screenshot; view it yourself with this tool.",
        parameters = {
            InputSchema.Obj(
                properties =
                    buildJsonObject {
                        put(
                            "image_ref",
                            buildJsonObject {
                                put("type", "string")
                                put("description", "Stable reference from an elided image placeholder or this tool's listing; omit to list")
                            },
                        )
                        put(
                            "offset",
                            buildJsonObject {
                                put("type", "integer")
                                put("minimum", 0)
                                put("description", "Listing offset, default 0")
                            },
                        )
                    },
            )
        },
        execute = { input ->
            val args = input.jsonObject
            val ref = args["image_ref"]?.jsonPrimitive?.contentOrNull
            val images =
                messages().filter { it.role == MessageRole.USER && !it.isSynthetic }.flatMap { message ->
                    message.parts.mapIndexedNotNull { index, part ->
                        if (part is UIMessagePart.Image) Triple(conversationImageRef(message, index), message, part) else null
                    }
                }
            if (ref == null) {
                val offset = (args["offset"]?.jsonPrimitive?.intOrNull ?: 0).coerceAtLeast(0)
                val page = images.drop(offset).take(20)
                listOf(
                    UIMessagePart.Text(
                        buildJsonObject {
                            put(
                                "images",
                                buildJsonArray {
                                    page.forEach { (imageRef, message, _) ->
                                        add(
                                            buildJsonObject {
                                                put("image_ref", imageRef)
                                                put("date", message.createdAt.toString())
                                                put("text", message.toText().take(240))
                                            },
                                        )
                                    }
                                },
                            )
                            if (images.size.toLong() > offset.toLong() + page.size) put("next_offset", offset + page.size)
                        }.toString(),
                    ),
                )
            } else if (!modelCanSeeImages) {
                imageRecallError("vision_unavailable", "The current model cannot see images. Do not guess their contents.")
            } else {
                val image = images.firstOrNull { it.first == ref }?.third
                if (image == null) {
                    imageRecallError(
                        "image_not_found",
                        "Reference is not in this conversation's selected user messages. " +
                            "If this is a sub-agent run, it has its own empty conversation and can " +
                            "never see the parent's images — report that back instead of retrying. " +
                            "Otherwise list images to find a valid reference.",
                    )
                } else if (!image.url.startsWith("file://") && !image.url.startsWith("content://")) {
                    imageRecallError("unsupported_source", "Only locally stored attachments can be recalled; no remote fetch is performed.")
                } else {
                    withContext(Dispatchers.IO) {
                        val bitmap = image.toBitmap(context, maxDimension = 2048)
                        if (bitmap == null) {
                            val missing = imageRecallSourceMissing(context, image.url)
                            val fileState = describeImageSource(image.url)
                            Log.w(
                                TAG,
                                "conversation_image: decode failed ref=$ref url=$fileState missingSource=$missing",
                            )
                            if (missing) {
                                imageRecallError(
                                    "image_missing",
                                    "The attachment file no longer exists on disk ($fileState). It was deleted or the source URI is no longer readable; the original upload cannot be recalled.",
                                )
                            } else {
                                imageRecallError(
                                    "image_unavailable",
                                    "The attachment exists ($fileState) but Android could not decode it (unsupported format or corrupt data).",
                                )
                            }
                        } else {
                            try {
                                val bytes =
                                    ByteArrayOutputStream().use { output ->
                                        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, output)
                                        output.toByteArray()
                                    }
                                if (bytes.size > 2 * 1024 * 1024) {
                                    imageRecallError("image_too_large", "The resized image exceeds 2 MiB; use a cropped attachment.")
                                } else {
                                    listOf(
                                        UIMessagePart.Text(
                                            buildJsonObject {
                                                put("image_ref", ref)
                                                put("visible_to_you", true)
                                                put("width", bitmap.width)
                                                put("height", bitmap.height)
                                            }.toString(),
                                        ),
                                        UIMessagePart.Image("data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)),
                                    )
                                }
                            } finally {
                                bitmap.recycle()
                            }
                        }
                    }
                }
            }
        },
    )

private const val TAG = "ConversationImageTool"

/**
 * Tells a deleted attachment apart from one that is still on disk but undecodable.
 *
 * `image_unavailable` used to cover both cases, which made a recall failure impossible to
 * diagnose after a model switch: a pruned `file://` upload and a HEIC/corrupt bitmap looked
 * identical to the model and to the log.
 */
private fun imageRecallSourceMissing(context: Context, url: String): Boolean = when {
    url.startsWith("file://") -> runCatching {
        android.net.Uri.parse(url).path?.let(::File)?.isFile == true
    }.getOrDefault(false).not()
    url.startsWith("content://") -> runCatching {
        context.contentResolver.openInputStream(android.net.Uri.parse(url))?.use { true } ?: false
    }.getOrDefault(false).not()
    else -> true
}

/** Diagnostic form of the source URL: scheme, file name, and whether the file is still there. */
private fun describeImageSource(url: String): String = runCatching {
    val scheme = url.substringBefore("://", missingDelimiterValue = "raw")
    if (url.startsWith("file://")) {
        val file = android.net.Uri.parse(url).path?.let(::File)
        val state = when {
            file == null -> "unparseable-path"
            file.isFile -> "exists size=${file.length()}"
            else -> "missing"
        }
        "$scheme:${file?.name}($state)"
    } else {
        "$scheme:${url.substringAfterLast('/').take(80)}"
    }
}.getOrDefault("unparseable")

private fun imageRecallError(
    code: String,
    detail: String,
): List<UIMessagePart> =
    listOf(
        UIMessagePart.Text(
            buildJsonObject {
                put("error", code)
                put("detail", detail)
            }.toString(),
        ),
    )
