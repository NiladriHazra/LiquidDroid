package dev.runedroid.gallery

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.liquiddroid.compose.GlassSettings
import dev.liquiddroid.liquid.GlassAppearance
import io.github.neoruaa.glasmio.core.normalizeGlassDiffusion

@Immutable
internal data class GalleryOptions(
    val glass: GlassSettings = GlassSettings(),
    val hdr: Boolean = false,
    val joinedSearch: Boolean = false,
    val fixedNavigation: Boolean = false,
    val compactCatalog: Boolean = false,
    val showFps: Boolean = false,
    val strongHaptics: Boolean = true,
)

/** Only gallery presentation choices cross launches. Never persist demo text or user images. */
internal class GalleryPreferences(context: Context) {
    private val store: SharedPreferences =
        context.getSharedPreferences("gallery", Context.MODE_PRIVATE)
    var current by mutableStateOf(
        GalleryOptions(
            glass = GlassSettings(
                appearance = GlassAppearance.entries.find { it.name == store.getString("theme", null) }
                    ?: GlassAppearance.System,
                reducedTransparency = store.getBoolean("opaque", false),
                haptics = store.getBoolean("haptics", true),
                refraction = store.getBoolean("lens", true),
                adaptiveColor = store.getBoolean("adaptive", false),
                diffusion = normalizeGlassDiffusion(store.getFloat("diffusion", .5f)),
            ),
            hdr = store.getBoolean("hdr", false),
            joinedSearch = store.getBoolean("joined", false),
            fixedNavigation = store.getBoolean("fixed", false),
            compactCatalog = store.getBoolean("compact_catalog", false),
            showFps = store.getBoolean("show_fps", false),
            strongHaptics = store.getBoolean("strong_haptics", true),
        ),
    )
        private set

    fun update(options: GalleryOptions) {
        if (current == options) return
        current = options
        val glass = options.glass
        store.edit()
            .putString("theme", glass.appearance.name)
            .putBoolean("opaque", glass.reducedTransparency)
            .putBoolean("haptics", glass.haptics)
            .putBoolean("lens", glass.refraction)
            .putBoolean("adaptive", glass.adaptiveColor)
            .putFloat("diffusion", glass.diffusion)
            .putBoolean("hdr", options.hdr)
            .putBoolean("joined", options.joinedSearch)
            .putBoolean("fixed", options.fixedNavigation)
            .putBoolean("compact_catalog", options.compactCatalog)
            .putBoolean("show_fps", options.showFps)
            .putBoolean("strong_haptics", options.strongHaptics)
            .apply()
    }
}
