package com.clma.app.ui.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val randomAccentSession = RandomThemeAccentSession()
private const val LAST_ACCENT_KEY = "last_accent"
private const val NO_ACCENT = -1L

/** Store the last seed outside Settings so writing it does not churn theme state or backups. */
@Composable
internal fun rememberRandomThemeAccent(): State<Long?> {
    val context = LocalContext.current.applicationContext
    return produceState<Long?>(null, context) {
        value = withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences("random_theme_accent", Context.MODE_PRIVATE)
            randomAccentSession.resolve(
                previous = { prefs.getLong(LAST_ACCENT_KEY, NO_ACCENT).takeUnless { it == NO_ACCENT } },
                // Commit before returning, even if the process is killed shortly after launch.
                persist = { prefs.edit().putLong(LAST_ACCENT_KEY, it).commit() },
            )
        }
    }
}
