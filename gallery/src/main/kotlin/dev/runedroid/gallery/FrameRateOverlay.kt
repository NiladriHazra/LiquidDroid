package dev.runedroid.gallery

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.view.WindowInsets
import android.widget.PopupWindow
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import dev.runedroid.liquid.LiquidView
import kotlin.math.roundToInt

/** The readout has a separate, non-interactive window. Updating it cannot count as an app frame. */
@Composable
internal fun FrameRateOverlay(window: Window, rune: Boolean) {
    val activity = LocalActivity.current as? ComponentActivity ?: return
    DisposableEffect(window, activity, rune) {
        val overlay = FrameRateMeter(window, rune)
        activity.lifecycle.addObserver(overlay)
        onDispose {
            activity.lifecycle.removeObserver(overlay)
            overlay.stop()
        }
    }
}

internal fun sampledFps(frames: Long, elapsedMs: Long): Int? {
    if (frames <= 0 || elapsedMs <= 0) return null
    return (frames * 1000.0 / elapsedMs).roundToInt().coerceAtLeast(1)
}

private class FrameRateMeter(
    private val window: Window,
    private val rune: Boolean,
) : DefaultLifecycleObserver, Runnable {
    private val decor = window.decorView
    private val main = Handler(Looper.getMainLooper())
    private val density = decor.resources.displayMetrics.density
    private fun dp(value: Int) = (density * value).roundToInt()

    private val label = TextView(decor.context).apply {
        textSize = 11f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        gravity = Gravity.CENTER
        includeFontPadding = false
        setTextColor(Color.WHITE)
        setPadding(dp(8), dp(3), dp(8), dp(3))
        minWidth = dp(67)
        background = GradientDrawable().apply {
            cornerRadius = dp(24).toFloat()
            setColor(0xE0202228.toInt())
        }
        text = IDLE
    }
    private val popup = PopupWindow(label, WRAP_CONTENT, WRAP_CONTENT, false).apply {
        isTouchable = false
        isOutsideTouchable = false
        setIsLaidOutInScreen(true)
        animationStyle = 0
    }
    private var appFrames = 0L
    private val metrics = Window.OnFrameMetricsAvailableListener { _, _, missedReports ->
        // Android can drop reports if the listener is busy. Those frames were rendered.
        appFrames += 1L + missedReports
    }
    private var running = false
    private var listening = false
    private var previous = 0L
    private var started = 0L
    private fun count() = if (rune) LiquidView.drawnFrameCount() else appFrames

    override fun onResume(owner: LifecycleOwner) {
        if (running) return
        running = true
        main.post(this)
    }

    override fun onPause(owner: LifecycleOwner) = stop()

    fun stop() {
        running = false
        main.removeCallbacks(this)
        if (listening) window.removeOnFrameMetricsAvailableListener(metrics)
        listening = false
        popup.dismiss()
    }

    override fun run() {
        if (!running) return
        if (!decor.isAttachedToWindow || decor.width == 0) {
            main.postDelayed(this, 50)
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (!popup.isShowing) {
            val insets = decor.rootWindowInsets
            val top = insets?.getInsets(WindowInsets.Type.statusBars())?.top ?: 0
            val cutout = insets?.displayCutout?.boundingRects?.firstOrNull {
                it.top <= top && it.left < decor.width / 2 + dp(42) && it.right > decor.width / 2 - dp(42)
            }
            label.text = IDLE
            val offset = cutout?.let { it.bottom + dp(2) } ?: ((top - dp(20)) / 2).coerceAtLeast(0)
            popup.showAtLocation(decor, Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, offset)
            if (!rune && !listening) {
                window.addOnFrameMetricsAvailableListener(metrics, main)
                listening = true
            }
            previous = count()
        } else {
            val frames = count()
            val rate = sampledFps(frames - previous, now - started)
            val next = if (rate == null) IDLE else "$rate FPS"
            if (label.text != next) label.text = next
            previous = frames
        }
        started = now
        main.postDelayed(this, 500)
    }

    private companion object {
        const val IDLE = "FPS idle"
    }
}
