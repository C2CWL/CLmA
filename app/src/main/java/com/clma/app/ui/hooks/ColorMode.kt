package com.clma.app.ui.hooks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.clma.app.ui.theme.ColorMode

/** SharedPreferences key of the app's own light / dark / follow-system choice ([ColorMode] name). */
const val COLOR_MODE_KEY = "colorMode"

private const val AMOLED_DARK_KEY = "amoledDark"

/** Unknown or missing stored names fall back to following the system. */
internal fun colorModeFromStoredName(stored: String?): ColorMode =
    ColorMode.entries.singleOrNull { entry -> entry.name == stored } ?: ColorMode.SYSTEM

/** Writable state of the stored light / dark / system choice. */
private class StoredColorMode(
    private val storedName: MutableState<String?>,
) : MutableState<ColorMode> {
    override var value: ColorMode
        get() = colorModeFromStoredName(storedName.value)
        set(value) {
            storedName.value = value.name
        }

    override fun component1(): ColorMode = value

    override fun component2(): (ColorMode) -> Unit = { newValue -> value = newValue }
}

@Composable
fun rememberColorMode(): MutableState<ColorMode> {
    val storedName = rememberSharedPreferenceString(COLOR_MODE_KEY, ColorMode.SYSTEM.name)
    return remember(storedName) { StoredColorMode(storedName) }
}

@Composable
fun rememberCurrentColorMode(): ColorMode {
    val storedName by rememberSharedPreferenceString(COLOR_MODE_KEY, ColorMode.SYSTEM.name)
    return colorModeFromStoredName(storedName)
}

@Composable
fun rememberAmoledDarkMode(): MutableState<Boolean> =
    rememberSharedPreferenceBoolean(AMOLED_DARK_KEY, false)
