package dev.runedroid.gallery.components

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.liquiddroid.compose.LiquidTimerPicker
import dev.runedroid.gallery.LocalPageVisible
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.ui.GlasmioGroupedTableFooter as GlassGroupedTableFooter
import io.github.neoruaa.glasmio.ui.GlasmioIconButton as GlassIconButton
import java.time.Duration
import kotlinx.coroutines.delay

@Composable
internal fun TimerExample() {
    var seconds by rememberSaveable { mutableLongStateOf(300L) }
    var name by rememberSaveable { mutableStateOf("") }
    var feedback by rememberSaveable { mutableStateOf(true) }
    var recents by rememberTimerHistory()
    val focus = LocalFocusManager.current
    val haptics by rememberUpdatedState(LocalHapticFeedback.current)
    // Null remaining time means the wheels are editable. A running timer also has a deadline.
    var remainingMs by rememberSaveable { mutableStateOf<Long?>(null) }
    var deadlineMs by rememberSaveable { mutableStateOf<Long?>(null) }
    val remaining = remainingMs
    val deadline = deadlineMs
    val visible = LocalPageVisible.current
    val activity = LocalActivity.current as? ComponentActivity

    LaunchedEffect(activity, visible, deadline) {
        if (activity == null || !visible || deadline == null) return@LaunchedEffect
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Stop UI work while hidden and re-read the monotonic clock on return.
            val visibleAt = SystemClock.elapsedRealtime()
            while (deadlineMs == deadline) {
                val left = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                remainingMs = left
                if (left == 0L) {
                    deadlineMs = null
                    if (feedback && deadline >= visibleAt) {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    }
                    break
                }
                delay((left - 1) % 1000 + 1)
            }
        }
    }

    fun start(timer: RecentTimer) {
        focus.clearFocus()
        seconds = timer.seconds
        feedback = timer.feedback
        name = timer.label
        recents = (listOf(timer) + (recents - timer)).take(5)
        remainingMs = timer.seconds * 1000
        deadlineMs = SystemClock.elapsedRealtime() + timer.seconds * 1000
    }

    val colors = LocalGlassColors.current
    val running = deadline != null
    val finished = remaining == 0L
    val action = when {
        running -> "Pause"
        finished -> "Repeat"
        remaining == null -> "Start"
        else -> "Resume"
    }
    val accent = when {
        running && colors.isDark -> Color(0xFFFF9F0A)
        running -> Color(0xFF9C4600)
        colors.isDark -> Color(0xFF30D158)
        else -> Color(0xFF116D31)
    }

    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val inset = if (maxWidth >= 336.dp * LocalDensity.current.fontScale) 16.dp else 0.dp
        Column(Modifier.fillMaxWidth().padding(horizontal = inset)) {
            Box(Modifier.fillMaxWidth().heightIn(min = if (remaining == null) 216.dp else 268.dp),
                contentAlignment = Alignment.Center) {
                if (remaining == null) {
                    LiquidTimerPicker(
                        duration = Duration.ofSeconds(seconds), onDurationChange = { seconds = it.seconds },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    TimerDial(remaining, seconds * 1000, deadline)
                }
            }
            if (remaining == null) {
                TimerFields(name, { name = it }, feedback, { feedback = it })
            } else if (name.isNotBlank()) {
                GlassGroupedTableFooter(name)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        val diameter = minOf(maxWidth / 2 - 6.dp, 88.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TimerButton(
                label = if (finished) "Done" else "Cancel", diameter = diameter,
                tint = colors.content, enabled = remaining != null,
            ) {
                deadlineMs = null
                remainingMs = null
            }
            TimerButton(label = action, diameter = diameter, tint = accent, enabled = seconds > 0) {
                if (deadline != null) {
                    remainingMs = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                    deadlineMs = null
                } else if (remaining != null && remaining > 0) {
                    deadlineMs = SystemClock.elapsedRealtime() + remaining
                } else {
                    start(RecentTimer(seconds, name.trim(), feedback))
                }
            }
        }
    }
    if (remaining == null) {
        TimerShortcuts(recents, onPreset = { start(RecentTimer(it, name.trim(), feedback)) }, onRecent = ::start)
    } else {
        GlassGroupedTableFooter("This timer runs in the app. It won’t sound an alarm.")
    }
}

@Composable
private fun TimerButton(label: String, diameter: Dp, tint: Color, enabled: Boolean, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    GlassIconButton(
        onClick = {
            onClick()
            haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
        },
        enabled = enabled, size = diameter,
        navigationSurfaceColor = tint.copy(alpha = .12f),
    ) {
        Text(
            label, style = IosTypography.body, maxLines = 1,
            color = if (enabled) tint else LocalGlassColors.current.secondaryContent,
        )
    }
}

@Composable
internal fun timerDigits(seconds: Long): String {
    val locale = LocalLocale.current.platformLocale
    return remember(locale, seconds) {
        if (seconds >= 3600L) {
            "%d:%02d:%02d".format(locale, seconds / 3600, seconds / 60 % 60, seconds % 60)
        } else {
            "%02d:%02d".format(locale, seconds / 60, seconds % 60)
        }
    }
}

@Composable
private fun TimerDial(remainingMs: Long, durationMs: Long, deadlineMs: Long?) {
    val time = timerDigits((remainingMs + 999L) / 1000)
    val colors = LocalGlassColors.current
    BoxWithConstraints(Modifier.widthIn(max = 260.dp).aspectRatio(1f), contentAlignment = Alignment.Center) {
        TimerRing(remainingMs, durationMs, deadlineMs, maxWidth)
        // Keep the digits tabular and inside the ring even at the largest system font size.
        val size = with(LocalDensity.current) {
            (maxWidth / if (time.length > 5) 5.5f else 3.8f).toSp()
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                time, maxLines = 1, color = colors.content,
                style = IosTypography.largeTitle.copy(
                    fontWeight = FontWeight.Light, fontFeatureSettings = "tnum",
                    fontSize = size, lineHeight = size * 1.2f,
                ),
            )
            if (deadlineMs == null) {
                Text(
                    if (remainingMs == 0L) "Finished" else "Paused",
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = IosTypography.body, color = colors.secondaryContent,
                )
            }
        }
    }
}

@Composable
private fun TimerRing(remainingMs: Long, durationMs: Long, deadlineMs: Long?, diameter: Dp) {
    val colors = LocalGlassColors.current
    val ring = if (colors.isDark) Color(0xFFFF9F0A) else Color(0xFFFF9500)
    val density = LocalDensity.current
    val stroke = remember(density) { Stroke(with(density) { 7.dp.toPx() }, cap = StrokeCap.Round) }
    val visible = LocalPageVisible.current
    val activity = LocalActivity.current as? ComponentActivity
    val duration = durationMs.coerceAtLeast(1L).toFloat()
    val progress = remember(deadlineMs, durationMs) { mutableFloatStateOf((remainingMs / duration).coerceIn(0f, 1f)) }
    // A long countdown barely moves. Skip frames until the arc travels about 1/8 of
    // a pixel, with at least one update per second. Short timers follow every vsync.
    val circumference = with(density) { (diameter - 12.dp).toPx().coerceAtLeast(1f) } * Math.PI
    val interval = (durationMs / (circumference * 8)).toLong().coerceIn(0L, 1000L)
    LaunchedEffect(activity, visible, deadlineMs, durationMs, interval) {
        if (!visible || activity == null || deadlineMs == null) return@LaunchedEffect
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val motion = coroutineContext[MotionDurationScale]
            while (true) {
                val left = (deadlineMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                progress.floatValue = (left / duration).coerceIn(0f, 1f)
                if (left == 0L) break
                when {
                    motion?.scaleFactor == 0f -> delay((left - 1) % 1000 + 1)
                    interval >= 32L -> delay(minOf(left, interval))
                    else -> withInfiniteAnimationFrameNanos { }
                }
            }
        }
    }
    Canvas(Modifier.fillMaxSize().padding(6.dp)) {
        drawCircle(colors.content.copy(alpha = .09f), style = stroke)
        // Stay in sync with the readout even when frame animations are suppressed.
        val fraction = minOf(progress.floatValue, remainingMs / duration)
        drawArc(ring, -90f, 360f * fraction, useCenter = false, style = stroke)
    }
}
