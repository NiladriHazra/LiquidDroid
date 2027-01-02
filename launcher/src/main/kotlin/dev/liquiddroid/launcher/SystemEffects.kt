package dev.liquiddroid.launcher

import android.animation.ValueAnimator
import android.content.Context
import android.database.ContentObserver
import android.os.PowerManager
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext

/** Fold system constraints into the live style without overwriting saved choices. */
internal class SystemEffects(context: Context, private val store: Store) {
    private val power = context.getSystemService(PowerManager::class.java)
    private val resolver = context.contentResolver
    // One registration per visible lifecycle. Settings can deliver several
    // callbacks per change, so only the newest snapshot needs to be read.
    suspend fun observe() {
        val changes = Channel<Unit>(Channel.CONFLATED)
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) { changes.trySend(Unit) }
        }
        try {
            withContext(Dispatchers.IO) {
                for (uri in listOf(
                    Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                    Settings.Global.getUriFor("low_power"),
                    Settings.Global.getUriFor("disable_window_blurs"),
                    Settings.Secure.getUriFor("high_text_contrast_enabled"),
                    Settings.Secure.getUriFor(REDUCE),
                    Settings.System.getUriFor(REDUCE)
                )) runCatching { resolver.registerContentObserver(uri, false, observer) }
            }
            changes.trySend(Unit)
            for (change in changes) {
                val (solid, quiet) = withContext(Dispatchers.IO) { read() }
                store.systemSolid = solid
                store.systemQuiet = quiet
            }
        } finally {
            changes.close()
            withContext(NonCancellable + Dispatchers.IO) { resolver.unregisterContentObserver(observer) }
        }
    }

    private fun read(): Pair<Boolean, Boolean> {
        val saver = power?.isPowerSaveMode == true
        fun enabled(read: () -> Int) = runCatching { read() > 0 }.getOrDefault(false)
        val solid = saver || enabled { Settings.Global.getInt(resolver, "disable_window_blurs", 0) } ||
            enabled { Settings.Secure.getInt(resolver, "high_text_contrast_enabled", 0) } ||
            enabled { Settings.System.getInt(resolver, REDUCE, 0) } ||
            enabled { Settings.Secure.getInt(resolver, REDUCE, 0) }
        val quiet = saver || !ValueAnimator.areAnimatorsEnabled() || runCatching {
            Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
        return solid to quiet
    }

    private companion object {
        const val REDUCE = "accessibility_reduce_transparency"
    }
}
