package dev.liquiddroid.compose

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView

/**
 * Optional stronger touch feedback for Android 12 and later. Provide the result through
 * [LocalHapticFeedback] around [LiquidGlassTheme] so [GlassSettings.haptics] gates both modes.
 *
 * Strong mode needs android.permission.VIBRATE in the host manifest. Without it, or when
 * [strong] is false, the existing Compose feedback handler receives the original request.
 * Touch effects follow system intensity and user preferences. No runtime prompt is needed.
 */
@Composable
public fun rememberLiquidTouchFeedback(strong: Boolean): HapticFeedback {
    val view = LocalView.current
    val fallback by rememberUpdatedState(LocalHapticFeedback.current)
    val useStrong by rememberUpdatedState(strong)
    // A wheel can hold on to its original feedback instance across a mode change.
    return remember(view) {
        val touch = AndroidTouchFeedback(view)
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                if (!useStrong || !touch.handle(hapticFeedbackType)) {
                    fallback.performHapticFeedback(hapticFeedbackType)
                }
            }
        }
    }
}

private class AndroidTouchFeedback(private val view: View) {
    private val context: Context = view.context.applicationContext
    private val vibrator by lazy(LazyThreadSafetyMode.NONE) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator?.takeIf { it.hasVibrator() }
    }
    private val heavy by lazy(LazyThreadSafetyMode.NONE) {
        VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
    }
    private val click by lazy(LazyThreadSafetyMode.NONE) {
        VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
    }
    private val tick by lazy(LazyThreadSafetyMode.NONE) {
        VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
    }
    private val touchAttributes by lazy(LazyThreadSafetyMode.NONE) {
        VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_TOUCH).build()
    }
    private val legacyAttributes by lazy(LazyThreadSafetyMode.NONE) {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }
    private var lastPulseMs = -1L

    /** True also means deliberately silent. Never replay a muted or throttled request. */
    @Suppress("DEPRECATION") // Android 12 uses the AudioAttributes overload and a separate touch toggle.
    fun handle(type: HapticFeedbackType): Boolean {
        if (!view.isAttachedToWindow || !view.isHapticFeedbackEnabled) return true
        val effect = when (type) {
            HapticFeedbackType.VirtualKey, HapticFeedbackType.ToggleOn, HapticFeedbackType.Confirm -> heavy
            HapticFeedbackType.ToggleOff, HapticFeedbackType.SegmentTick, HapticFeedbackType.ContextClick -> click
            HapticFeedbackType.SegmentFrequentTick -> tick
            // Keep native long-press, text selection, keyboard and gesture feedback intact.
            else -> return false
        }
        val now = SystemClock.uptimeMillis()
        val gap = when (type) {
            HapticFeedbackType.SegmentFrequentTick -> 50L
            HapticFeedbackType.SegmentTick -> 32L
            else -> 16L
        }
        if (lastPulseMs >= 0L && now - lastPulseMs < gap) return true

        try {
            if (context.checkSelfPermission(Manifest.permission.VIBRATE) != PackageManager.PERMISSION_GRANTED) {
                return false
            }
            val motor = vibrator ?: return false
            if (Build.VERSION.SDK_INT >= 33) {
                // Android 13+ applies the user's touch settings in the vibration service.
                motor.vibrate(effect, touchAttributes)
            } else {
                if (Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) {
                    return true
                }
                motor.vibrate(effect, legacyAttributes)
            }
            lastPulseMs = now
            return true
        } catch (_: SecurityException) {
            // A work profile or device policy can deny direct access despite the manifest.
            return false
        }
    }
}
