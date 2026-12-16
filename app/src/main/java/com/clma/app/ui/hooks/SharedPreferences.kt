package com.clma.app.ui.hooks

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow

/**
 * Small preferences file shared by a few UI choices (light/dark mode, AMOLED, drawer options...).
 * The file name is part of the persisted data location and must stay unchanged so existing
 * installs keep their values.
 */
private const val UI_PREFERENCES_FILE = "rikkahub.preferences"

private fun Context.uiPreferences(): SharedPreferences =
    getSharedPreferences(UI_PREFERENCES_FILE, Context.MODE_PRIVATE)

/**
 * Emits the current value of [key] and then every later change of that key.
 * Nothing is emitted up front when the key has never been stored; collectors then keep the
 * initial value they were given.
 */
private fun <T> SharedPreferences.observeKey(
    key: String,
    read: SharedPreferences.() -> T,
): Flow<T> = callbackFlow {
    val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changedKey ->
        if (changedKey == key) trySend(read())
    }
    registerOnSharedPreferenceChangeListener(listener)
    if (contains(key)) send(read())
    awaitClose { unregisterOnSharedPreferenceChangeListener(listener) }
}.buffer(Channel.UNLIMITED)

fun SharedPreferences.getStringFlowForKey(keyForString: String, defaultValue: String? = null): Flow<String?> =
    observeKey(keyForString) { getString(keyForString, defaultValue) }

fun SharedPreferences.getBooleanFlowForKey(keyForBoolean: String, defaultValue: Boolean = false): Flow<Boolean> =
    observeKey(keyForBoolean) { getBoolean(keyForBoolean, defaultValue) }

/**
 * A [MutableState] whose value lives in the UI preferences file under [key].
 * Reading returns the latest stored value; writing stores the new value, and the stored value
 * flows back through the change listener.
 */
private class StoredPreferenceState<T>(
    private val prefs: SharedPreferences,
    private val key: String,
    private val latest: () -> T,
    private val store: SharedPreferences.Editor.(T) -> Unit,
) : MutableState<T> {
    override var value: T
        get() = latest()
        set(value) {
            prefs.edit { store(value) }
        }

    override fun component1(): T = value

    override fun component2(): (T) -> Unit = { newValue -> value = newValue }
}

@Composable
fun rememberSharedPreferenceString(
    keyForString: String,
    defaultValue: String? = null
): MutableState<String?> {
    val context = LocalContext.current
    val prefs = remember { context.uiPreferences() }
    val changes = remember(keyForString, defaultValue) {
        prefs.getStringFlowForKey(keyForString, defaultValue)
    }
    val collected by changes.collectAsStateWithLifecycle(prefs.getString(keyForString, defaultValue))
    val latest = rememberUpdatedState(collected)
    return remember {
        StoredPreferenceState<String?>(
            prefs = prefs,
            key = keyForString,
            latest = { latest.value },
            store = { newValue -> putString(keyForString, newValue) },
        )
    }
}

@Composable
fun rememberSharedPreferenceBoolean(
    keyForBoolean: String,
    defaultValue: Boolean = false
): MutableState<Boolean> {
    val context = LocalContext.current
    val prefs = remember { context.uiPreferences() }
    val changes = remember(keyForBoolean, defaultValue) {
        prefs.getBooleanFlowForKey(keyForBoolean, defaultValue)
    }
    val collected by changes.collectAsStateWithLifecycle(prefs.getBoolean(keyForBoolean, defaultValue))
    val latest = rememberUpdatedState(collected)
    return remember {
        StoredPreferenceState(
            prefs = prefs,
            key = keyForBoolean,
            latest = { latest.value },
            store = { newValue -> putBoolean(keyForBoolean, newValue) },
        )
    }
}

fun Context.writeStringPreference(key: String, value: String?) {
    uiPreferences().edit { putString(key, value) }
}

fun Context.readStringPreference(key: String, defaultValue: String? = null): String? =
    uiPreferences().getString(key, defaultValue)

fun Context.writeBooleanPreference(key: String, value: Boolean) {
    uiPreferences().edit { putBoolean(key, value) }
}

fun Context.readBooleanPreference(key: String, defaultValue: Boolean = false): Boolean =
    uiPreferences().getBoolean(key, defaultValue)
