package com.clma.app.ui.pages.setting

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.clma.app.R
import com.clma.app.utils.AppIconStyle
import com.clma.app.powersave.LocalPowerSaving
import com.clma.app.ui.theme.StartupMotion
import com.clma.app.ui.theme.StartupPace
import com.clma.app.ui.theme.StartupTrace
import com.clma.app.ui.theme.exitVisual
import com.clma.app.ui.theme.iconPose
import com.clma.app.ui.theme.startupExitFrame
import kotlinx.coroutines.delay
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Refresh01

private const val PREVIEW_HOLD_MS = 450L
private const val PREVIEW_PLATFORM_FADE_MS = 250L
private const val PREVIEW_TAIL_MS = 220L

/**
 * Live preview of the launch exit animation. It runs the same frame maths ([startupExitFrame]) and
 * the same trace drawing ([StartupTrace]) as the real splash, at the selected speed. It only
 * animates once per change or tap, so nothing runs while the page is idle or off screen.
 */
@Composable
internal fun StartupMotionPreview(
    appIcon: AppIconStyle,
    motion: StartupMotion,
    pace: StartupPace,
    customMs: Int,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val powerSaving = LocalPowerSaving.current
    val density = LocalDensity.current
    val dark = colors.background.luminance() < 0.5f
    val iconDp = 84
    val iconPx = with(density) { iconDp.dp.roundToPx() }
    val defaultIcon = appIcon == AppIconStyle.DEFAULT
    val imagePx = if (defaultIcon) iconPx else with(density) { 56.dp.roundToPx() }
    val bitmap = remember(context, dark, imagePx, appIcon) {
        val id = when {
            !defaultIcon -> appIcon.launcherIconRes()
            dark -> R.drawable.splash_icon_claude_dark
            else -> R.drawable.splash_icon_claude_light
        }
        // AdaptiveIconDrawable applies the device's launcher mask when rasterized.
        ContextCompat.getDrawable(context, id)?.toBitmap(imagePx, imagePx)?.asImageBitmap()
    }
    val iconMask = remember(imagePx) {
        val side = imagePx.toFloat()
        Path().apply { addRoundRect(RoundRect(0f, 0f, side, side, CornerRadius(side * .22f))) }
    }
    val splashBg = Color(ContextCompat.getColor(context, if (dark) R.color.splash_claude_dark_bg else R.color.splash_claude_light_bg))
    val splashCircle = Color(ContextCompat.getColor(context, if (dark) R.color.splash_claude_dark_circle else R.color.splash_claude_light_circle))

    val platform = pace.usePlatformExit(motion)
    val visual = if (platform) StartupMotion.SYSTEM else motion.exitVisual()
    val exitMs = if (platform) PREVIEW_PLATFORM_FADE_MS else pace.durationMs(motion, customMs, animationsEnabled = true)
    val totalMs = PREVIEW_HOLD_MS + exitMs + PREVIEW_TAIL_MS

    var replay by remember { mutableIntStateOf(0) }
    val clock = remember { Animatable(0f) }
    LaunchedEffect(motion, pace, customMs, replay, powerSaving) {
        clock.snapTo(0f)
        // Power saving: no automatic playback; the replay button still plays once.
        if (powerSaving && replay == 0) return@LaunchedEffect
        // Short wait so dragging the slider does not restart a playback on every tick.
        delay(180)
        clock.animateTo(totalMs.toFloat(), tween(totalMs.toInt(), easing = LinearEasing))
    }

    val trace = remember(visual, iconPx, density, dark) {
        StartupTrace(
            motion = visual,
            centerX = 0f,
            centerY = 0f,
            radius = iconPx * .38f,
            density = density.density * .7f,
            dark = dark,
        )
    }
    val mockBar = colors.surfaceContainerHighest
    val mockBubble = colors.primaryContainer
    val appBg = colors.surface

    Column(modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(170.dp)
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, colors.outlineVariant, RoundedCornerShape(16.dp)),
        ) {
            val w = size.width
            val h = size.height
            // The app screen that the opening screen reveals.
            drawRect(appBg)
            drawRoundRect(mockBar, Offset(w * .06f, h * .07f), Size(w * .30f, h * .07f), CornerRadius(h))
            drawRoundRect(mockBubble, Offset(w * .50f, h * .22f), Size(w * .44f, h * .16f), CornerRadius(h * .08f))
            drawRoundRect(mockBar, Offset(w * .06f, h * .44f), Size(w * .62f, h * .05f), CornerRadius(h))
            drawRoundRect(mockBar, Offset(w * .06f, h * .54f), Size(w * .50f, h * .05f), CornerRadius(h))
            drawRoundRect(mockBar, Offset(w * .06f, h * .80f), Size(w * .88f, h * .12f), CornerRadius(h))

            val elapsed = clock.value.toLong()
            val gone = exitMs <= 0L && elapsed >= PREVIEW_HOLD_MS
            val frame = if (elapsed < PREVIEW_HOLD_MS) {
                startupExitFrame(0L, null, separateBackdrop = true, durationMs = exitMs)
            } else {
                startupExitFrame(elapsed - PREVIEW_HOLD_MS, 0L, separateBackdrop = true, durationMs = exitMs)
            }
            val fg = if (gone) 0f else frame.foregroundAlpha
            if (fg <= 0f) return@Canvas
            drawRect(splashBg, alpha = frame.backdropAlpha * fg)

            val center = Offset(w / 2f, h / 2f)
            val movement = frame.movement
            val pose = visual.iconPose(movement)
            val scaleBy = pose.scale
            // Offsets are in dp on the real (larger) splash icon; shrink with the smaller preview icon.
            val shrink = iconDp / 192f
            val lift = pose.liftDp * density.density * shrink
            val turn = pose.rotationDeg
            translate(0f, -lift) {
                scale(scaleBy, scaleBy, center) {
                    rotate(turn, center) {
                        if (defaultIcon) {
                            drawCircle(splashCircle, radius = iconPx * .33f, center = center, alpha = fg)
                        }
                        bitmap?.let {
                            val offset = Offset(center.x - imagePx / 2f, center.y - imagePx / 2f)
                            if (defaultIcon) drawImage(it, offset, alpha = fg)
                            else translate(offset.x, offset.y) {
                                clipPath(iconMask) { drawImage(it, alpha = fg) }
                            }
                        }
                    }
                }
            }
            if (frame.traceAlpha > 0f) {
                trace.progress = movement
                trace.visibility = frame.traceAlpha
                drawIntoCanvas { canvas ->
                    val native = canvas.nativeCanvas
                    native.save()
                    native.translate(center.x, center.y)
                    trace.draw(native)
                    native.restore()
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = when {
                    powerSaving -> stringResource(R.string.setting_startup_preview_saving)
                    platform -> stringResource(R.string.setting_startup_preview_system_note)
                    exitMs <= 0L -> stringResource(R.string.setting_startup_preview_off_note)
                    else -> stringResource(R.string.setting_startup_preview_hint)
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(onClick = { replay += 1 }) {
                Icon(HugeIcons.Refresh01, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.setting_startup_preview_replay), modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}
