// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/routes/sidebar-sections.ts
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.datastore

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
@SerialName("com.clma.app.data.botmode.BotPlaceColor")
enum class ArchivedPlaceColor { DEFAULT, BLUE, GREEN, PURPLE, ORANGE }

@Serializable
@SerialName("com.clma.app.data.botmode.BotPlace")
data class ArchivedPlace(
    val id: Uuid = Uuid.random(),
    val name: String,
    val color: ArchivedPlaceColor = ArchivedPlaceColor.DEFAULT,
    val botIds: Set<Uuid> = emptySet(),
    val channelIds: Set<Uuid> = emptySet(),
)
