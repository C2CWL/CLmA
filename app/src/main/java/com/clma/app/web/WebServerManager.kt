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
private const val HOST_ALL_INTERFACES = "0.0.0.0"
private const val HOST_LOOPBACK = "127.0.0.1"

data class WebServerState(
    val isRunning: Boolean = false,
    val isLoading: Boolean = false,
    val port: Int = 8080,
    val serviceName: String = DEFAULT_SERVICE_NAME,
    val localhostOnly: Boolean = true,
    val authenticationRequired: Boolean = false,
    val hostname: String? = null,
    val address: String? = null,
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
    private val nsdRegistrar = NsdServiceRegistrar(context)

    private val _state = MutableStateFlow(WebServerState())
    val state: StateFlow<WebServerState> = _state.asStateFlow()

    private var nextStartId = 0L

    fun start(
        port: Int = 8080,
        serviceName: String = DEFAULT_SERVICE_NAME,
        localhostOnly: Boolean = true
    ) {
        if (server != null) {
            Log.w(TAG, "Server already running")
            return
        }

        // Assigned synchronously (before the async body below runs) so a caller that reads
        // state.value.startId right before calling start() gets a baseline that's guaranteed
        // to differ from every state this attempt writes, regardless of coroutine scheduling.
        val startId = ++nextStartId

        appScope.launch {
            // 仅本机模式绑定回环地址
            val host = if (localhostOnly) HOST_LOOPBACK else HOST_ALL_INTERFACES
            val baseState = WebServerState(
                port = port,
                serviceName = serviceName,
                localhostOnly = localhostOnly,
                startId = startId
            )
            try {
                _state.value = _state.value.copy(isLoading = true, startId = startId)
                val settings = settingsStore.settingsFlowRaw.first()
                val authenticationRequired = requiresWebAuthentication(localhostOnly, settings.webServerJwtEnabled)
                if (authenticationRequired && settings.webServerAccessPassword.isBlank()) {
                    _state.value = baseState.copy(error = context.getString(R.string.web_server_auth_password_required))
                    return@launch
                }
                Log.i(TAG, "Starting web server on $host:$port")
                if (!isPortAvailable(port)) {
                    Log.w(TAG, "Port $port is already in use")
                    _state.value = baseState.copy(error = "Port $port is already in use")
                    return@launch
                }
                server = startWebServer(port = port, host = host) {
                    configureWebApi(
                        context, chatService, conversationRepo, folderRepo, settingsStore, filesManager,
                        authenticationRequired = authenticationRequired,
                    )
                }.start(wait = false)

                _state.value = baseState.copy(isRunning = true, authenticationRequired = authenticationRequired)
                // 仅局域网模式注册 mDNS
                if (!localhostOnly) {
                    runCatching {
                        nsdRegistrar.register(
                            port = port,
                            serviceName = serviceName,
                            onRegistered = { info ->
                                _state.value = _state.value.copy(
                                    serviceName = info.serviceName,
                                    hostname = info.hostname,
                                    address = info.address.hostAddress
                                )
                            }
                        )
                    }.onFailure {
                        Log.w(TAG, "NSD register failed", it)
                    }
                }
                Log.i(TAG, "Web server started successfully on $host:$port")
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
            _state.value.copy(isRunning = false, isLoading = true, hostname = null, address = null, error = null)
        appScope.launch {
            try {
                Log.i(TAG, "Stopping web server")
                server?.stop(1000, 2000)
                server = null
                runCatching {
                    nsdRegistrar.unregister()
                }.onFailure {
                    Log.w(TAG, "NSD unregister failed", it)
                }
                _state.value = _state.value.copy(isLoading = false)
                Log.i(TAG, "Web server stopped")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to stop web server", e)
                _state.value = _state.value.copy(isLoading = false, error = e.message)
            }
        }
    }

    fun restart(
        port: Int = _state.value.port,
        serviceName: String = _state.value.serviceName,
        localhostOnly: Boolean = _state.value.localhostOnly
    ) {
        stop()
        start(port, serviceName, localhostOnly)
    }

    private fun isPortAvailable(port: Int): Boolean {
        return try {
            ServerSocket(port).use { true }
        } catch (e: Exception) {
            false
        }
    }
}
