package com.clma.app

import com.clma.app.diagnostics.FunctionalDiagnostics
import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.util.Log
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import com.clma.app.ui.applyRefreshRatePolicy
import com.clma.app.powersave.LocalPowerSaving
import com.clma.app.powersave.PowerSaving
import com.clma.app.ui.motion.Motion
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.core.net.toUri
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import coil3.BitmapImage
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.network.cachecontrol.CacheControlCacheStrategy
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import com.dokar.sonner.Toaster
import com.dokar.sonner.rememberToasterState
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowLeft01
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.datastore.Settings
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.isBot
import com.clma.app.data.datastore.DEFAULT_CODEX_PROVIDER_ID
import com.clma.app.data.datastore.DEFAULT_GEMINI_OAUTH_PROVIDER_ID
import com.clma.app.data.db.DatabaseMigrationTracker
import com.clma.app.data.db.MigrationState
import com.clma.app.data.event.AppEvent
import com.clma.app.data.event.AppEventBus
import com.clma.app.ui.activity.SafeModeActivity
import com.clma.app.ui.components.ui.TTSController
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.utils.FreshLaunchChatCredit
import com.clma.app.utils.ChatEntryAccess
import com.clma.app.utils.checkChatEntryAccess
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.context.LocalASRState
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.context.LocalSharedTransitionScope
import com.clma.app.ui.context.LocalTTSState
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.context.Navigator
import com.clma.app.ui.hooks.readBooleanPreference
import com.clma.app.ui.hooks.readStringPreference
import com.clma.app.ui.hooks.writeBooleanPreference
import com.clma.app.ui.hooks.rememberSharedPreferenceBoolean
import com.clma.app.ui.hooks.rememberCustomTtsState
import com.clma.app.ui.hooks.rememberCustomAsrState
import com.clma.app.ui.hooks.rememberCurrentColorMode
import com.clma.app.ui.pages.assistant.AssistantPage
import com.clma.app.ui.pages.assistant.detail.AssistantBasicPage
import com.clma.app.ui.pages.assistant.detail.AssistantDetailPage
import com.clma.app.ui.pages.assistant.detail.AssistantExtensionsPage
import com.clma.app.ui.pages.assistant.detail.AssistantLocalToolPage
import com.clma.app.ui.pages.assistant.detail.AssistantSshPage
import com.clma.app.ui.pages.assistant.detail.AssistantMcpPage
import com.clma.app.ui.pages.assistant.detail.AssistantMemoryPage
import com.clma.app.ui.pages.assistant.detail.AssistantPromptPage
import com.clma.app.ui.pages.assistant.detail.AssistantRequestPage
import com.clma.app.ui.pages.backup.BackupPage
import com.clma.app.ui.pages.chat.ChatPage
import com.clma.app.ui.pages.chat.ChatWallpaperFrameCache
import com.clma.app.ui.pages.chat.LocalChatWallpaperFrameCache
import com.clma.app.ui.pages.debug.DebugPage
import com.clma.app.ui.pages.developer.DeveloperPage
import com.clma.app.ui.pages.extensions.PromptPage
import com.clma.app.ui.pages.extensions.QuickMessagesPage
import com.clma.app.ui.pages.extensions.skills.SkillDetailPage
import com.clma.app.ui.pages.extensions.skills.SkillsPage
import com.clma.app.ui.pages.gettingstarted.GETTING_STARTED_SEEN_KEY
import com.clma.app.ui.pages.gettingstarted.GettingStartedPage
import com.clma.app.ui.pages.gettingstarted.hasConfiguredModel
import com.clma.app.ui.pages.extensions.workspace.WorkspaceDetailPage
import com.clma.app.ui.pages.extensions.workspace.WorkspaceFileEditorPage
import com.clma.app.ui.pages.extensions.workspace.WorkspacePage
import com.clma.app.ui.pages.extensions.workspace.WorkspaceTerminalPage
import com.clma.workspace.WorkspaceStorageArea
import com.clma.app.ui.pages.favorite.FavoritePage
import com.clma.app.ui.pages.home.HomePage
import com.clma.app.ui.pages.home.HOME_AS_START_PAGE_PREF_KEY
import com.clma.app.ui.pages.history.HistoryPage
import com.clma.app.ui.pages.imggen.ImageGenPage
import com.clma.app.ui.pages.videogen.VideoGenPage
import com.clma.app.ui.pages.log.ContextOperationLogPage
import com.clma.app.ui.pages.log.LogPage
import com.clma.app.ui.pages.search.SearchPage
import com.clma.app.ui.pages.setting.SettingAboutPage
import com.clma.app.ui.pages.setting.SettingReleaseHistoryPage
import com.clma.app.ui.pages.setting.SettingAccessibilityPage
import com.clma.app.ui.pages.setting.SettingFloatingBallPage
import com.clma.app.ui.pages.setting.SettingNotificationsPage
import com.clma.app.ui.pages.setting.SettingPermissionsPage
import com.clma.app.ui.pages.setting.SettingPreferencesThemePage
import com.clma.app.ui.pages.setting.SettingPreferencesNotificationPage
import com.clma.app.ui.pages.setting.SettingPreferencesGeneralPage
import com.clma.app.ui.pages.setting.SettingPreferencesNetworkPage
import com.clma.app.ui.pages.setting.SettingPreferencesUIPage
import com.clma.app.ui.pages.setting.SettingColorModePage
import com.clma.app.ui.pages.setting.SettingFontsPage
import com.clma.app.ui.pages.setting.SettingChatLayoutPage
import com.clma.app.ui.pages.setting.SettingChatBubblePage
import com.clma.app.ui.pages.setting.SettingRuntimePage
import com.clma.app.ui.pages.setting.SettingsDetailSection
import com.clma.app.ui.pages.setting.SettingThemePage
import com.clma.app.ui.pages.setting.SettingFilesPage
import com.clma.app.ui.pages.setting.SettingMcpPage
import com.clma.app.ui.pages.setting.LegacyConnectorsRedirect
import com.clma.app.ui.pages.setting.SettingPluginsPage
import com.clma.app.ui.pages.setting.SettingModelPage
import com.clma.app.ui.pages.setting.SettingPage
import com.clma.app.ui.pages.setting.SettingsHubSectionId
import com.clma.app.ui.pages.setting.SettingProviderDetailPage
import com.clma.app.data.datastore.ProviderCategory
import com.clma.app.ui.pages.setting.SettingProviderPage
import com.clma.app.ui.pages.setting.SettingSearchDetailPage
import com.clma.app.ui.pages.setting.SettingSearchPage
import com.clma.app.ui.pages.setting.SettingsSearchPage
import com.clma.app.ui.pages.setting.SettingSpeechPage
import com.clma.app.ui.pages.setting.SettingSubAgentsPage
// P2-32 ssh hosts page
import com.clma.app.ui.pages.setting.SettingSshPage
import com.clma.app.ui.pages.setting.SettingSecretsPage
import com.clma.app.ui.theme.SettingsChrome
import com.clma.app.ui.pages.setting.SettingWebPage
import com.clma.app.ui.pages.share.handler.ShareHandlerPage
import com.clma.app.ui.pages.stats.StatsPage
import com.clma.app.ui.pages.translator.TranslatorPage
import com.clma.app.ui.pages.webview.WebViewPage
import com.clma.app.ui.theme.LocalDarkMode
import com.clma.app.ui.theme.RikkahubTheme
import com.clma.app.ui.theme.SplashStyle
import com.clma.app.ui.theme.StartupSplashGate
import com.clma.app.ui.theme.StartupSplashSession
import com.clma.app.ui.theme.installStartupMotion
import com.clma.app.ui.theme.readStartupCustomMs
import com.clma.app.ui.theme.readStartupMotion
import com.clma.app.ui.theme.readStartupPace
import com.clma.app.ui.theme.syncSplashTheme
import com.clma.app.ui.theme.launchSplashTheme
import com.clma.app.utils.CrashHandler
import com.clma.app.utils.openUsageAccessSettings
import com.clma.app.utils.resolveInitialChatLaunch
import com.clma.app.data.assistant.isInLibrary
import com.clma.app.data.assistant.isInActiveLibrary
import com.clma.app.data.assistant.AssistantScope
import com.clma.app.data.assistant.activeLibraryScope
import com.clma.app.data.assistant.withAssistantInLibrary
import com.clma.app.data.datastore.getCurrentAssistant
import com.clma.app.ui.context.initialRootStack
import com.clma.app.ui.context.libraryGuardedStack
import com.clma.app.ui.context.routeConversationId
import com.clma.app.ui.context.isStackResetTo
import com.clma.app.ui.context.reconcileClassicRootStack
import com.clma.app.ui.context.removeDuplicateSettingsSearch
import com.clma.app.ui.context.withoutDuplicateSettingsSearch
import com.clma.app.ui.context.resetStackTo
import okhttp3.OkHttpClient
import org.koin.android.ext.android.inject
import org.koin.compose.koinInject
import kotlin.uuid.Uuid

private const val TAG = "RouteActivity"
private const val CHAT_ROUTE_METADATA = "clma.classic.chat"

private data class ChatEntryCheck(
    val access: ChatEntryAccess,
    val wallpaperAssistantId: Uuid? = null,
)
private const val ACTION_TRANSLATE = "me.rerere.rikkahub.action.TRANSLATE"

class RouteActivity : FragmentActivity() {
    companion object {
        const val EXTRA_OPEN_CODEX_SETTINGS = "open_codex_settings"
        const val EXTRA_OPEN_GEMINI_SETTINGS = "open_gemini_settings"
        private val startupSplashSession = StartupSplashSession()
    }

    private val okHttpClient by inject<OkHttpClient>()
    private val settingsStore by inject<SettingsStore>()
    private val conversationRepo by inject<ConversationRepository>()
    private var navStack: MutableList<NavKey>? = null
    private val pendingIntents = ArrayDeque<Intent>()

    // Volume key listener registry — last registered handler wins
    internal val volumeKeyListeners = mutableListOf<(isVolumeUp: Boolean) -> Boolean>()

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val isVolumeUp = when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> true
                KeyEvent.KEYCODE_VOLUME_DOWN -> false
                else -> return super.dispatchKeyEvent(event)
            }
            if (volumeKeyListeners.lastOrNull()?.invoke(isVolumeUp) == true) return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Keep the system splash over the initial layout, never over an unbounded load.
        // installSplashScreen must still run before super.onCreate on every creation.
        val themeId = launchSplashTheme()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            if (themeId != SplashStyle.CLAUDE.styleRes) setTheme(themeId)
        }
        val splash = installSplashScreen()
        val animate = startupSplashSession.shouldAnimate(
            restoringActivity = savedInstanceState != null,
            fromHistory = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0,
            returningFromOverlay = com.clma.app.service.FloatingBallService.isShowing,
        )
        val startup = if (animate) {
            StartupSplashGate(SystemClock.uptimeMillis())
        } else null
        enableEdgeToEdge()
        disableNavigationBarContrast()
        super.onCreate(savedInstanceState)
        if (startup == null) {
            // Android may still create a starting window on a warm launch. Remove it
            // at the handoff without playing either the platform exit or our custom exit.
            splash.setOnExitAnimationListener { it.remove() }
        }
        FunctionalDiagnostics.event("activity.create", System.identityHashCode(this), if (savedInstanceState == null) 0 else 1)
        FunctionalDiagnostics.event("activity.startupMotion", System.identityHashCode(this), if (animate) 1L else 0L)
        if (CrashHandler.hasCrashed(this)) {
            startActivity(Intent(this, SafeModeActivity::class.java))
            finish()
            return
        }
        if (savedInstanceState == null) handleIntent(intent)
        // 前台时按「省电模式」决定刷新率：普通请求最高刷新率，省电请求最低标准刷新率；开关变化立刻生效。
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                PowerSaving.effective.collect { applyRefreshRatePolicy(this@RouteActivity, it) }
            }
        }
        setContent {
            RikkahubTheme() {
                @OptIn(coil3.annotation.ExperimentalCoilApi::class)
                setSingletonImageLoaderFactory { context ->
                    ImageLoader.Builder(context)
                        .crossfade(true)
                        .components {
                            add(OkHttpNetworkFetcherFactory(
                                callFactory = { okHttpClient },
                                cacheStrategy = { CacheControlCacheStrategy() },
                            ))
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                add(AnimatedImageDecoder.Factory())
                            } else {
                                add(GifDecoder.Factory())
                            }
                            add(SvgDecoder.Factory(scaleToDensity = true))
                        }
                        .build()
                }
                AppRoutes(startup)
            }
        }
        if (startup != null) {
            splash.installStartupMotion(
                this, themeId, readStartupMotion(), readStartupPace(), readStartupCustomMs(), startup,
            )
        }
    }

    private fun disableNavigationBarContrast() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
    }

    override fun onResume() {
        super.onResume()
        FunctionalDiagnostics.event("activity.resume", System.identityHashCode(this))
        applyRefreshRatePolicy(this, PowerSaving.isOn)
        com.clma.app.service.VirtualDisplayNotifications.refresh(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        val backStack = navStack ?: run {
            // Compose hasn't created the nav back stack yet; process once it's ready.
            pendingIntents.addLast(intent)
            return
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_CODEX_SETTINGS, false)) {
            val destination = Screen.SettingProviderDetail(DEFAULT_CODEX_PROVIDER_ID.toString())
            if (backStack.lastOrNull() != destination) backStack.add(destination)
            intent.removeExtra(EXTRA_OPEN_CODEX_SETTINGS)
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_GEMINI_SETTINGS, false)) {
            val destination = Screen.SettingProviderDetail(DEFAULT_GEMINI_OAUTH_PROVIDER_ID.toString())
            if (backStack.lastOrNull() != destination) backStack.add(destination)
            intent.removeExtra(EXTRA_OPEN_GEMINI_SETTINGS)
        }
        val conversationId = intent.getStringExtra("conversationId")
        val destination = when (intent.action) {
            com.clma.app.service.VirtualDisplayNotifications.ACTION_MANAGE -> {
                intent.action = null
                Screen.VirtualDisplays
            }
            ACTION_TRANSLATE -> Screen.Translator
            Intent.ACTION_SEND -> Screen.ShareHandler(
                text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty(),
                streamUri = intent.getStringExtra(Intent.EXTRA_STREAM),
            )
            Intent.ACTION_PROCESS_TEXT -> Screen.ShareHandler(
                text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString().orEmpty(),
            )
            else -> conversationId?.let { id ->
                // Library isolation: the target page depends on which library the stored
                // conversation belongs to, which needs the real settings and a DB read.
                // One-shot: keep it out of the Intent so a config change can't replay it.
                intent.removeExtra("conversationId")
                openConversationLink(backStack, id)
                return
            }
        }
        if (destination != null && backStack.lastOrNull() != destination) {
            backStack.add(destination)
        }
    }

    /**
     * Open a conversation link in the library of its stored assistant.
     */
    private fun openConversationLink(backStack: MutableList<NavKey>, conversationId: String) {
        lifecycleScope.launch {
            val id = runCatching { Uuid.parse(conversationId) }.getOrNull() ?: return@launch
            val owner = conversationRepo.getAssistantIdOfConversation(id)
            val settings = settingsStore.settingsFlow.first { !it.init }
            if (owner != null && !settings.isInLibrary(owner, bot = false)) return@launch
            val destination = Screen.Chat(conversationId)
            // Replaces the stack — the same semantics as the drawer's clearAndNavigate — instead
            // of stacking another chat: repeated taps used to pile up chat entries.
            if (!isStackResetTo(backStack, destination)) {
                resetStackTo(backStack, destination)
                if (readBooleanPreference(HOME_AS_START_PAGE_PREF_KEY, false)) {
                    backStack.add(0, Screen.Home)
                }
            }
        }
    }

    /** Drops conversation pages of the other library from the stack (see [libraryGuardedStack]). */
    private suspend fun guardStackLibrary(backStack: MutableList<NavKey>, settings: Settings, newChat: () -> Screen.Chat) {
        val before = backStack.toList()
        val owners = try {
            before.mapNotNull { it.routeConversationId() }.distinct().associateWith { id ->
                runCatching { Uuid.parse(id) }.getOrNull()?.let { conversationRepo.getAssistantIdOfConversation(it) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Keep the stack unchanged if ownership could not be verified.
            // The chat entry below will surface its own loading or retry state.
            Log.w(TAG, "Chat stack access check failed: ${e.javaClass.simpleName}")
            return
        }
        val guarded = libraryGuardedStack(before, settings, owners, newChat)
        // Only apply if the user has not navigated meanwhile.
        if (guarded !== before && backStack.toList() == before) {
            backStack.clear()
            backStack.addAll(guarded)
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Composable
    internal fun AppRoutes(startup: StartupSplashGate? = null) {
        val toastState = rememberToasterState()
        val settings by settingsStore.settingsFlow.collectAsStateWithLifecycle()
        val powerSaving by PowerSaving.effective.collectAsStateWithLifecycle()
        val colorMode = rememberCurrentColorMode()
        // Tell the system which splash to show on the next cold start (API 31+). Runs on start
        // and whenever the visual style / colour mode changes; skips the placeholder settings
        // emitted before the store has loaded.
        LaunchedEffect(settings.init, settings.themeId, settings.dynamicColor, colorMode) {
            if (!settings.init) {
                syncSplashTheme(SplashStyle.resolve(settings.themeId, settings.dynamicColor, colorMode))
            }
        }
        val tts = rememberCustomTtsState()
        val asr = rememberCustomAsrState()
        val eventBus = koinInject<AppEventBus>()
        LaunchedEffect(tts) {
            eventBus.events.collect { event ->
                when (event) {
                    is AppEvent.Speak -> tts.speak(event.text)
                    is AppEvent.OpenUsageAccessSettings -> this@RouteActivity.openUsageAccessSettings()
                    is AppEvent.ChatGenerationUpdate -> Unit // 本 fork 使用自有的前台服务通知，不经事件总线消费
                    is AppEvent.ChatGenerationEnded -> Unit // 本 fork 使用自有的前台服务通知，不经事件总线消费
                }
            }
        }
        val migrationState by DatabaseMigrationTracker.state.collectAsStateWithLifecycle()

        // Resolve once per composition (not on every recomposition) so a later mutation of the
        // Intent's extras can't flip which rememberNavBackStack() branch below gets called.
        val deepLinkConversationId = remember { intent?.getStringExtra("conversationId") }
        val initialChatLaunch = remember {
            resolveInitialChatLaunch(
                deepLinkConversationId = deepLinkConversationId,
                createNewOnStart = readBooleanPreference("create_new_conversation_on_start", true),
                lastConversationId = readStringPreference("lastConversationId", null),
                newId = { Uuid.random().toString() },
            )
        }

        val useHomeAsStartPage by rememberSharedPreferenceBoolean(HOME_AS_START_PAGE_PREF_KEY, false)
        val initialStack = remember {
            initialRootStack(
                chatIds = initialChatLaunch.chatIds,
                deepLinkConversationId = deepLinkConversationId,
                useHomeAsStartPage = useHomeAsStartPage,
                freshChatId = initialChatLaunch.freshChatId,
            )
        }
        // Version the saveable key so an upgrade does not decode removed navigator types.
        // This resets only the old Activity back stack, not conversations or other saved data.
        val backStack = key("classic-navigation-v2") {
            rememberNavBackStack(*initialStack.toTypedArray())
        }
        LaunchedEffect(settings.init, useHomeAsStartPage) {
            if (settings.init) return@LaunchedEffect
            reconcileClassicRootStack(backStack, useHomeAsStartPage) {
                val restoredId = readStringPreference("lastConversationId", null)
                    .takeUnless { readBooleanPreference("create_new_conversation_on_start", true) }
                if (restoredId != null) Screen.Chat(restoredId)
                else Screen.Chat(Uuid.random().toString()).markFreshEntry()
            }
            // Library isolation: a restored / linked conversation page of the other library
            // (e.g. the last Bot conversation restored into the classic chat) never shows.
            guardStackLibrary(backStack, settings) { Screen.Chat(Uuid.random().toString()).markFreshEntry() }
        }
        SideEffect {
            removeDuplicateSettingsSearch(backStack)
            navStack = backStack
            while (pendingIntents.isNotEmpty()) {
                handleIntent(pendingIntents.removeFirst())
            }
        }

        val topRoute = backStack.lastOrNull()
        // The splash belongs to the initial destination, not to every subsequent chat
        // created in this Activity. Scope the wallpaper frame to the active library.
        var startupChat by remember(startup) { mutableStateOf(if (startup != null) topRoute as? Screen.Chat else null) }
        val wallpaperFrames = remember(settings.activeLibraryScope()) { ChatWallpaperFrameCache<BitmapImage>() }
        LaunchedEffect(topRoute) {
            if (topRoute != startupChat) startupChat = null
        }
        LaunchedEffect(startup, topRoute, settings.init) {
            if (startup == null || settings.init || topRoute is Screen.Chat) return@LaunchedEffect
            withFrameNanos { }
            if (backStack.lastOrNull() == topRoute) startup.markReady()
        }

        // First-run guide. The stock app opens into an empty chat with no model, no tools and
        // no permissions — the usual "installed it, now what?" dead end. If the user has not
        // seen this guide and still has no usable model, push the checklist on top of the
        // initial chat so the very first screen a new install sees explains what to do.
        // Gated on `!settings.init` so we wait for the real settings, and on a single-entry
        // Chat stack so we never hijack a share / deep-link launch.
        val gettingStartedSeen = remember { readBooleanPreference(GETTING_STARTED_SEEN_KEY, false) }
        LaunchedEffect(settings.init) {
            if (!gettingStartedSeen && !settings.init && !settings.hasConfiguredModel() &&
                backStack.size == 1 &&
                (backStack.firstOrNull() is Screen.Chat ||
                    backStack.firstOrNull() == Screen.Home)
            ) {
                backStack.add(Screen.GettingStarted)
            }
        }

        SharedTransitionLayout {
            CompositionLocalProvider(
                LocalNavController provides Navigator(backStack),
                LocalSharedTransitionScope provides this,
                LocalSettings provides settings,
                LocalPowerSaving provides powerSaving,
                LocalChatWallpaperFrameCache provides wallpaperFrames,
                LocalToaster provides toastState,
                LocalTTSState provides tts,
                LocalASRState provides asr,
            ) {
                Toaster(
                    state = toastState,
                    darkTheme = LocalDarkMode.current,
                    richColors = true,
                    alignment = Alignment.TopCenter,
                    showCloseButton = true,
                )
                com.clma.app.ui.components.update.VersionChangelogPrompt(
                    eligible = !settings.init &&
                        (gettingStartedSeen || settings.hasConfiguredModel()) &&
                        backStack.size == 1 &&
                        (backStack.firstOrNull() is Screen.Chat ||
                            backStack.firstOrNull() == Screen.Home),
                )
                TTSController()
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .semantics { testTagsAsResourceId = true }
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    NavDisplay(
                        // The first rendered frame can already contain an older saved stack.
                        backStack = withoutDuplicateSettingsSearch(backStack),
                        entryDecorators = listOf(
                            rememberSaveableStateHolderNavEntryDecorator(),
                            rememberViewModelStoreNavEntryDecorator(),
                        ),
                        modifier = Modifier.fillMaxSize(),
                        onBack = { backStack.removeLastOrNull() },
                        // 轻滑 + 淡入，进出对称（对齐 Kelivo 节拍，不再缩到 0.7）。
                        transitionSpec = {
                            if (backStack.size == 1) {
                                fadeIn(Motion.enter(Motion.PAGE)) togetherWith fadeOut(Motion.exit(Motion.FAST))
                            } else {
                                pageForwardEnter() togetherWith pageForwardExit()
                            }
                        },
                        popTransitionSpec = {
                            pageBackEnter() togetherWith pageBackExit()
                        },
                        predictivePopTransitionSpec = {
                            pageBackEnter() togetherWith pageBackExit()
                        },
                        entryProvider = entryProvider {
                            entry<Screen.Chat>(
                                metadata = mapOf(CHAT_ROUTE_METADATA to true) + NavDisplay.transitionSpec {
                                    val fromChat = initialState.entries.lastOrNull()
                                        ?.metadata?.containsKey(CHAT_ROUTE_METADATA) == true
                                    // Do not fade both opaque pages toward the window color. Keep
                                    // the old chat behind the incoming fade for a true crossfade.
                                    fadeIn(Motion.enter(Motion.PAGE)) togetherWith
                                        if (fromChat) ExitTransition.KeepUntilTransitionsFinished
                                        else fadeOut(Motion.exit(Motion.FAST))
                                } + NavDisplay.popTransitionSpec {
                                    fadeIn(Motion.enter(Motion.PAGE)) togetherWith fadeOut(Motion.exit(Motion.FAST))
                                }
                            ) { key ->
                                val libraryScope = settings.activeLibraryScope()
                                val isTopChat = key == backStack.lastOrNull()
                                var startsFresh by remember(key) {
                                    mutableStateOf(isTopChat && key.claimFreshEntry())
                                }
                                LaunchedEffect(isTopChat) {
                                    // A new default chat below a cold deep link claims its ticket
                                    // when Back exposes it, not while the linked chat is on top.
                                    if (isTopChat && !startsFresh && key.claimFreshEntry()) startsFresh = true
                                }
                                var verifiedFreshScope by remember(key) { mutableStateOf<AssistantScope?>(null) }
                                var freshRevoked by remember(key) { mutableStateOf(false) }
                                val freshLaunch = startsFresh && !freshRevoked &&
                                    (verifiedFreshScope == null || verifiedFreshScope == libraryScope)
                                LaunchedEffect(startsFresh, settings.init, libraryScope) {
                                    if (startsFresh && !settings.init) {
                                        // The placeholder settings can have a different library
                                        // scope. Bind the credit only once real settings arrive.
                                        val previous = verifiedFreshScope
                                        if (previous == null) verifiedFreshScope = libraryScope
                                        else if (previous != libraryScope) freshRevoked = true
                                    }
                                }
                                var retry by remember(key) { mutableIntStateOf(0) }
                                val entryCheck by androidx.compose.runtime.key(key, libraryScope, freshLaunch) {
                                    produceState(
                                        ChatEntryCheck(if (freshLaunch) ChatEntryAccess.Allowed else ChatEntryAccess.Checking),
                                        retry,
                                    ) {
                                        // Only a locally generated route can present a fresh ticket.
                                        // A restored or reopened ID goes through normal ownership checks.
                                        if (freshLaunch) return@produceState
                                        value = ChatEntryCheck(ChatEntryAccess.Checking)
                                        var wallpaperAssistantId: Uuid? = null
                                        val access = checkChatEntryAccess(
                                            onError = { Log.w(TAG, "Chat entry access check failed: ${it.javaClass.simpleName}") },
                                        ) {
                                            coroutineScope {
                                                // Both reads can start under the splash. Never hydrate
                                                // or render the historic chat before its owner is verified.
                                                val ownerLookup = async {
                                                    conversationRepo.getAssistantIdOfConversation(Uuid.parse(key.id))
                                                }
                                                val ready = settingsStore.settingsFlow.first { !it.init }
                                                val owner = ownerLookup.await()
                                                val allowed = owner == null || ready.isInLibrary(owner, bot = false)
                                                if (allowed) {
                                                    wallpaperAssistantId = owner
                                                        ?: ready.withAssistantInLibrary(botMode = false).getCurrentAssistant().id
                                                }
                                                allowed
                                            }
                                        }
                                        value = ChatEntryCheck(access, wallpaperAssistantId.takeIf { access == ChatEntryAccess.Allowed })
                                    }
                                }
                                val onStartupReady: (() -> Unit)? = remember(startup, startupChat, backStack, key) {
                                    startup?.takeIf { key == startupChat }?.let { gate ->
                                        {
                                            if (backStack.lastOrNull() == key) {
                                                gate.markReady()
                                                startupChat = null
                                            }
                                        }
                                    }
                                }
                                if (entryCheck.access == ChatEntryAccess.Allowed) ChatPage(
                                    id = Uuid.parse(key.id),
                                    text = key.text,
                                    files = key.files.map { it.toUri() },
                                    nodeId = key.nodeId?.let { Uuid.parse(it) },
                                    messageId = key.messageId?.let { Uuid.parse(it) },
                                    isTemporary = key.isTemporary,
                                    onStartupReady = onStartupReady,
                                    freshLaunch = freshLaunch,
                                    entryWallpaperAssistantId = entryCheck.wallpaperAssistantId,
                                ) else {
                                    ChatEntryPlaceholder(
                                        access = entryCheck.access,
                                        onRetry = { retry++ },
                                        onHome = {
                                            if (backStack.lastOrNull() == key) resetStackTo(backStack, Screen.Home)
                                        },
                                        onBack = {
                                            if (backStack.lastOrNull() == key) {
                                                if (backStack.size > 1) backStack.removeLastOrNull()
                                                else resetStackTo(backStack, Screen.Home)
                                            }
                                        },
                                    )
                                }
                            }

                            entry<Screen.ShareHandler> { key ->
                                ShareHandlerPage(
                                    text = key.text,
                                    image = key.streamUri
                                )
                            }

                            entry<Screen.History> {
                                SettingsChrome {
                                    HistoryPage()
                                }
                            }

                            entry<Screen.Favorite> {
                                SettingsChrome {
                                    FavoritePage()
                                }
                            }

                            entry<Screen.Home> {
                                SettingsChrome {
                                    HomePage()
                                }
                            }

                            entry<Screen.Assistant> {
                                SettingsChrome {
                                    AssistantPage()
                                }
                            }

                            entry<Screen.AssistantDetail> { key ->
                                SettingsChrome {
                                    if (!settings.init && settings.isInActiveLibrary(Uuid.parse(key.id))) {
                                        AssistantDetailPage(key.id)
                                    }
                                }
                            }

                            entry<Screen.AssistantBasic> { key ->
                                SettingsChrome {
                                    if (!settings.init && settings.isInActiveLibrary(Uuid.parse(key.id))) {
                                        AssistantBasicPage(key.id)
                                    }
                                }
                            }

                            entry<Screen.AssistantPrompt> { key ->
                                SettingsChrome {
                                    if (!settings.init && settings.isInActiveLibrary(Uuid.parse(key.id))) {
                                        AssistantPromptPage(key.id)
                                    }
                                }
                            }

                            entry<Screen.AssistantMemory> { key ->
                                SettingsChrome {
                                    if (!settings.init && settings.isInActiveLibrary(Uuid.parse(key.id))) {
                                        AssistantMemoryPage(key.id)
                                    }
                                }
                            }

                            entry<Screen.AssistantRequest> { key ->
                                SettingsChrome {
                                    if (!settings.init && settings.isInActiveLibrary(Uuid.parse(key.id))) {
                                        AssistantRequestPage(key.id)
                                    }
                                }
                            }

                            entry<Screen.AssistantMcp> { key ->
                                SettingsChrome {
                                    if (!settings.init && settings.isInActiveLibrary(Uuid.parse(key.id))) {
                                        AssistantMcpPage(key.id)
                                    }
                                }
                            }

                            entry<Screen.AssistantLocalTool> { key ->
                                SettingsChrome {
                                    if (!settings.init && settings.isInActiveLibrary(Uuid.parse(key.id))) {
                                        AssistantLocalToolPage(key.id)
                                    }
                                }
                            }

                            entry<Screen.AssistantSsh> { key ->
                                SettingsChrome {
                                    if (!settings.init && settings.isInActiveLibrary(Uuid.parse(key.id))) {
                                        AssistantSshPage(key.id)
                                    }
                                }
                            }

                            entry<Screen.AssistantInjections> { key ->
                                SettingsChrome {
                                    if (!settings.init && settings.isInActiveLibrary(Uuid.parse(key.id))) {
                                        AssistantExtensionsPage(key.id)
                                    }
                                }
                            }

                            entry<Screen.Translator> {
                                SettingsChrome {
                                    TranslatorPage()
                                }
                            }

                            entry<Screen.Setting> {
                                SettingsChrome {
                                    SettingPage()
                                }
                            }

                            entry<Screen.SettingsCategory> { key ->
                                SettingsChrome {
                                    SettingPage(sectionId = key.sectionId)
                                }
                            }

                            entry<Screen.SettingsSearch> {
                                SettingsChrome {
                                    SettingsSearchPage()
                                }
                            }

                            entry<Screen.Backup> { key ->
                                SettingsChrome {
                                    BackupPage(initialTab = key.initialTab)
                                }
                            }

                            entry<Screen.ImageGen> {
                                SettingsChrome {
                                    ImageGenPage()
                                }
                            }

                            entry<Screen.VideoGen> {
                                SettingsChrome {
                                    VideoGenPage()
                                }
                            }

                            entry<Screen.WebView> { key ->
                                WebViewPage(key.url, key.contentId)
                            }

                            entry<Screen.SettingTheme> {
                                SettingsChrome {
                                    SettingThemePage()
                                }
                            }

                            entry<Screen.SettingPreferencesTheme> {
                                SettingsChrome {
                                    SettingPreferencesThemePage()
                                }
                            }

                            entry<Screen.SettingPreferencesNotification> {
                                SettingsChrome {
                                    SettingPreferencesNotificationPage()
                                }
                            }

                            entry<Screen.SettingPreferencesGeneral> {
                                SettingsChrome {
                                    SettingPreferencesGeneralPage()
                                }
                            }

                            entry<Screen.SettingPreferencesUI> {
                                SettingsChrome {
                                    SettingPreferencesUIPage()
                                }
                            }

                            entry<Screen.SettingColorMode> {
                                SettingsChrome {
                                    SettingColorModePage()
                                }
                            }

                            entry<Screen.SettingFonts> {
                                SettingsChrome {
                                    SettingFontsPage()
                                }
                            }

                            entry<Screen.SettingChatLayout> {
                                SettingsChrome {
                                    SettingChatLayoutPage()
                                }
                            }

                            entry<Screen.SettingChatBubble> {
                                SettingsChrome {
                                    SettingChatBubblePage()
                                }
                            }

                            entry<Screen.SettingsDetail> { key ->
                                SettingsChrome {
                                    when (key.section.parent) {
                                        Screen.SettingPreferencesTheme -> SettingPreferencesThemePage(section = key.section)
                                        Screen.SettingChatLayout -> SettingChatLayoutPage(section = key.section)
                                        Screen.SettingPreferencesUI -> SettingPreferencesUIPage(section = key.section)
                                        Screen.SettingPreferencesGeneral -> SettingPreferencesGeneralPage(section = key.section)
                                        Screen.SettingRuntime -> SettingRuntimePage(section = key.section)
                                        else -> error("Unknown settings section: ${key.section}")
                                    }
                                }
                            }
                            entry<Screen.SettingRuntime> {
                                SettingsChrome {
                                    SettingRuntimePage()
                                }
                            }

                            entry<Screen.SettingPreferencesNetwork> {
                                SettingsChrome {
                                    SettingPreferencesNetworkPage()
                                }
                            }

                            entry<Screen.SettingProvider> {
                                SettingsChrome {
                                    SettingProviderPage()
                                }
                            }

                            entry<Screen.SettingProviderGroup> { key ->
                                SettingsChrome {
                                    SettingProviderPage(
                                        category = ProviderCategory.entries.firstOrNull { it.name == key.category },
                                    )
                                }
                            }

                            entry<Screen.SettingProviderDetail> { key ->
                                SettingsChrome {
                                    val id = Uuid.parse(key.providerId)
                                    SettingProviderDetailPage(id = id)
                                }
                            }

                            entry<Screen.SettingModels> { key ->
                                SettingsChrome {
                                    SettingModelPage(initialTab = key.initialTab)
                                }
                            }

                            entry<Screen.SettingAbout> {
                                SettingsChrome {
                                    SettingAboutPage()
                                }
                            }

                            entry<Screen.SettingReleaseHistory> { SettingReleaseHistoryPage() }

                            entry<Screen.SettingSearch> {
                                SettingsChrome {
                                    SettingSearchPage()
                                }
                            }

                            entry<Screen.SettingSearchDetail> { key ->
                                SettingsChrome {
                                    val id = Uuid.parse(key.serviceId)
                                    SettingSearchDetailPage(id)
                                }
                            }

                            entry<Screen.SettingSpeech> { key ->
                                SettingsChrome {
                                    SettingSpeechPage(initialTab = key.initialTab)
                                }
                            }

                            entry<Screen.SettingMcp> {
                                SettingsChrome {
                                    SettingMcpPage()
                                }
                            }

                            entry<Screen.SettingPlugins> {
                                SettingsChrome {
                                    SettingPluginsPage()
                                }
                            }

                            entry<Screen.SettingSubAgents> {
                                SettingsChrome {
                                    SettingSubAgentsPage()
                                }
                            }

                            entry<Screen.SettingSsh> {
                                SettingsChrome {
                                    SettingSshPage()
                                }
                            }

                            entry<Screen.SettingSecrets> {
                                SettingsChrome {
                                    SettingSecretsPage()
                                }
                            }

                            entry<Screen.SettingConnectors> {
                                SettingsChrome {
                                    // Saved back stacks may still contain the retired connector route.
                                    LegacyConnectorsRedirect()
                                }
                            }

                            entry<Screen.SettingFiles> {
                                SettingsChrome {
                                    SettingFilesPage()
                                }
                            }

                            entry<Screen.SettingWeb> {
                                SettingsChrome {
                                    SettingWebPage()
                                }
                            }

                            entry<Screen.SettingWorkflows> {
                                SettingsChrome {
                                    com.clma.app.workflow.ui.WorkflowsScreen()
                                }
                            }

                            entry<Screen.WorkflowDetail> { key ->
                                SettingsChrome {
                                    com.clma.app.workflow.ui.WorkflowDetailScreen(workflowId = key.id)
                                }
                            }

                            entry<Screen.SettingScheduledJobs> {
                                SettingsChrome {
                                    com.clma.app.ui.pages.setting.scheduledjobs.ScheduledJobsScreen()
                                }
                            }

                            entry<Screen.SettingBrowser> {
                                SettingsChrome {
                                    com.clma.app.ui.pages.setting.browser.SettingBrowserPage()
                                }
                            }

                            entry<Screen.SettingTermux> {
                                SettingsChrome {
                                    com.clma.app.ui.pages.setting.termux.SettingTermuxPage()
                                }
                            }

                            entry<Screen.VirtualDisplays> {
                                SettingsChrome {
                                    com.clma.app.ui.pages.setting.shizuku.VirtualDisplaysPage()
                                }
                            }

                            entry<Screen.SettingShizuku> {
                                SettingsChrome {
                                    com.clma.app.ui.pages.setting.shizuku.SettingShizukuPage()
                                }
                            }

                            entry<Screen.ScheduledJobDetail> { key ->
                                SettingsChrome {
                                    com.clma.app.ui.pages.setting.scheduledjobs.ScheduledJobDetailScreen(jobId = key.id)
                                }
                            }

                            entry<Screen.SettingDoctor> {
                                SettingsChrome {
                                    com.clma.app.ui.pages.setting.doctor.DoctorScreen()
                                }
                            }

                            entry<Screen.GettingStarted> {
                                GettingStartedPage()
                            }

                            entry<Screen.SettingToolApprovals> {
                                SettingsChrome {
                                    com.clma.app.ui.pages.setting.SettingToolApprovalsPage()
                                }
                            }

                            entry<Screen.SettingAccessibility> {
                                SettingsChrome {
                                    SettingAccessibilityPage()
                                }
                            }

                            entry<Screen.SettingFloatingBall> {
                                SettingsChrome {
                                    SettingFloatingBallPage()
                                }
                            }

                            entry<Screen.SettingNotifications> {
                                SettingsChrome {
                                    SettingNotificationsPage()
                                }
                            }

                            entry<Screen.SettingPermissions> {
                                SettingsChrome {
                                    SettingPermissionsPage()
                                }
                            }

                            entry<Screen.Developer> {
                                SettingsChrome {
                                    DeveloperPage()
                                }
                            }

                            entry<Screen.Debug> {
                                SettingsChrome {
                                    DebugPage()
                                }
                            }

                            entry<Screen.Log> {
                                SettingsChrome {
                                    LogPage()
                                }
                            }

                            entry<Screen.ContextOperationLog> {
                                SettingsChrome {
                                    ContextOperationLogPage()
                                }
                            }

                            entry<Screen.QuickMessages> {
                                SettingsChrome {
                                    QuickMessagesPage()
                                }
                            }

                            entry<Screen.Prompts> { key ->
                                SettingsChrome {
                                    PromptPage(initialTab = key.initialTab)
                                }
                            }

                            entry<Screen.Skills> {
                                SettingsChrome {
                                    SkillsPage()
                                }
                            }

                            entry<Screen.Workspaces> {
                                SettingsChrome {
                                    WorkspacePage()
                                }
                            }

                            entry<Screen.WorkspaceDetail> { key ->
                                SettingsChrome {
                                    WorkspaceDetailPage(key.id)
                                }
                            }

                            entry<Screen.WorkspaceTerminal> { key ->
                                SettingsChrome {
                                    WorkspaceTerminalPage(key.id)
                                }
                            }

                            entry<Screen.WorkspaceFileEditor> { key ->
                                SettingsChrome {
                                    WorkspaceFileEditorPage(
                                        id = key.id,
                                        area = WorkspaceStorageArea.valueOf(key.area),
                                        path = key.path,
                                    )
                                }
                            }

                            entry<Screen.SkillDetail> { key ->
                                SettingsChrome {
                                    SkillDetailPage(skillName = key.skillName)
                                }
                            }

                            entry<Screen.MessageSearch> {
                                SettingsChrome {
                                    SearchPage()
                                }
                            }

                            entry<Screen.Stats> {
                                SettingsChrome {
                                    StatsPage()
                                }
                            }

                        }
                    )
                    if (BuildConfig.DEBUG) {
                        Text(
                            text = "[开发模式]",
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                        )
                    }
                    AnimatedVisibility(
                        visible = migrationState is MigrationState.Migrating,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val state = migrationState as? MigrationState.Migrating
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    text = stringResource(R.string.db_migrating),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                if (state != null) {
                                    Text(
                                        text = "v${state.from} → v${state.to}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatEntryPlaceholder(
    access: ChatEntryAccess,
    onRetry: () -> Unit,
    onHome: () -> Unit,
    onBack: () -> Unit,
) {
    if (access == ChatEntryAccess.Checking) {
        // The normal themed window is already drawn by AppRoutes. Keep navigation
        // available without a second loading animation or showing unverified chat data.
        Box(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 12.dp)) {
            FilledTonalIconButton(onClick = onBack) {
                Icon(HugeIcons.ArrowLeft01, contentDescription = stringResource(R.string.back))
            }
        }
        return
    }

    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                stringResource(when (access) {
                    ChatEntryAccess.Unavailable -> R.string.chat_entry_unavailable
                    else -> R.string.chat_entry_retryable
                }),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (access == ChatEntryAccess.Retryable) {
                DialogPrimaryButton(onClick = onRetry) { Text(stringResource(R.string.chat_entry_retry)) }
            }
            if (access == ChatEntryAccess.Unavailable || access == ChatEntryAccess.Retryable) {
                DialogSecondaryButton(onClick = onHome) { Text(stringResource(R.string.chat_entry_home)) }
            }
        }
    }
}

sealed interface Screen : NavKey {
    @Serializable
    data class Chat(
        val id: String,
        val text: String? = null,
        val files: List<String> = emptyList(),
        val nodeId: String? = null,
        val isTemporary: Boolean = false,
        val messageId: String? = null,
    ) : Screen {
        // Never restored from the saved back stack, copied by data-class copy(), or
        // accepted from an Intent. Only our newly generated routes receive a ticket.
        @Transient
        private var freshEntryCredit: FreshLaunchChatCredit? = null

        internal fun markFreshEntry(): Chat = apply { freshEntryCredit = FreshLaunchChatCredit(id) }

        internal fun claimFreshEntry(): Boolean = freshEntryCredit?.claim(id) == true
    }

    @Serializable
    data class ShareHandler(val text: String, val streamUri: String? = null) : Screen

    @Serializable
    data object History : Screen

    @Serializable
    data object Favorite : Screen

    @Serializable
    data object Home : Screen

    @Serializable
    data object Assistant : Screen

    @Serializable
    data class AssistantDetail(val id: String) : Screen

    @Serializable
    data class AssistantBasic(val id: String) : Screen

    @Serializable
    data class AssistantPrompt(val id: String) : Screen

    @Serializable
    data class AssistantMemory(val id: String) : Screen

    @Serializable
    data class AssistantRequest(val id: String) : Screen

    @Serializable
    data class AssistantMcp(val id: String) : Screen

    @Serializable
    data class AssistantLocalTool(val id: String) : Screen

    @Serializable
    data class AssistantSsh(val id: String) : Screen

    @Serializable
    data class AssistantInjections(val id: String) : Screen

    @Serializable
    data object Translator : Screen

    @Serializable
    data object Setting : Screen

    @Serializable
    data object SettingsSearch : Screen

    @Serializable
    data class SettingsCategory(val sectionId: SettingsHubSectionId) : Screen

    @Serializable
    data class Backup(val initialTab: Int = 0) : Screen

    @Serializable
    data object ImageGen : Screen

    @Serializable
    data object VideoGen : Screen

    @Serializable
    data class WebView(val url: String = "", val contentId: String = "") : Screen

    @Serializable
    data object SettingTheme : Screen

    @Serializable
    data object SettingPreferencesTheme : Screen

    @Serializable
    data object SettingPreferencesNotification : Screen

    @Serializable
    data object SettingPreferencesGeneral : Screen

    @Serializable
    data object SettingPreferencesUI : Screen

    @Serializable
    data object SettingColorMode : Screen

    @Serializable
    data object SettingFonts : Screen

    @Serializable
    data object SettingChatLayout : Screen

    @Serializable
    data object SettingChatBubble : Screen

    @Serializable
    data object SettingRuntime : Screen

    @Serializable
    data class SettingsDetail(val section: SettingsDetailSection) : Screen

    @Serializable
    data object SettingPreferencesNetwork : Screen

    @Serializable
    data object SettingProvider : Screen

    @Serializable
    data class SettingProviderGroup(val category: String) : Screen

    @Serializable
    data class SettingProviderDetail(val providerId: String) : Screen

    @Serializable
    data class SettingModels(val initialTab: Int = 0) : Screen

    @Serializable
    data object SettingAbout : Screen

    @Serializable
    data object SettingReleaseHistory : Screen

    @Serializable
    data object SettingSearch : Screen

    @Serializable
    data class SettingSearchDetail(val serviceId: String) : Screen

    @Serializable
    data class SettingSpeech(val initialTab: Int = 0) : Screen

    @Serializable
    data object SettingMcp : Screen

    @Serializable
    data object SettingPlugins : Screen

    @Serializable
    data object SettingSubAgents : Screen

    @Serializable
    data object SettingSsh : Screen

    @Serializable
    data object SettingSecrets : Screen

    @Serializable
    data object SettingConnectors : Screen

    @Serializable
    data object SettingFiles : Screen

    @Serializable
    data object SettingWeb : Screen

    @Serializable
    data object SettingWorkflows : Screen

    @Serializable
    data class WorkflowDetail(val id: String) : Screen

    @Serializable
    data object SettingScheduledJobs : Screen

    @Serializable
    data object SettingBrowser : Screen

    @Serializable
    data object SettingTermux : Screen

    @Serializable
    data object SettingShizuku : Screen

    @Serializable
    data object VirtualDisplays : Screen

    @Serializable
    data class ScheduledJobDetail(val id: String) : Screen

    @Serializable
    data object SettingDoctor : Screen

    @Serializable
    data object GettingStarted : Screen

    @Serializable
    data object SettingToolApprovals : Screen

    @Serializable
    data object SettingAccessibility : Screen

    @Serializable
    data object SettingFloatingBall : Screen

    @Serializable
    data object SettingNotifications : Screen

    @Serializable
    data object SettingPermissions : Screen

    @Serializable
    data object Developer : Screen

    @Serializable
    data object Debug : Screen

    @Serializable
    data object Log : Screen

    @Serializable
    data object ContextOperationLog : Screen

    @Serializable
    data object QuickMessages : Screen

    @Serializable
    data class Prompts(val initialTab: Int = 0) : Screen

    @Serializable
    data object Skills : Screen

    @Serializable
    data object Workspaces : Screen

    @Serializable
    data class WorkspaceDetail(val id: String) : Screen

    @Serializable
    data class WorkspaceTerminal(val id: String) : Screen

    @Serializable
    data class WorkspaceFileEditor(val id: String, val area: String, val path: String) : Screen

    @Serializable
    data class SkillDetail(val skillName: String) : Screen

    @Serializable
    data object MessageSearch : Screen

    @Serializable
    data object Stats : Screen

}

// ---- 页面转场（统一节拍，见 ui/motion/Motion.kt） ----
// 以短促淡入淡出为主；位移极小（约 1/16 屏）只给方向感，不拖、不飘。
private fun pageForwardEnter(): EnterTransition =
    slideInHorizontally(Motion.enter(Motion.PAGE)) { it / 16 } + fadeIn(Motion.enter(Motion.PAGE))

private fun pageForwardExit(): ExitTransition =
    slideOutHorizontally(Motion.exit(Motion.FAST)) { -it / 24 } + fadeOut(Motion.exit(Motion.FAST))

private fun pageBackEnter(): EnterTransition =
    slideInHorizontally(Motion.enter(Motion.PAGE)) { -it / 24 } + fadeIn(Motion.enter(Motion.PAGE))

private fun pageBackExit(): ExitTransition =
    slideOutHorizontally(Motion.exit(Motion.FAST)) { it / 16 } + fadeOut(Motion.exit(Motion.FAST))
