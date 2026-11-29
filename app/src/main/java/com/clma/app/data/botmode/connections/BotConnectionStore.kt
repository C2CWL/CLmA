package com.clma.app.data.botmode.connections

import android.content.Context
import com.clma.app.connectors.ConnectorStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
internal data class BotMailAccount(
    val id: String = UUID.randomUUID().toString(),
    val address: String,
    val username: String,
    val password: String,
    val imapHost: String,
    val imapPort: Int,
    val smtpHost: String,
    val smtpPort: Int,
    val imapStartTls: Boolean,
    val smtpStartTls: Boolean,
) {
    fun validate() {
        require('@' in address && address.length <= 254 && address.none { it.isWhitespace() || it.isISOControl() })
        require(username.isNotBlank() && password.isNotEmpty())
        require(listOf(imapHost, smtpHost).all { it.matches(Regex("[A-Za-z0-9][A-Za-z0-9.-]{0,252}")) })
        require(imapPort in 1..65535 && smtpPort in 1..65535)
    }
}

internal class BotConnectionStore(context: Context, botId: String) {
    private val secrets = ConnectorStore(context)
    private val prefix = "bot_connection_${UUID.fromString(botId)}_"
    private val mailKey = prefix + "mail"
    private val xKey = prefix + "x"

    fun mail(): BotMailAccount? = secrets.get(mailKey)?.let { Json.decodeFromString<BotMailAccount>(it) }

    fun saveMail(account: BotMailAccount) {
        account.validate()
        secrets.put(mailKey, Json.encodeToString(BotMailAccount.serializer(), account))
    }

    fun disconnectMail() = secrets.remove(mailKey)
    fun xToken(): String? = secrets.get(xKey)

    fun saveX(token: String) {
        require(token.length in 1..4096 && token.all { it in '!'..'~' })
        secrets.put(xKey, token)
    }

    fun disconnectX() = secrets.remove(xKey)
}
