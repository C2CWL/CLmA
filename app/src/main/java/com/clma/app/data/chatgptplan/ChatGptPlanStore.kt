package com.clma.app.data.chatgptplan

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
internal class PlanAccount(
    val clientId: String,
    val subject: String,
    val email: String? = null,
    val credentials: PlanCredentials? = null,
)

@Serializable
internal class PlanCredentials(
    val idToken: String,
    val accessToken: String,
    val refreshToken: String,
    val scopes: Set<String>,
    val expiresAtSeconds: Long,
)

@Serializable
internal data class PlanDiskState(
    val hostId: String = "urn:uuid:${UUID.randomUUID()}",
    val activeId: String? = null,
    val accounts: List<PlanAccount> = emptyList(),
)

internal class PlanStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "chatgpt_plan_accounts.enc"))
    private var fresh = PlanDiskState()

    fun read(): PlanDiskState {
        val bytes = try { file.readFully() } catch (_: FileNotFoundException) { return fresh }
        require(bytes.size in 29..1_048_576)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        return Json.decodeFromString<PlanDiskState>(cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString())
    }

    fun write(state: PlanDiskState) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        require(cipher.iv.size == 12)
        val encrypted = cipher.iv + cipher.doFinal(Json.encodeToString(state).encodeToByteArray())
        require(encrypted.size <= 1_048_576)
        val output = file.startWrite()
        try {
            output.write(encrypted)
            file.finishWrite(output)
        } catch (failure: Exception) {
            file.failWrite(output)
            throw failure
        }
        fresh = state
    }

    private fun key(): SecretKey {
        val alias = "clma_chatgpt_plan_accounts_v1"
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }
}
