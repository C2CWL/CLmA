package com.clma.app.web

import android.content.Context
import android.util.Log
import com.clma.app.R
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.clma.app.AppScope
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.files.FilesManager
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.data.repository.FolderRepository
import com.clma.app.service.ChatService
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
    val startId: Long = 0
)

class WebServerManager(
    private val context: Context,
    private val appScope: AppScope,
    private val chatService: ChatService,
    private val conversationRepo: ConversationRepository,
    private val folderRepo: FolderRepository,
    private val settingsStore: SettingsStore,
    private val filesManager: FilesManager
) {
    private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    private val _state = MutableStateFlow(WebServerState())
    val state: StateFlow<WebServerState> = _state.asStateFlow()

    private var nextStartId = 0L

    fun start(port: Int = 8080) {
        if (server != null) {
            Log.w(TAG, "Server already running")
            return
        }

        // Assigned synchronously (before the async body below runs) so a caller that reads
        // state.value.startId right before calling start() gets a baseline that's guaranteed
        // to differ from every state this attempt writes, regardless of coroutine scheduling.
        val startId = ++nextStartId

        appScope.launch {
            val baseState = WebServerState(
                port = port,
                startId = startId
            )
            try {
                _state.value = _state.value.copy(isLoading = true, startId = startId)
                val settings = settingsStore.settingsFlowRaw.first()
                if (settings.webServerAccessPassword.isBlank()) {
                    _state.value = baseState.copy(error = context.getString(R.string.web_server_auth_password_required))
                    return@launch
                }
                Log.i(TAG, "Starting web server on 127.0.0.1:$port")
                if (!isPortAvailable(port)) {
                    Log.w(TAG, "Port $port is already in use")
                    _state.value = baseState.copy(error = "Port $port is already in use")
                    return@launch
                }
                server = startWebServer(port = port) {
                    configureWebApi(
                        context, chatService, conversationRepo, folderRepo, settingsStore, filesManager,
                        port = port,
                    )
                }.start(wait = false)

                _state.value = baseState.copy(isRunning = true)
                Log.i(TAG, "Web server started successfully on 127.0.0.1:$port")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start web server", e)
                _state.value = baseState.copy(error = e.message)
            }
        }
    }

    fun reportError(message: String) {
        _state.value = _state.value.copy(isRunning = false, isLoading = false, error = message)
    }

    fun stop() {
        _state.value =
            _state.value.copy(isRunning = false, isLoading = true, error = null)
        appScope.launch {
            try {
                Log.i(TAG, "Stopping web server")
                server?.stop(1000, 2000)
                server = null
                _state.value = _state.value.copy(isLoading = false)
                Log.i(TAG, "Web server stopped")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to stop web server", e)
                _state.value = _state.value.copy(isLoading = false, error = e.message)
            }
        }
    }

    private fun isPortAvailable(port: Int): Boolean {
        return try {
            ServerSocket(port, 1, java.net.InetAddress.getByName("127.0.0.1")).use { true }
        } catch (e: Exception) {
            false
        }
    }
}
