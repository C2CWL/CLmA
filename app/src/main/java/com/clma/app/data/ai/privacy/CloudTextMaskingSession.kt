package com.clma.app.data.ai.privacy

import com.clma.ai.ui.UIMessage
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.usage.currentUsageCallContext
import com.clma.common.android.Logging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import javax.crypto.SecretKey

/** Shared by the model wrapper and text-reading tools. A null masker means masking is off. */
class CloudTextMaskingSession internal constructor(
    private val maskerForRequest: suspend () -> CloudTextMasker?,
    private val contacts: ChatContactAliases,
) {
    internal constructor(settingsStore: SettingsStore, key: () -> SecretKey, contacts: ChatContactAliases) : this(
        maskerForRequest = {
            val current = settingsStore.settingsFlow.value
            val settings =
                if (!current.init) {
                    current
                } else {
                    withTimeoutOrNull(5_000) { settingsStore.settingsFlow.first { !it.init } }
                        ?: throw IOException("Privacy settings unavailable; request not sent")
                }
            val conversation = currentUsageCallContext()?.conversationId
            if (!settings.cloudTextMasking) {
                null
            } else {
                CloudTextMasker(conversation ?: "request", settings.cloudMaskRules, key)
            }
        },
        contacts = contacts,
    )

    suspend fun maskMessages(messages: List<UIMessage>): List<UIMessage> =
        withContext(Dispatchers.IO) {
            val masker = maskerForRequest() ?: return@withContext messages
            check(messages.none { it.nativeResponsesContext != null }) {
                "OpenAI native Compact state cannot be replayed with cloud text masking enabled"
            }
            masker.messages(messages).also { record(masker) }
        }

    internal suspend fun requireNativeCompactionAllowed() = withContext(Dispatchers.IO) {
        check(maskerForRequest() == null) { "OpenAI native Compact is unavailable with cloud text masking enabled" }
    }

    suspend fun maskToolText(text: String): String {
        val masker = maskerForRequest() ?: return text
        return masker.mask(text).also { record(masker) }
    }

    private suspend fun record(masker: CloudTextMasker) {
        Logging.log("CloudMasking", "masking_hits=${masker.maskingHits}")
        val conversation = currentUsageCallContext()?.conversationId ?: return
        contacts.record(conversation, masker.contactAliases())
    }
}
