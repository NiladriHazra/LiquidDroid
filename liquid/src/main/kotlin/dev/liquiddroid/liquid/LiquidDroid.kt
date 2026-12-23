package dev.liquiddroid.liquid

import android.content.Context
import android.content.res.Configuration
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeProvider
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.rune.RuneView
import java.lang.ref.WeakReference

internal object NativeScene {
    external fun submit(packet: ByteArray?, updatePhoto: Boolean, photo: ByteArray?): Boolean
    external fun appearance(dark: Boolean)
    external fun drawnFrames(): Long
    external fun events(): ByteArray?
}

/** One active scene on the Android UI thread. A null scene presents the interactive gallery. */
public class LiquidView private constructor(context: Context) :
    RuneView(context, "liquiddroid_glass"), DefaultLifecycleObserver {
    private var current: LiquidScene? = null
    private var released = false
    internal var composeHaptics: HapticFeedback? = null
    private var forwardingHaptic = false
    private val transparency = TransparencyPreference(context)
    private val services = context.getSystemService(AccessibilityManager::class.java)
    private var prepareTree = false
    private val onServiceChanged = AccessibilityManager.AccessibilityStateChangeListener { enabled ->
        prepareTree = enabled
        if (enabled && !released) postWake()
    }

    // RuneView.performHaptic calls this on the UI thread after a visible frame. A raw
    // LiquidView has no Compose host and keeps the original Android effect and flags.
    override fun performHapticFeedback(feedbackConstant: Int): Boolean {
        if (released || !isHapticFeedbackEnabled) return false
        val feedback = composeHaptics
        if (feedback == null || forwardingHaptic) return super.performHapticFeedback(feedbackConstant)
        val type = when (feedbackConstant) {
            HapticFeedbackConstants.LONG_PRESS -> HapticFeedbackType.LongPress
            HapticFeedbackConstants.VIRTUAL_KEY -> HapticFeedbackType.VirtualKey
            HapticFeedbackConstants.KEYBOARD_TAP -> HapticFeedbackType.KeyboardTap
            HapticFeedbackConstants.CONTEXT_CLICK -> HapticFeedbackType.ContextClick
            HapticFeedbackConstants.CONFIRM -> HapticFeedbackType.Confirm
            HapticFeedbackConstants.REJECT -> HapticFeedbackType.Reject
            // Rune uses CLOCK_TICK for selections on Android 12 and 13.
            HapticFeedbackConstants.CLOCK_TICK, HapticFeedbackConstants.SEGMENT_TICK ->
                HapticFeedbackType.SegmentTick
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK -> HapticFeedbackType.SegmentFrequentTick
            else -> return super.performHapticFeedback(feedbackConstant)
        }
        forwardingHaptic = true
        try {
            feedback.performHapticFeedback(type)
            return true
        } finally {
            forwardingHaptic = false
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (released) return
        transparency.observe { updateAppearance(resources.configuration) }
        updateAppearance(resources.configuration)
        services?.addAccessibilityStateChangeListener(onServiceChanged)
        prepareTree = services?.isEnabled == true
        if (prepareTree && !released) postWake()
    }

    override fun onDetachedFromWindow() {
        transparency.stop()
        services?.removeAccessibilityStateChangeListener(onServiceChanged)
        super.onDetachedFromWindow()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateAppearance(newConfig)
    }

    private fun updateAppearance(config: Configuration) {
        if (released) return
        val dark = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        inAppReducedTransparency = transparency.reduced()
        NativeScene.appearance(dark)
        postWake()
    }

    // Rune activates its virtual tree lazily on the first node query. Prepare
    // it on service attachment so the next Android traversal sees the children.
    @Suppress("DEPRECATION")
    private fun activateAccessibility() {
        if (!prepareTree || !hasPresentedFirstFrame) return
        prepareTree = false
        accessibilityNodeProvider.createAccessibilityNodeInfo(AccessibilityNodeProvider.HOST_VIEW_ID)?.recycle()
        postOnAnimation {
            if (!released && isAttachedToWindow && services?.isEnabled == true) {
                sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
            }
        }
    }

    public companion object {
        private var owner: WeakReference<LiquidView>? = null
        /** Optionally load the native library on a worker before creating the view.
         * Rune's Android host and window are still created on the main thread. */
        @JvmStatic
        public fun preloadRenderer() {
            System.loadLibrary("liquiddroid_glass")
        }

        /** Process total of Rune frames encoded for drawing. Read after [preloadRenderer].
         * Excludes idle callbacks and covered windows. This is not GPU presentation time. */
        @JvmStatic
        public fun drawnFrameCount(): Long = NativeScene.drawnFrames()

        @JvmStatic
        public fun create(context: Context): LiquidView {
            check(Looper.myLooper() == Looper.getMainLooper())
            check(owner?.get() == null) { "Release the current LiquidView before creating another" }
            return LiquidView(context).also { owner = WeakReference(it) }
        }
    }

    public fun submit(scene: LiquidScene?) {
        check(!released && Looper.myLooper() == Looper.getMainLooper())
        val updatePhoto = current?.backdrop !== scene?.backdrop
        if (updatePhoto || current?.packet?.contentEquals(scene?.packet) != true && (current != null || scene != null)) {
            val photo = if (updatePhoto) scene?.backdrop?.encoded else null
            check(NativeScene.submit(scene?.packet, updatePhoto, photo)) { "Invalid LiquidDroid scene" }
            postWake()
        }
        current = scene
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (released) return
        super.doFrame(frameTimeNanos)
        activateAccessibility()
        // Gesture actions commit in the frame step. Dispatch outside Rune's
        // native borrow so callbacks can safely submit a new scene.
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
        transparency.stop()
        composeHaptics = null
        current = null
        onFirstFrame = null
        onRenderError = null
        services?.removeAccessibilityStateChangeListener(onServiceChanged)
        onBackGestureInterceptChanged = null
        NativeScene.submit(null, true, null)
        onDestroy()
        owner = null
    }
}

/** Controls feedback from the Android Rune surface. Android's system haptic settings still apply. */
public val LocalRuneHapticsEnabled = staticCompositionLocalOf { true }

@Composable
public fun LiquidDroid(
    scene: LiquidScene?,
    modifier: Modifier = Modifier,
    onFirstFrame: (() -> Unit)? = null,
    onRenderError: ((String) -> Unit)? = null,
) {
    val owner = LocalLifecycleOwner.current
    val presented by rememberUpdatedState(onFirstFrame)
    val failed by rememberUpdatedState(onRenderError)
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val haptics = LocalRuneHapticsEnabled.current
    val feedback = LocalHapticFeedback.current
    var surface by remember { mutableStateOf<LiquidView?>(null) }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            LiquidView.create(context).also { view ->
                view.onFirstFrame = { presented?.invoke() }
                view.onRenderError = { failed?.invoke(it) }
                surface = view
            }
        },
        update = {
            it.isHapticFeedbackEnabled = haptics
            it.composeHaptics = feedback
            it.submit(scene)
        },
        onRelease = { it.release() },
    )
    DisposableEffect(surface, owner, dispatcher) {
        val view = surface
        if (view != null) owner.lifecycle.addObserver(view)
        // Register directly on the owner. An overlay can open and receive Back
        // before a Compose recomposition would propagate a Boolean state change.
        val back = if (view == null || dispatcher == null) null else {
            object : OnBackPressedCallback(view.isBackGestureInterceptEnabled) {
                private var started = false

                override fun handleOnBackStarted(backEvent: BackEventCompat) {
                    started = true
                    view.handleBackStarted(backEvent.touchY, backEvent.swipeEdge)
                }

                override fun handleOnBackProgressed(backEvent: BackEventCompat) {
                    if (!started) handleOnBackStarted(backEvent)
                    view.handleBackProgressed(backEvent.progress, backEvent.touchY, backEvent.swipeEdge)
                }

                override fun handleOnBackCancelled() {
                    if (started) view.handleBackCancelled()
                    started = false
                }

                override fun handleOnBackPressed() {
                    val consumed = if (started) view.handleBackCommitted() else view.handleBack()
                    started = false
                    if (!consumed) {
                        isEnabled = false
                        try {
                            dispatcher.onBackPressed()
                        } finally {
                            isEnabled = view.isBackGestureInterceptEnabled
                        }
                    }
                }
            }.also { callback ->
                dispatcher.addCallback(owner, callback)
                view.onBackGestureInterceptChanged = { callback.isEnabled = it }
            }
        }
        onDispose {
            back?.remove()
            if (view != null) {
                view.onBackGestureInterceptChanged = null
                owner.lifecycle.removeObserver(view)
            }
        }
    }
}
