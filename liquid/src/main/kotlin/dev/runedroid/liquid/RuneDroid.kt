package dev.runedroid.liquid

import android.content.Context
import android.os.Looper
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.rune.RuneView
import java.lang.ref.WeakReference
import kotlin.coroutines.cancellation.CancellationException

internal object NativeScene {
    external fun submit(packet: ByteArray?): Boolean
    external fun events(): ByteArray?
}

/** One active scene on the Android UI thread. A null scene presents the interactive gallery. */
public class LiquidView private constructor(context: Context) :
    RuneView(context, "runedroid_glass"), DefaultLifecycleObserver {
    private var current: LiquidScene? = null
    private var released = false

    public companion object {
        private var owner: WeakReference<LiquidView>? = null

        @JvmStatic
        public fun create(context: Context): LiquidView {
            check(Looper.myLooper() == Looper.getMainLooper())
            check(owner?.get() == null) { "Release the current LiquidView before creating another" }
            return LiquidView(context).also { owner = WeakReference(it) }
        }
    }

    public fun submit(scene: LiquidScene?) {
        check(!released && Looper.myLooper() == Looper.getMainLooper())
        if (current?.packet?.contentEquals(scene?.packet) != true && (current != null || scene != null)) {
            check(NativeScene.submit(scene?.packet)) { "Invalid RuneDroid scene" }
            postWake()
        }
        current = scene
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (released) return
        super.doFrame(frameTimeNanos)
        // Forward only after Rune finishes committing the frame. Never re-enter its native borrow.
        val active = current ?: return
        NativeScene.events()?.let(active::dispatch)
    }

    override fun onStart(owner: LifecycleOwner) { if (!released) onStart() }
    override fun onResume(owner: LifecycleOwner) { if (!released) onResume() }
    override fun onPause(owner: LifecycleOwner) { if (!released) onPause() }
    override fun onStop(owner: LifecycleOwner) { if (!released) onStop() }
    override fun onDestroy(owner: LifecycleOwner) = release()

    public fun release() {
        if (released) return
        check(Looper.myLooper() == Looper.getMainLooper())
        released = true
        current = null
        onBackGestureInterceptChanged = null
        NativeScene.submit(null)
        onDestroy()
        owner = null
    }
}

@Composable
public fun RuneDroid(scene: LiquidScene?, modifier: Modifier = Modifier) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var surface by remember { mutableStateOf<LiquidView?>(null) }
    var intercept by remember { mutableStateOf(false) }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            LiquidView.create(context).also {
                it.onBackGestureInterceptChanged = { enabled -> intercept = enabled }
                surface = it
            }
        },
        update = { it.submit(scene) },
        onRelease = { it.release() },
    )
    DisposableEffect(surface, lifecycle) {
        val view = surface
        if (view != null) lifecycle.addObserver(view)
        onDispose { if (view != null) lifecycle.removeObserver(view) }
    }
    PredictiveBackHandler(enabled = intercept) { progress ->
        val view = surface
        var started = false
        try {
            progress.collect { event ->
                if (!started) {
                    view?.handleBackStarted(event.touchY, event.swipeEdge)
                    started = true
                }
                view?.handleBackProgressed(event.progress, event.touchY, event.swipeEdge)
            }
            if (started) view?.handleBackCommitted() else view?.handleBack()
        } catch (cancellation: CancellationException) {
            if (started) view?.handleBackCancelled()
            throw cancellation
        }
    }
}
