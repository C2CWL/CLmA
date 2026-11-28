// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/automations/AppEventEditor.tsx, server/routes/jobs.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.local

import kotlinx.serialization.Serializable

@Serializable
internal data class BotLocalRule(
    val id: String,
    val sourcePackage: String,
    val titleContains: String,
    val textContains: String,
    val prompt: String,
    val enabled: Boolean = true,
) {
    fun matches(packageName: String, title: String, text: String): Boolean =
        enabled && sourcePackage == packageName &&
            title.contains(titleContains, ignoreCase = true) &&
            text.contains(textContains, ignoreCase = true)
}
