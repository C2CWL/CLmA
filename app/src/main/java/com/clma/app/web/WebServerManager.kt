package com.clma.app.web

import android.content.Context
import android.util.Log
import com.clma.app.AppScope
import com.clma.app.R
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.files.FilesManager
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.data.repository.FolderRepository
import com.clma.app.service.ChatService
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.InetAddress
import java.net.ServerSocket

private const val TAG = "WebServerManager"

data class WebServerState(
    val isRunning: Boolean = false,
    val isLoading: Boolean = false,
    val port: Int = 8080,
    val error: String? = null,
    // Identifies which start() attempt produced this state. StateFlow only keeps the
    // latest value, so a collector sharing a dispatcher with the writer can miss an
    // intermediate emission entirely (see WebServerService.shouldStopOnError); comparing
    // this id against the one seen at subscribe time still detects a genuinely new
    // attempt even when that happens.
    val startId: Long = 0,
)

/** Starts and stops the embedded loopback web server and publishes its state. */
class WebServerManager(
    private val context: Context,
    private val appScope: AppScope,
    private val chatService: ChatService,
    private val conversationRepo: ConversationRepository,
    private val folderRepo: FolderRepository,
    private val settingsStore: SettingsStore,
    private val filesManager: FilesManager,
) {
    private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    private val _state = MutableStateFlow(WebServerState())
    val state: StateFlow<WebServerState> = _state.asStateFlow()

    private var startAttempts = 0L

    fun start(port: Int = 8080) {
        if (server != null) {
            Log.w(TAG, "Server already running")
            return
        }

        // Bumped synchronously so that a caller reading state.value.startId just before start()
        // always sees a baseline different from anything this attempt will publish.
        val attempt = ++startAttempts

        appScope.launch {
            fun publish(state: WebServerState) {
                _state.value = state
            }
            val idle = WebServerState(port = port, startId = attempt)
            try {
                _state.update { it.copy(isLoading = true, startId = attempt) }

                val password = settingsStore.settingsFlowRaw.first().webServerAccessPassword
                if (password.isBlank()) {
                    publish(idle.copy(error = context.getString(R.string.web_server_auth_password_required)))
                    return@launch
                }

                Log.i(TAG, "Starting web server on 127.0.0.1:$port")
                if (!loopbackPortFree(port)) {
                    Log.w(TAG, "Port $port is already in use")
                    publish(idle.copy(error = "Port $port is already in use"))
                    return@launch
                }

                server = startWebServer(port = port) {
                    configureWebApi(
                        context, chatService, conversationRepo, folderRepo, settingsStore, filesManager,
                        port = port,
                    )
                }.also { it.start(wait = false) }

                publish(idle.copy(isRunning = true))
                Log.i(TAG, "Web server started successfully on 127.0.0.1:$port")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start web server", e)
                publish(idle.copy(error = e.message))
            }
        }
    }

    fun reportError(message: String) {
        _state.update { it.copy(isRunning = false, isLoading = false, error = message) }
    }

    fun stop() {
        _state.update { it.copy(isRunning = false, isLoading = true, error = null) }
        appScope.launch {
            try {
                Log.i(TAG, "Stopping web server")
                server?.stop(1000, 2000)
                server = null
                _state.update { it.copy(isLoading = false) }
                Log.i(TAG, "Web server stopped")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to stop web server", e)
                _state.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }

    private fun loopbackPortFree(port: Int): Boolean =
        try {
            ServerSocket(port, 1, InetAddress.getByName("127.0.0.1")).close()
            true
        } catch (_: Exception) {
            false
        }
}
