package dev.runedroid.gallery.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassButtonSize
import dev.liquiddroid.compose.GlassSliderStyle
import dev.liquiddroid.compose.GlassTrack
import dev.liquiddroid.compose.LiquidButton
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.liquiddroid.compose.LiquidSegments
import dev.liquiddroid.compose.LiquidSlider
import dev.liquiddroid.compose.LiquidSwitch
import dev.runedroid.gallery.LocalPageVisible
import dev.liquiddroid.liquid.ButtonStyle
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.R.drawable.glasmio_adaptive_audio as adaptiveAudioIcon
import io.github.neoruaa.glasmio.icons.R.drawable.glasmio_listening_anc as noiseCancellationIcon
import io.github.neoruaa.glasmio.icons.R.drawable.glasmio_listening_off as listeningOffIcon
import io.github.neoruaa.glasmio.icons.R.drawable.glasmio_listening_transparency as transparencyIcon
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList as GlassGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow as GlassListRow
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val sections = listOf(0 to "Levels", 1 to "Listening", 2 to "Count-in")
private val steps = GlassTrack(numberOfTicks = 5, allowsTickValuesOnly = true)
private val magnets = steps.copy(allowsTickValuesOnly = false)
private val panTrack = magnets.copy(
    neutralValue = .5f,
    ticks = magnets.ticks.drop(1).dropLast(1),
)

@Composable
internal fun MixerSettings() {
    val feedback = LocalHapticFeedback.current
    var open by rememberSaveable { mutableStateOf(false) }
    var enabled by rememberSaveable { mutableStateOf(true) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val sectionsState = rememberSaveableStateHolder()
    GlassGroupedList {
        GlassListRow(
            title = "Mixer settings",
            subtitle = if (open) null else "Levels, listening modes and count-in",
            modifier = Modifier.semantics { stateDescription = if (open) "Expanded" else "Collapsed" },
            onClick = {
                open = !open
                feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
            },
            showTopSeparator = false,
            trailing = { SfIcon(if (open) "chevron.up" else "chevron.down", null, size = 15.dp) },
        )
        if (open) {
            GlassListRow("Enable controls", trailing = {
                LiquidSwitch(enabled, { enabled = it }, Modifier.semantics { contentDescription = "Enable controls" })
            })
        }
    }
    if (!open) return
    LiquidSegments(sections, tab, { tab = it }, Modifier.fillMaxWidth())
    // Keep one live set of lenses per profile and restore values when switching sections.
    sectionsState.SaveableStateProvider(tab) {
        when (tab) {
            0 -> Equalizer(enabled)
            1 -> ListeningMode(enabled)
            else -> CountIn(enabled)
        }
    }
}

@Composable
private fun Equalizer(enabled: Boolean) {
    GlassGroupedList {
        Level("Gain", .68f, enabled, symbols = true, first = true)
        Level("Bass", .5f, enabled, track = steps)
        Level("Treble", .75f, enabled, track = steps, symbols = true)
        Level("Presence", .42f, enabled, track = magnets, symbols = true)
        Pan(enabled)
    }
}

@Composable
private fun Level(
    label: String, initial: Float, enabled: Boolean, track: GlassTrack? = null,
    symbols: Boolean = false, first: Boolean = false,
) {
    var value by rememberSaveable { mutableFloatStateOf(initial) }
    GlassListRow(
        title = label,
        detail = "${(value * 100).roundToInt()}%",
        enabled = enabled,
        showTopSeparator = !first,
        adjustment = {
            LiquidSlider(
                value = value,
                onValueChange = { value = it },
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
                enabled = enabled,
                track = track,
                minimumValueContent = if (symbols) { { Speaker(false) } } else null,
                maximumValueContent = if (symbols) { { Speaker(true) } } else null,
            )
        },
    )
}

@Composable
private fun Speaker(loud: Boolean) {
    SfIcon(
        if (loud) "speaker.wave.3" else "speaker", null, size = 22.dp,
        tint = LocalGlassColors.current.secondaryContent, weight = FontWeight.Medium,
    )
}

@Composable
private fun Pan(enabled: Boolean) {
    var value by rememberSaveable { mutableFloatStateOf(0f) }
    val offset = (value * 100).roundToInt()
    GlassListRow(
        title = "Pan",
        detail = when {
            offset < 0 -> "Left ${-offset}%"
            offset > 0 -> "Right $offset%"
            else -> "Center"
        },
        enabled = enabled,
        adjustment = {
            LiquidSlider(
                value = value, onValueChange = { value = it },
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Pan" },
                valueRange = -1f..1f, enabled = enabled, track = panTrack,
                sliderStyle = GlassSliderStyle.Thumbless,
            )
        },
    )
}

private val monitorLevels = listOf(0 to "Mute", 1 to "Quiet", 2 to "Medium", 3 to "Loud")
private val modes = listOf(0 to "Off", 1 to "Ambient", 2 to "Adaptive", 3 to "Isolate")
private val adaptiveLevels = listOf("More sound", "Balanced", "Less sound")

@Composable
private fun ListeningMode(enabled: Boolean) {
    var volume by rememberSaveable { mutableIntStateOf(2) }
    var mode by rememberSaveable { mutableIntStateOf(2) }
    var strength by rememberSaveable { mutableFloatStateOf(.5f) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        LiquidSegments(
            items = monitorLevels, selected = volume, onSelected = { volume = it },
            enabled = enabled, modifier = Modifier.fillMaxWidth(), height = 50.dp,
            itemContent = { level, _ ->
                val speaker = when (level) {
                    0 -> "speaker.slash.fill"
                    1 -> "speaker.wave.1.fill"
                    2 -> "speaker.wave.2.fill"
                    else -> "speaker.wave.3.fill"
                }
                SfIcon(speaker, null, size = 25.dp)
            },
        )
        LiquidSegments(
            items = modes, selected = mode, onSelected = { mode = it },
            enabled = enabled, modifier = Modifier.fillMaxWidth(),
            adaptiveItem = 2, adaptiveValue = strength, onAdaptiveValueChange = { strength = it },
            hiddenItems = if (mode == 2) setOf(0) else emptySet(),
            showLabels = true, adaptiveLabels = adaptiveLevels,
            itemContent = { item, _ -> ListeningIcon(item) },
        )
    }
}

@Composable
private fun ListeningIcon(mode: Int) {
    val artwork = when (mode) {
        0 -> listeningOffIcon
        1 -> transparencyIcon
        2 -> adaptiveAudioIcon
        else -> noiseCancellationIcon
    }
    val palette = LocalGlassColors.current
    // The crossed-out mode is two-tone. Invert both inks, preserving its alpha.
    val filter = remember(mode, palette.content, palette.isDark) {
        when {
            mode != 0 -> ColorFilter.tint(palette.content)
            !palette.isDark -> null
            else -> ColorFilter.colorMatrix(ColorMatrix().apply {
                for (channel in 0..2) {
                    this[channel, channel] = -1f
                    this[channel, 4] = 255f
                }
            })
        }
    }
    Image(painterResource(artwork), contentDescription = null, modifier = Modifier.size(30.dp), colorFilter = filter)
}

@Composable
private fun CountIn(enabled: Boolean) {
    var beats by rememberSaveable { mutableIntStateOf(4) }
    var beat by remember { mutableIntStateOf(0) }
    val active = LocalPageVisible.current && enabled
    val running = beat > 0
    LaunchedEffect(active, running) {
        if (active && running) {
            // Visual count-in at 120 BPM. Navigation cancels this transient preview.
            for (index in 1..beats) {
                beat = index
                delay(500)
            }
        }
        beat = 0
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassGroupedList {
            GlassListRow("Beats", detail = if (running) "$beat of $beats" else "$beats", showTopSeparator = false)
        }
        Row(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassButtonSize.entries.forEach { size ->
                val count = when (size) {
                    GlassButtonSize.Small -> 3
                    GlassButtonSize.Medium -> 4
                    GlassButtonSize.Large -> 6
                }
                LiquidButton(
                    onClick = { beats = count }, enabled = enabled && !running, size = size,
                    modifier = Modifier.semantics { contentDescription = "$count beats" },
                ) { Text(count.toString()) }
            }
        }
        LiquidButton(
            onClick = { beat = 1 }, enabled = enabled, loading = running, size = GlassButtonSize.Large,
            style = ButtonStyle.Prominent, modifier = Modifier.fillMaxWidth().semantics {
                if (running) contentDescription = "Counting beat $beat of $beats"
            },
        ) { Text("Start count-in") }
        LiquidButton(
            onClick = { beat = 0 }, destructive = true, enabled = enabled && running,
            size = GlassButtonSize.Large, modifier = Modifier.fillMaxWidth(),
        ) { Text("Cancel") }
        LiquidButton(
            onClick = { beat = 0; beats = 4 }, enabled = enabled, destructive = true,
            size = GlassButtonSize.Large, style = ButtonStyle.Prominent, modifier = Modifier.fillMaxWidth(),
        ) { Text("Reset count-in") }
    }
}
