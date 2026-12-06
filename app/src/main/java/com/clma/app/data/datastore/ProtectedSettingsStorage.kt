package com.clma.app.data.datastore

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.core.FileStorage
import androidx.datastore.core.Serializer
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesFileSerializer
import androidx.datastore.preferences.core.booleanPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Retain the existing AndroidX Preferences data model and transactional FileStorage; only the
 * bytes submitted to FileStorage are encrypted. A protected record never falls back to plaintext.
 */
internal class ProtectedSettingsSerializer(
    private val key: (create: Boolean) -> SecretKey,
) : Serializer<Preferences> {
    override val defaultValue: Preferences get() = PreferencesFileSerializer.defaultValue

    override suspend fun readFrom(input: InputStream): Preferences {
        val stored = input.readBytes()
        val plaintext = try {
            check(stored.size >= HEADER.size + IV_BYTES + TAG_BYTES &&
                HEADER.indices.all { stored[it] == HEADER[it] }) { "Invalid settings envelope" }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(false),
                GCMParameterSpec(TAG_BYTES * 8, stored, HEADER.size, IV_BYTES))
            cipher.updateAAD(HEADER)
            val offset = HEADER.size + IV_BYTES
            cipher.doFinal(stored, offset, stored.size - offset)
        } catch (failure: Exception) {
            // Not a DataStore CorruptionException: never run a reset handler for lost keys
            // or unauthenticated data. The original file is kept intact for explicit recovery.
            throw IOException("Unable to unlock protected settings", failure)
        }
        return try {
            PreferencesFileSerializer.readFrom(plaintext.inputStream())
        } finally {
            plaintext.fill(0)
        }
    }

    override suspend fun writeTo(t: Preferences, output: OutputStream) {
        val buffer = ClearableBytes()
        val plaintext = try {
            PreferencesFileSerializer.writeTo(t, buffer)
            buffer.toByteArray()
        } finally {
            buffer.clear()
        }
        try {
            val protected = try {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, key(true))
                check(cipher.iv.size == IV_BYTES)
                cipher.updateAAD(HEADER)
                HEADER + cipher.iv + cipher.doFinal(plaintext)
            } catch (failure: Exception) {
                throw IOException("Unable to encrypt settings", failure)
            }
            output.write(protected)
        } finally {
            plaintext.fill(0)
        }
    }

    private class ClearableBytes : ByteArrayOutputStream() {
        fun clear() = buf.fill(0)
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val STORE = "AndroidKeyStore"
        private const val ALIAS = "clma_settings_store_v1"
        private const val IV_BYTES = 12
        private const val TAG_BYTES = 16
        private val HEADER = "CLMA-PREFS-1\u0000".encodeToByteArray()
        private val keyLock = Any()

        fun androidKeyStore() = ProtectedSettingsSerializer { create ->
            synchronized(keyLock) {
                val store = KeyStore.getInstance(STORE).apply { load(null) }
                (store.getKey(ALIAS, null) as? SecretKey) ?: run {
                    check(create) { "Protected settings key is missing" }
                    KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply {
                        init(KeyGenParameterSpec.Builder(ALIAS,
                            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                            .setKeySize(256)
                            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                            .build())
                    }.generateKey()
                }
            }
        }
    }
}

private val LEGACY_SETTINGS_IMPORTED = booleanPreferencesKey("_clma_legacy_settings_imported_v1")

/** Run before the existing schema transforms. Reversible until DataStore commits the new file. */
private class ProtectLegacySettings(private val original: File) : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences): Boolean =
        original.isFile && (currentData.asMap().isEmpty() || currentData[LEGACY_SETTINGS_IMPORTED] == true)

    override suspend fun migrate(currentData: Preferences): Preferences {
        if (currentData[LEGACY_SETTINGS_IMPORTED] == true) return currentData
        val legacy = original.inputStream().use { PreferencesFileSerializer.readFrom(it) }
        return legacy.toMutablePreferences().apply { this[LEGACY_SETTINGS_IMPORTED] = true }.toPreferences()
    }

    override suspend fun cleanUp() {
        // AndroidX calls this only after the migrated state has been committed.
        val oldTemp = File(original.parentFile, "${original.name}.tmp")
        if (oldTemp.exists() && !oldTemp.delete()) throw IOException("Cannot retire settings temporary file")
        if (original.exists() && !original.delete()) throw IOException("Cannot retire legacy settings file")
    }
}

internal fun protectedSettingsDataStore(
    protectedFile: File,
    legacyFile: File,
    migrations: List<DataMigration<Preferences>> = emptyList(),
    serializer: Serializer<Preferences> = ProtectedSettingsSerializer.androidKeyStore(),
    scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
): DataStore<Preferences> {
    require(protectedFile != legacyFile)
    return PreferenceDataStoreFactory.create(
        storage = FileStorage(serializer = serializer, produceFile = { protectedFile }),
        migrations = listOf(ProtectLegacySettings(legacyFile)) + migrations,
        scope = scope,
    )
}
