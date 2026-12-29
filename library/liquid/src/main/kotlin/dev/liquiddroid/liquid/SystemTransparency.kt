package dev.liquiddroid.liquid

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView

// WindowManager's blur flag describes the system compositor. A device can lack
// cross-window blur while drawing our in-app scene perfectly well. Use explicit
// preferences instead. OEM keys are optional and may be inaccessible to an app.
private const val REDUCE = "accessibility_reduce_transparency"
private const val DISABLE_BLUR = "disable_window_blurs"

internal interface TransparencySource {
    fun reduced(): Boolean
    fun observe(refresh: () -> Unit)
    fun stop()
}

internal class TransparencyPreference(context: Context) : TransparencySource {
    private val resolver = context.contentResolver
    private val power = context.getSystemService(PowerManager::class.java)
    private var listener: (() -> Unit)? = null
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { listener?.invoke() }
    }

    private inline fun enabled(read: () -> Int): Boolean = try {
        read() > 0
    } catch (_: SecurityException) {
        false
    }

    override fun reduced(): Boolean =
        power?.isPowerSaveMode == true ||
            enabled { Settings.System.getInt(resolver, REDUCE, 0) } ||
            enabled { Settings.Secure.getInt(resolver, REDUCE, 0) } ||
            enabled { Settings.Secure.getInt(resolver, "high_text_contrast_enabled", 0) } ||
            enabled { Settings.Global.getInt(resolver, DISABLE_BLUR, 0) }

    override fun observe(refresh: () -> Unit) {
        if (listener != null) return
        listener = refresh
        for (uri in listOf(
            Settings.System.getUriFor(REDUCE),
            Settings.Secure.getUriFor(REDUCE),
            Settings.Secure.getUriFor("high_text_contrast_enabled"),
            Settings.Global.getUriFor(DISABLE_BLUR),
            Settings.Global.getUriFor("low_power"),
        )) {
            try {
                resolver.registerContentObserver(uri, false, observer)
            } catch (_: SecurityException) {
                // An unavailable vendor setting must not disable the other signals.
            }
        }
    }

    override fun stop() {
        if (listener == null) return
        listener = null
        resolver.unregisterContentObserver(observer)
    }
}

/** Standalone adapters in one Compose view share the same settings and observer lifetime. */
internal class SharedTransparency(private val source: TransparencySource) {
    var reduced by mutableStateOf(source.reduced())
        private set
    private var readers = 0
    private var needsRefresh = false

    // A view can outlive every reader. Refresh once before the next composition reads the tag.
    fun prepare() {
        if (needsRefresh) {
            reduced = source.reduced()
            needsRefresh = false
        }
    }

    fun acquire() {
        if (readers++ != 0) return
        source.observe { reduced = source.reduced() }
        // A setting can change between the first composition and registration.
        reduced = source.reduced()
        needsRefresh = false
    }

    fun release() {
        check(readers > 0)
        if (--readers == 0) {
            source.stop()
            needsRefresh = true
        }
    }
}

/** Follow the device's explicit transparency, high contrast and power-saving preferences. */
@Composable
public fun rememberSystemReducedTransparency(): Boolean {
    val view = LocalView.current
    val preference = remember(view) {
        (view.getTag(R.id.liquiddroid_transparency) as? SharedTransparency)?.also { it.prepare() }
            ?: SharedTransparency(TransparencyPreference(view.context)).also {
                view.setTag(R.id.liquiddroid_transparency, it)
            }
    }
    DisposableEffect(preference) {
        preference.acquire()
        onDispose { preference.release() }
    }
    return preference.reduced
}
