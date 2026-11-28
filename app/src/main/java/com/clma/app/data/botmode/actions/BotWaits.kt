// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/waits.ts, server/host/long-waits.ts, server/routes/waits.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.actions

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.clma.app.R
import com.clma.app.data.ai.net.GuardedDns
import com.clma.app.data.ai.net.hostIsBlockedLiteral
import com.clma.app.service.ChatService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.IOException
import java.net.Proxy
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.uuid.Uuid

private val Context.waitData by preferencesDataStore("bot_condition_waits")
private val waitsKey = stringPreferencesKey("waits")

@Serializable
internal data class BotWait(
    val id: String,
    val bot: String,
    val chat: String,
    val label: String,
    val kind: String,
    val target: String,
    val followUp: String,
    val expiresAt: Long,
    val baseline: String? = null,
    val workspace: String? = null,
    val timedOut: Boolean? = null,
    val notified: Boolean = false,
)

internal class BotWaits(private val context: Context) {
    private val store = context.applicationContext.waitData
    private val work get() = WorkManager.getInstance(context)

    private fun decode(raw: String?): List<BotWait> =
        raw?.let { Json.decodeFromString<List<BotWait>>(it) }.orEmpty()

    suspend fun get(id: String): BotWait? = decode(store.data.first()[waitsKey]).find { it.id == id }

    private suspend fun edit(transform: (List<BotWait>) -> List<BotWait>) {
        store.edit { it[waitsKey] = Json.encodeToString(transform(decode(it[waitsKey]))) }
    }

    suspend fun remove(id: String) = edit { waits -> waits.filterNot { it.id == id } }

    suspend fun latch(id: String, timeout: Boolean) = edit { waits ->
        waits.map { if (it.id == id && it.timedOut == null) it.copy(timedOut = timeout) else it }
    }

    suspend fun markNotified(id: String) = edit { waits ->
        waits.map { if (it.id == id) it.copy(notified = true) else it }
    }

    fun tools(bot: Uuid, chat: Uuid, service: ChatService) = listOf(
        botActionTool(
            "wait_until",
            "Wait locally for a public webpage to change or a file to appear in this Bot's workspace Files. " +
                "Checks run in the background roughly every 15 minutes. End the current turn after registering " +
                "and let the app resume this chat when the condition is met.",
            mapOf("kind" to "url_changed or file_exists", "target" to "Public URL or workspace-relative path",
                "label" to "Short user-facing description", "follow_up" to "Original user's requested continuation",
                "hours" to "Whole hours before timeout, 1–168, default 24"),
            listOf("kind", "target", "label"), approval = true,
        ) { args ->
            check(service.hasBotActionConversation(bot, chat)) { "Bot conversation unavailable." }
            val kind = args.actionText("kind", 32)
            val target = args.actionText("target", 2048)
            val label = args.actionText("label", 200)
            val hoursText = args.actionText("hours", 3)
            val hours = if (hoursText.isEmpty()) 24 else hoursText.toIntOrNull()
            require(kind in setOf("url_changed", "file_exists") && label.isNotEmpty() &&
                hours != null && hours in 1..168) { "Invalid wait kind, label or duration." }
            val workspace = if (kind == "file_exists") {
                require(target.isNotBlank() && target.split('/').all {
                    it.isNotBlank() && it != "." && it != ".."
                } && target.none { it == '\\' || it.isISOControl() }) { "Use a path relative to workspace Files." }
                requireNotNull(service.botWaitWorkspace(bot)) { "This Bot has no workspace." }
            } else null
            val baseline = if (kind == "url_changed") fingerprint(target) else null
            if (workspace != null && service.botWaitFileExists(workspace, target)) {
                "The file is already present."
            } else {
                val id = Uuid.random().toString()
                val wait = BotWait(id, bot.toString(), chat.toString(), label, kind, target,
                    args.actionText("follow_up", 4000), System.currentTimeMillis() + hours * 3_600_000L, baseline, workspace)
                schedule(wait)
                "Waiting for $label. Wait ID: $id."
            }
        },
        botActionTool("list_waits", "List active waits in this conversation.") {
            decode(store.data.first()[waitsKey]).filter { it.bot == bot.toString() && it.chat == chat.toString() }
                .joinToString("\n") { "${it.id}: ${it.label} (expires ${java.time.Instant.ofEpochMilli(it.expiresAt)})" }
                .ifEmpty { "No active waits." }
        },
        botActionTool("cancel_wait", "Cancel a wait from this conversation.",
            mapOf("id" to "Wait ID"), listOf("id"), approval = true) { args ->
            val id = args.actionText("id", 36)
            var removed = false
            edit { waits ->
                waits.filterNot {
                    (it.id == id && it.bot == bot.toString() && it.chat == chat.toString() &&
                        it.timedOut == null).also { matches -> removed = removed || matches }
                }
            }
            if (removed) {
                work.cancelUniqueWork(id)
                "Wait cancelled."
            } else "No pending wait with that ID."
        },
    )

    private suspend fun schedule(wait: BotWait) = withContext(Dispatchers.IO + NonCancellable) {
        val request = PeriodicWorkRequestBuilder<BotWaitWorker>(15, TimeUnit.MINUTES)
            .setInitialDelay(15, TimeUnit.MINUTES)
            .setInputData(workDataOf("waitId" to wait.id))
            .build()
        try {
            // Commit the schedule first so a process kill cannot leave an unscheduled wait.
            // A worker whose record was never written will cancel itself on its first run.
            work.enqueueUniquePeriodicWork(wait.id, ExistingPeriodicWorkPolicy.KEEP, request).result.get()
            edit { waits ->
                check(waits.size < 50 && waits.count { it.bot == wait.bot } < 10) { "Too many active waits." }
                waits + wait
            }
        } catch (e: Exception) {
            work.cancelUniqueWork(wait.id)
            if (e is java.util.concurrent.ExecutionException) throw IOException("Could not schedule the wait", e)
            throw e
        }
    }

    companion object {
        val writeTools = setOf("wait_until", "cancel_wait")
        private const val MAX_BYTES = 2L * 1024 * 1024
        private val client = OkHttpClient.Builder()
            .dns(GuardedDns())
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .followSslRedirects(false)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()

        suspend fun fingerprint(target: String): String = withContext(Dispatchers.IO) {
            val url = target.toHttpUrlOrNull()
            require(url != null && !hostIsBlockedLiteral(url.host) && url.username.isEmpty() &&
                url.password.isEmpty()) { "Provide a public HTTP or HTTPS URL without credentials." }
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("Page check failed")
                val source = response.body?.source() ?: throw IOException("Empty response")
                if (source.request(MAX_BYTES + 1)) throw IOException("Page exceeds 2 MB")
                MessageDigest.getInstance("SHA-256").digest(source.readByteArray())
                    .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            }
        }
    }
}

class BotWaitWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params), KoinComponent {
    private val chatService: ChatService by inject()

    override suspend fun doWork(): Result {
        val id = inputData.getString("waitId") ?: return Result.failure()
        val waits = BotWaits(applicationContext)
        return try {
            val wait = waits.get(id) ?: return finish(id)
            val bot = Uuid.parse(wait.bot)
            val chat = Uuid.parse(wait.chat)
            if (!chatService.hasBotActionConversation(bot, chat)) {
                waits.remove(id)
                return finish(id)
            }
            if (wait.timedOut == null) {
                val expired = System.currentTimeMillis() >= wait.expiresAt
                val matched = !expired && when (wait.kind) {
                    "url_changed" -> BotWaits.fingerprint(wait.target) != wait.baseline
                    "file_exists" -> wait.workspace?.takeIf { it == chatService.botWaitWorkspace(bot) }
                        ?.let { chatService.botWaitFileExists(it, wait.target) } == true
                    else -> false
                }
                if (!expired && !matched) return Result.success()
                waits.latch(id, expired)
            }
            val event = waits.get(id) ?: return finish(id)
            val timedOut = event.timedOut == true
            val notice = applicationContext.getString(
                if (timedOut) R.string.bot_wait_expired else R.string.bot_wait_done, event.label,
            )
            val eventId = Uuid.parse(id)
            if (!event.notified) {
                chatService.notifyBotWait(chat, eventId, notice)
                waits.markNotified(id)
            }
            val followUp = event.followUp.ifBlank { applicationContext.getString(R.string.bot_wait_continue) }
            if (chatService.deliverBotWait(bot, chat, eventId, notice, followUp.takeUnless { timedOut })) {
                waits.remove(id)
                finish(id)
            } else {
                Result.success()
            }
        } catch (_: IOException) {
            Result.success()
        } catch (_: IllegalArgumentException) {
            waits.remove(id)
            finish(id)
        }
    }

    private fun finish(id: String): Result {
        WorkManager.getInstance(applicationContext).cancelUniqueWork(id)
        return Result.success()
    }
}
