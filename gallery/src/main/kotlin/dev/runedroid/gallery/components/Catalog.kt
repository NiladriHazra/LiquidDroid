package dev.runedroid.gallery.components

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassButtonSize
import dev.liquiddroid.compose.GlassSettings
import dev.liquiddroid.compose.LiquidButton
import dev.liquiddroid.compose.LiquidGlassHost
import dev.liquiddroid.compose.LiquidSegments
import dev.liquiddroid.compose.LiquidSlider
import dev.runedroid.gallery.GalleryOptions
import dev.runedroid.gallery.Page
import dev.runedroid.gallery.Wallpaper
import dev.liquiddroid.liquid.GlassAppearance
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList as GlassGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow as GlassListRow
import io.github.neoruaa.glasmio.ui.GlasmioSliderTrackConfiguration as GlassSliderTrackConfiguration
import kotlin.math.roundToInt

@Composable
internal fun Destinations(pages: List<Example>, go: (Page) -> Unit, openRune: (Example) -> Unit) {
    GlassGroupedList {
        pages.forEachIndexed { index, page ->
            GlassListRow(
                title = page.title,
                subtitle = page.detail,
                showTopSeparator = index != 0,
                onClick = { page.open(go, openRune) },
            )
        }
    }
}

private val diffusionTrack = GlassSliderTrackConfiguration(
    ticks = listOf(0f to "Clear", .5f to "Default", 1f to "Tinted").map { (position, title) ->
        GlassSliderTrackConfiguration.Tick(position, title)
    },
    allowsTickValuesOnly = false,
)

private val appearanceItems = GlassAppearance.entries.map { it to it.name }

private fun LazyListScope.settingsGroup(key: String, content: @Composable () -> Unit) {
    item(key) {
        Box(Modifier.widthIn(max = 560.dp).fillMaxWidth()) { content() }
    }
}

internal fun LazyListScope.settingsRows(
    options: GalleryOptions,
    update: (GalleryOptions) -> Unit,
    openRune: (Example) -> Unit,
    openAbout: () -> Unit,
) {
    val glass = options.glass
    fun change(next: GlassSettings) = update(options.copy(glass = next))
    settingsGroup("appearance") {
        LiquidSegments(
            items = appearanceItems,
            selected = glass.appearance, onSelected = { change(glass.copy(appearance = it)) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    settingsGroup("effects") {
        GlassGroupedList {
            SettingSwitch("Reduce transparency", glass.reducedTransparency, false) {
                change(glass.copy(reducedTransparency = it))
            }
            SettingSwitch("Adaptive color", glass.adaptiveColor) { change(glass.copy(adaptiveColor = it)) }
            SettingSwitch("Show FPS", options.showFps) { update(options.copy(showFps = it)) }
            if (Build.VERSION.SDK_INT >= 33) {
                SettingSwitch("Refraction", glass.refraction) { change(glass.copy(refraction = it)) }
                if (LocalView.current.display?.isHdr == true) {
                    SettingSwitch("HDR highlights", options.hdr) { update(options.copy(hdr = it)) }
                }
            }
        }
    }
    settingsGroup("haptics") {
        GlassGroupedList {
            SettingSwitch("Haptic feedback", glass.haptics, false) { change(glass.copy(haptics = it)) }
            if (glass.haptics) {
                val feedback = LocalHapticFeedback.current
                SettingSwitch("Stronger taps", options.strongHaptics) { update(options.copy(strongHaptics = it)) }
                GlassListRow(
                    title = "Test haptics", showDisclosure = false,
                    onClick = { feedback.performHapticFeedback(HapticFeedbackType.VirtualKey) },
                )
            }
        }
    }
    settingsGroup("navigation") {
        val feedback = LocalHapticFeedback.current
        GlassGroupedList {
            SettingSwitch("Group search with tabs", options.joinedSearch, false) {
                update(options.copy(joinedSearch = it))
            }
            SettingSwitch("Keep tabs expanded", options.fixedNavigation) { update(options.copy(fixedNavigation = it)) }
            GlassListRow("Reset appearance", showDisclosure = false, onClick = {
                if (options != GalleryOptions()) {
                    update(GalleryOptions())
                    feedback.performHapticFeedback(HapticFeedbackType.Confirm)
                }
            })
        }
    }
    settingsGroup("about") {
        GlassGroupedList {
            GlassListRow(
                Example.About.title, subtitle = Example.About.detail, systemName = "info.circle",
                onClick = openAbout, showTopSeparator = false,
            )
        }
    }
    settingsGroup("diffusion") {
        Diffusion(glass) { change(glass.copy(diffusion = it)) }
    }
    settingsGroup("renderers") { Renderers(openRune) }
}

@Composable
private fun Diffusion(glass: GlassSettings, commit: (Float) -> Unit) {
    // Only the preview and its controls follow the drag. Rebuild the shared
    // theme and write preferences once after release.
    var preview by remember(glass.diffusion) { mutableFloatStateOf(glass.diffusion) }
    val enabled = !glass.reducedTransparency
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GlassGroupedList {
            LiquidGlassHost(
                modifier = Modifier.fillMaxWidth().height(108.dp),
                settings = glass.copy(diffusion = preview),
                backdrop = { Wallpaper(false, LocalGlassColors.current.isDark) },
            ) {
                LiquidButton("Default", { commit(.5f) }, Modifier.align(Alignment.Center).width(130.dp),
                    enabled = enabled, size = GlassButtonSize.Medium)
            }
            GlassListRow("Diffusion", detail = "${(preview * 100).roundToInt()}%", showTopSeparator = false)
            LiquidSlider(
                value = preview, onValueChange = { preview = it }, track = diffusionTrack,
                modifier = Modifier.padding(horizontal = 14.dp).fillMaxWidth().height(52.dp)
                    .semantics { contentDescription = "Glass diffusion" },
                enabled = enabled, onValueChangeFinished = { commit(preview) },
                minimumValueContent = {
                    Endpoint("capsule.on.rectangle.liquid.glass", "Clear", enabled) { commit(0f) }
                },
                maximumValueContent = {
                    Endpoint("capsule.on.rectangle.fill", "Tinted", enabled) { commit(1f) }
                },
            )
        }
        Text(
            if (enabled) "Drag toward Clear or Tinted. Tap Default to return to 50%."
            else "Turn off Reduce transparency to adjust diffusion.",
            style = IosTypography.footnote, color = LocalGlassColors.current.secondaryContent,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
    }
}

@Composable
private fun Endpoint(name: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    val feedback = LocalHapticFeedback.current
    Box(
        Modifier.size(32.dp).clickable(enabled = enabled, role = Role.Button) {
            onClick()
            feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
        },
        contentAlignment = Alignment.Center,
    ) { SfIcon(name, label, size = 22.dp) }
}

@Composable
private fun Renderers(open: (Example) -> Unit) {
    GlassGroupedList {
        GlassListRow(
            Example.Rune.title, subtitle = Example.Rune.detail, systemName = "square.3.layers.3d",
            onClick = { open(Example.Rune) }, showTopSeparator = false,
        )
        GlassListRow(
            Example.Mixer.title, subtitle = Example.Mixer.detail, systemName = "slider.horizontal.3",
            onClick = { open(Example.Mixer) },
        )
    }
}
