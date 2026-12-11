package com.clma.app.data.secrets

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import androidx.core.content.edit
import com.clma.app.data.sync.AgentSecretBackupItem
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal const val SECRET_PURPOSE_MAX_LENGTH = 160

internal fun normalizeSecretPurpose(purpose: String?): String? =
    purpose?.trim()?.take(SECRET_PURPOSE_MAX_LENGTH)?.trimEnd()?.takeIf { it.isNotEmpty() }

/** Names and non-secret metadata; the credential is never included. */
data class SecretEntry(
    val name: String,
    val createdAt: Long?,
    val updatedAt: Long?,
    val purpose: String?,
)

/**
 * Agent-scoped encrypted secret vault.
 *
 * Why: passwords / tokens typed into chat or tool args are shipped to the LLM provider on
 * every subsequent turn. Here the value lives only on-device (AES/GCM under an Android
 * Keystore master key). The model sees the *name* (`webdav_pass`, `ssh_vps_key`, …) and
 * tools resolve it locally at execute time (`password_secret`, `stdin_secret`, …).
 *
 * Mirrors [com.clma.app.workflow.secrets.WorkflowSecretsStore] / SkillSecretsStore
 * storage discipline: device-bound key, prefs excluded from cloud backup by the
 * sharedpref deny-by-default rules. New writes require working Keystore encryption;
 * legacy obfuscated entries remain readable for recovery.
 */
class AgentSecretsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isValidName(name: String): Boolean = NAME_PATTERN.matches(name)

    fun set(name: String, value: String, purpose: String): Boolean =
        write(name, value, purpose, onlyIfAbsent = false)

    /** Never replace an existing entry, even across instances sharing the vault. */
    fun setIfAbsent(name: String, value: String, purpose: String): Boolean =
        write(name, value, purpose, onlyIfAbsent = true)

    private fun write(
        name: String,
        value: String,
        purpose: String,
        onlyIfAbsent: Boolean,
    ): Boolean = synchronized(writeLock) {
        if (!isValidName(name) || (onlyIfAbsent && has(name))) return false
        val label = normalizeSecretPurpose(purpose) ?: return false
        val (encrypted, iv) = try {
            encrypt(value)
        } catch (_: Exception) {
            Log.w(TAG, "Keystore encryption unavailable; secret was not saved")
            return false
        }
        val now = System.currentTimeMillis()
        val isNew = !prefs.contains(secretKey(name))
        prefs.edit {
            putString(secretKey(name), encrypted)
            putString(ivKey(name), iv)
            putString(purposeKey(name), label)
            // Keep the original creation time on overwrite; always refresh "last modified".
            if (isNew) putLong(createdKey(name), now)
            putLong(updatedKey(name), now)
        }
        true
    }

    fun purpose(name: String): String? = prefs.getString(purposeKey(name), null)

    /** Update metadata without reading the credential or changing its write timestamp. */
    fun setPurpose(name: String, purpose: String): Boolean = synchronized(writeLock) {
        if (!has(name)) return false
        val label = normalizeSecretPurpose(purpose) ?: return false
        prefs.edit { putString(purposeKey(name), label) }
        true
    }

    fun get(name: String): String? {
        val encrypted = prefs.getString(secretKey(name), null) ?: return null
        val iv = prefs.getString(ivKey(name), null) ?: return null
        return decrypt(encrypted, iv)
    }

    fun remove(name: String) = synchronized(writeLock) {
        prefs.edit {
            remove(secretKey(name))
            remove(ivKey(name))
            remove(purposeKey(name))
            remove(createdKey(name))
            remove(updatedKey(name))
        }
    }

    /** Names only — values never leave this class via list. */
    fun list(): List<String> =
        prefs.all.keys
            .filter { it.startsWith(SECRET_PREFIX) }
            .map { it.removePrefix(SECRET_PREFIX) }
            .filter { isValidName(it) }
            .sorted()

    /**
     * Metadata, newest first. Entries without a recorded creation time (written by a
     * build older than the timestamp feature) sort last so the list stays stable for them.
     */
    fun entries(): List<SecretEntry> =
        prefs.all.keys
            .filter { it.startsWith(SECRET_PREFIX) }
            .map { it.removePrefix(SECRET_PREFIX) }
            .filter { isValidName(it) }
            .map { name ->
                SecretEntry(
                    name = name,
                    createdAt = timestamp(createdKey(name)),
                    updatedAt = timestamp(updatedKey(name)),
                    purpose = purpose(name),
                )
            }
            .sortedWith(
                compareByDescending<SecretEntry> { it.createdAt ?: Long.MIN_VALUE }
                    .thenBy { it.name }
            )

    fun has(name: String): Boolean = prefs.contains(secretKey(name))

    fun exportAll(): List<AgentSecretBackupItem> = synchronized(writeLock) {
        list().mapNotNull { name ->
            val value = get(name) ?: return@mapNotNull null
            AgentSecretBackupItem(
                name = name,
                value = value,
                createdAt = timestamp(createdKey(name)),
                updatedAt = timestamp(updatedKey(name)),
                purpose = purpose(name),
            )
        }
    }

    fun importAll(items: List<AgentSecretBackupItem>) = synchronized(writeLock) {
        items.forEach { item ->
            if (!isValidName(item.name)) return@forEach
            val (encrypted, iv) = encrypt(item.value)
            val now = System.currentTimeMillis()
            val created = item.createdAt ?: now
            val updated = item.updatedAt ?: now
            prefs.edit {
                putString(secretKey(item.name), encrypted)
                putString(ivKey(item.name), iv)
                // A legacy backup has no purpose; do not attach the replaced secret's label.
                putString(purposeKey(item.name), normalizeSecretPurpose(item.purpose))
                putLong(createdKey(item.name), created)
                putLong(updatedKey(item.name), updated)
            }
        }
    }

    private fun encrypt(plain: String): Pair<String, String> {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
        return encode(encrypted) to encode(iv)
    }

    private fun decrypt(encrypted: String, iv: String): String? = try {
        if (iv == FALLBACK_IV_MARKER) {
            String(decode(encrypted), StandardCharsets.UTF_8)
        } else {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateKey(),
                GCMParameterSpec(GCM_TAG_BITS, decode(iv)),
            )
            String(cipher.doFinal(decode(encrypted)), StandardCharsets.UTF_8)
        }
    } catch (t: Throwable) {
        Log.w(TAG, "Decrypt failed", t)
        null
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encode(bytes: ByteArray): String =
        android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)

    private fun decode(value: String): ByteArray =
        android.util.Base64.decode(value, android.util.Base64.NO_WRAP)

    private fun secretKey(name: String): String = "$SECRET_PREFIX$name"
    private fun ivKey(name: String): String = "$IV_PREFIX$name"
    private fun purposeKey(name: String): String = "$PURPOSE_PREFIX$name"
    private fun createdKey(name: String): String = "$CREATED_PREFIX$name"
    private fun updatedKey(name: String): String = "$UPDATED_PREFIX$name"

    /** 0L means "never recorded" — treat it as absent instead of 1970-01-01. */
    private fun timestamp(key: String): Long? =
        prefs.getLong(key, 0L).takeIf { it > 0L }

    companion object {
        const val PREFS_NAME = "agent_secrets"

        private const val TAG = "AgentSecretsStore"
        private const val SECRET_PREFIX = "ag_secret_"
        private const val IV_PREFIX = "ag_iv_"
        private const val PURPOSE_PREFIX = "ag_purpose_"
        private const val CREATED_PREFIX = "ag_created_"
        private const val UPDATED_PREFIX = "ag_updated_"
        private const val KEY_ALIAS = "agent_secrets_master"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val FALLBACK_IV_MARKER = "plain"
        private val writeLock = Any()
        private val NAME_PATTERN = Regex("""[A-Za-z0-9_]{1,64}""")
    }
}
