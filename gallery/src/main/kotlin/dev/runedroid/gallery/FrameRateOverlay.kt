package dev.runedroid.gallery

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.HandlerThread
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import dev.liquiddroid.liquid.LiquidView
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/** The readout has a separate, non-interactive window. Updating it cannot count as an app frame. */
@Composable
internal fun FrameRateOverlay(window: Window, rune: Boolean) {
    val activity = LocalActivity.current as? ComponentActivity ?: return
    val overlay = remember(window, activity) { FrameRateMeter(window, rune) }
    SideEffect { overlay.setSource(rune) }
    DisposableEffect(overlay, activity) {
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
    private var rune: Boolean,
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
        setSingleLine()
        width = maxOf(dp(67), paint.measureText("FPS idle").roundToInt() + dp(16))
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
    // The callback is on a separate looper. Only the two label updates per second
    // run on the main thread, even when the screen is producing 120 frames per second.
    private var appFrames = AtomicLong()
    private var worker: HandlerThread? = null
    private var listener: Window.OnFrameMetricsAvailableListener? = null
    private var running = false
    private var previous = 0L
    private var started = 0L
    private fun count() = if (rune) LiquidView.drawnFrameCount() else appFrames.get()

    private fun observeWindow() {
        val counter = AtomicLong()
        appFrames = counter
        val thread = worker ?: HandlerThread("LiquidDroid frames").apply { start() }.also { worker = it }
        val metrics = Window.OnFrameMetricsAvailableListener { _, _, missedReports ->
            // Dropped reports still represent rendered frames.
            counter.addAndGet(1L + missedReports)
        }
        window.addOnFrameMetricsAvailableListener(metrics, Handler(thread.looper))
        listener = metrics
    }

    private fun stopObserving() {
        listener?.let(window::removeOnFrameMetricsAvailableListener)
        listener = null
    }

    fun setSource(native: Boolean) {
        if (rune == native) return
        rune = native
        if (!running || !popup.isShowing) return
        stopObserving()
        if (!rune) observeWindow()
        label.text = IDLE
        started = SystemClock.elapsedRealtime()
        previous = count()
        main.removeCallbacks(this)
        main.postDelayed(this, 500)
    }

    override fun onResume(owner: LifecycleOwner) {
        if (running) return
        running = true
        main.post(this)
    }

    override fun onPause(owner: LifecycleOwner) = stop()

    fun stop() {
        running = false
        main.removeCallbacks(this)
        stopObserving()
        worker?.quitSafely()
        worker = null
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
            if (!rune && listener == null) observeWindow()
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
