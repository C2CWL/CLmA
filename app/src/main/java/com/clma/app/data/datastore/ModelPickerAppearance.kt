package com.clma.app.data.datastore

import kotlinx.serialization.Serializable

@Serializable
enum class PickerPreset { IOS, MATERIAL, MINIMAL, CUSTOM }

@Serializable
enum class PickerLayout { GROUPED, CARDS, PLAIN }

@Serializable
enum class PickerCapabilities { HIDDEN, SUMMARY, FULL }

@Serializable
data class PickerStyle(
    val layout: PickerLayout = PickerLayout.GROUPED,
    val capabilities: PickerCapabilities = PickerCapabilities.SUMMARY,
    val compact: Boolean = false,
    val showLogo: Boolean = true,
    val showProviderBar: Boolean = true,
)

/** Presets never overwrite the user's last custom style. */
@Serializable
data class ModelPickerAppearance(
    val preset: PickerPreset = PickerPreset.IOS,
    val custom: PickerStyle = PickerStyle(),
) {
    fun resolve(): PickerStyle = when (preset) {
        PickerPreset.IOS -> PickerStyle()
        PickerPreset.MATERIAL -> PickerStyle(PickerLayout.CARDS, PickerCapabilities.FULL)
        PickerPreset.MINIMAL -> PickerStyle(
            PickerLayout.PLAIN, PickerCapabilities.HIDDEN, compact = true, showLogo = false,
        )
        PickerPreset.CUSTOM -> custom
    }
}
