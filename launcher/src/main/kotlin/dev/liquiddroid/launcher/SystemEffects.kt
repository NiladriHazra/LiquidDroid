package dev.liquiddroid.launcher

import android.animation.ValueAnimator
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings

/** Fold system constraints into the live style without overwriting saved choices. */
internal class SystemEffects(context: Context, private val store: Store) {
    private val power = context.getSystemService(PowerManager::class.java)
    private val resolver = context.contentResolver
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = sync()
    }

    fun start() {
        for (uri in listOf(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            Settings.Global.getUriFor("low_power"),
            Settings.Global.getUriFor("disable_window_blurs"),
            Settings.Secure.getUriFor("high_text_contrast_enabled"),
            Settings.Secure.getUriFor(REDUCE),
            Settings.System.getUriFor(REDUCE)
        )) {
            runCatching { resolver.registerContentObserver(uri, false, observer) }
        }
        sync()
    }

    fun stop() = resolver.unregisterContentObserver(observer)

    private fun sync() {
        val saver = power?.isPowerSaveMode == true
        fun enabled(read: () -> Int) = runCatching { read() > 0 }.getOrDefault(false)
        // The compositor's blur capability says nothing about an accessibility preference.
        store.systemSolid = saver || enabled { Settings.Global.getInt(resolver, "disable_window_blurs", 0) } ||
            enabled { Settings.Secure.getInt(resolver, "high_text_contrast_enabled", 0) } ||
            enabled { Settings.System.getInt(resolver, REDUCE, 0) } ||
            enabled { Settings.Secure.getInt(resolver, REDUCE, 0) }
        store.systemQuiet = saver || !ValueAnimator.areAnimatorsEnabled() || runCatching {
            Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }

    private companion object {
        const val REDUCE = "accessibility_reduce_transparency"
    }
}
