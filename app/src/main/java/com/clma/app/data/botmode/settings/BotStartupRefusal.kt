// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/thread-model.ts, server/automatic-recovery.ts, server/image-generation.ts
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.

// Adapted third-party code. See the repository’s third-party attribution for this file.

package com.clma.app.data.botmode.settings

import com.clma.ai.util.HttpException
import com.clma.ai.util.HttpFailureMetadata
import kotlin.coroutines.cancellation.CancellationException

internal fun Throwable.isBotStartupRefusal(image: Boolean = false): Boolean {
    if (this is CancellationException) return false
    val failures = generateSequence(this) { it.cause }.take(16).toList()
    if (failures.any { it is CancellationException }) return false
    val metadata = failures.flatMap { it.suppressed.filterIsInstance<HttpFailureMetadata>() }
    if (metadata.any { it.outputStarted }) return false
    val status = metadata.firstOrNull()?.status
        ?: failures.filterIsInstance<HttpException>().firstNotNullOfOrNull { it.statusCode }
    return status == 401 || status == 402 || status == 429 ||
        (if (image) status == 403 else status == 404)
}
