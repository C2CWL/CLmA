package com.clma.app.powersave

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.content.ContextCompat
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.StreamingPace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** 省电模式是否生效：手动打开，或者「跟随系统省电」开着且系统省电模式正开着。 */
fun effectivePowerSaving(manual: Boolean, followSystem: Boolean, systemSaverOn: Boolean): Boolean =
    manual || (followSystem && systemSaverOn)

/** 省电模式下回复文字固定用「省电」节奏；不改用户保存的节奏，关掉省电后立刻恢复。 */
fun effectiveStreamingPace(saved: StreamingPace, powerSaving: Boolean): StreamingPace =
    if (powerSaving) StreamingPace.SAVER else saved

/** 毛玻璃要 Android 12（31）以上才会真模糊；省电时把版本号压到 30，各处自然退回纯半透明。 */
internal const val POWER_SAVING_BLUR_SDK_CAP = 30

fun blurSdkInt(sdkInt: Int, powerSaving: Boolean): Int =
    if (powerSaving) minOf(sdkInt, POWER_SAVING_BLUR_SDK_CAP) else sdkInt

/** 界面层读取：省电模式是否生效。默认 false（没提供时等于没开）。 */
val LocalPowerSaving = staticCompositionLocalOf { false }

/** 给模糊相关的判断用的「有效系统版本」：省电时低于 31，不再做模糊。 */
@Composable
fun rememberBlurSdkInt(): Int = blurSdkInt(Build.VERSION.SDK_INT, LocalPowerSaving.current)

/**
 * 全进程唯一的省电状态来源。[start] 在 Application 里调用一次：合并「设置里的开关」和
 * 「系统省电模式」，界面用 [LocalPowerSaving]，服务和 ViewModel 直接读 [effective] / [isOn]。
 */
object PowerSaving {
    private val _effective = MutableStateFlow(false)
    val effective: StateFlow<Boolean> = _effective.asStateFlow()
    val isOn: Boolean get() = _effective.value

    private var started = false

    fun start(context: Context, settings: Flow<Settings>, scope: CoroutineScope) {
        synchronized(this) {
            if (started) return
            started = true
        }
        val app = context.applicationContext
        val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
        fun systemSaver(): Boolean = runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false)
        val system = MutableStateFlow(systemSaver())
        // 进程存活期间一直监听，随进程结束；系统广播不受 NOT_EXPORTED 影响。
        runCatching {
            ContextCompat.registerReceiver(
                app,
                object : BroadcastReceiver() {
                    override fun onReceive(context: Context?, intent: Intent?) {
                        system.value = systemSaver()
                    }
                },
                IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        val manual = settings.map { it.displaySetting.powerSavingEnabled }.distinctUntilChanged()
        val follow = settings.map { it.displaySetting.powerSavingFollowSystem }.distinctUntilChanged()
        scope.launch {
            combine(manual, follow, system) { m, f, s -> effectivePowerSaving(m, f, s) }
                .distinctUntilChanged()
                .collect { _effective.value = it }
        }
    }
}
