package dev.runedroid.gallery.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioActivityIndicator
import io.github.neoruaa.glasmio.ui.GlasmioAdaptiveSlider
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioPageControl
import io.github.neoruaa.glasmio.ui.GlasmioProgressView
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.GlasmioSlider
import io.github.neoruaa.glasmio.ui.GlasmioSliderTrackConfiguration
import io.github.neoruaa.glasmio.ui.GlasmioStepper
import io.github.neoruaa.glasmio.ui.GlasmioSwitch
import io.github.neoruaa.glasmio.ui.GlasmioTextField
import io.github.neoruaa.glasmio.ui.GlasmioVolumeSlider
import kotlin.math.roundToInt

private val profiles = listOf("Morning", "Focus", "Evening")
private val rooms = listOf(0 to "Studio", 1 to "Hall", 2 to "Live")
private val isolationLevels = listOf("Ambient", "Auto", "Voice")
private val balanceStops = GlasmioSliderTrackConfiguration(numberOfTicks = 9, neutralValue = 0.5f)

@Composable
fun ControlExamples() {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val savedProfiles = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                profiles[page],
                modifier = Modifier.weight(1f).semantics { heading() },
                color = LocalGlassColors.current.content,
                style = IosTypography.title2,
            )
            GlasmioPageControl(
                numberOfPages = profiles.size,
                currentPage = page,
                onPageChange = { focus.clearFocus(); page = it },
                modifier = Modifier.semantics { contentDescription = "Sound profile" },
            )
        }
        savedProfiles.SaveableStateProvider(page) { ProfileControls(page) }
    }
}

@Composable
private fun ProfileControls(page: Int) {
    val backdrop = LocalGlassBackdrop.current
    val focus = LocalFocusManager.current
    var spatial by rememberSaveable { mutableStateOf(page != 1) }
    var tracking by rememberSaveable { mutableStateOf(page == 0) }
    var seconds by rememberSaveable { mutableIntStateOf(3 + page) }
    var name by rememberSaveable { mutableStateOf("") }
    var room by rememberSaveable { mutableIntStateOf(page) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(22.dp)) {
        GlasmioGroupedList {
            GlasmioListRow(
                title = "Spatial audio",
                showTopSeparator = false,
                trailing = {
                    GlasmioSwitch(
                        checked = spatial,
                        onCheckedChange = { spatial = it },
                        backdrop = backdrop,
                        modifier = Modifier.semantics { contentDescription = "Spatial audio" },
                    )
                },
            )
            GlasmioListRow(
                title = "Head tracking",
                enabled = spatial,
                trailing = {
                    GlasmioSwitch(
                        checked = spatial && tracking,
                        onCheckedChange = { tracking = it },
                        enabled = spatial,
                        backdrop = backdrop,
                        modifier = Modifier.semantics { contentDescription = "Head tracking" },
                    )
                },
            )
            GlasmioListRow(
                title = "Fade · $seconds s",
                trailing = {
                    GlasmioStepper(
                        value = seconds, onValueChange = { seconds = it }, range = 1..12,
                        decreaseContentDescription = "Shorten fade",
                        increaseContentDescription = "Lengthen fade",
                    )
                },
            )
            GlasmioTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = "Preset name",
                modifier = Modifier.semantics { contentDescription = "Preset name" },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            )
        }
        ControlSection("Room") {
            GlasmioSegmentedControl(
                items = rooms,
                selected = room,
                onSelected = { room = it },
                modifier = Modifier.fillMaxWidth(),
                backdrop = backdrop,
                height = 36.dp,
            )
        }
        MixerSliders(page)
        FadePreview(name.ifBlank { profiles[page] }, seconds)
    }
}

@Composable
private fun MixerSliders(page: Int) {
    val backdrop = LocalGlassBackdrop.current
    var reverb by rememberSaveable { mutableFloatStateOf(0.45f - page * 0.1f) }
    var volume by rememberSaveable { mutableFloatStateOf(0.65f - page * 0.15f) }
    var isolation by rememberSaveable { mutableFloatStateOf(if (page == 1) 1f else 0.5f) }
    var balance by rememberSaveable { mutableFloatStateOf(0.5f) }
    ControlSection("Reverb", { "${(reverb * 100).roundToInt()}%" }) {
        GlasmioGroupedList {
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                GlasmioSlider(
                    value = reverb,
                    onValueChange = { reverb = it },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Reverb" },
                    backdrop = backdrop,
                    isContinuous = true,
                )
            }
        }
    }
    ControlSection("Volume", { "${(volume * 100).roundToInt()}%" }) {
        GlasmioVolumeSlider(
            value = volume,
            onValueChange = { volume = it },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Volume" },
        )
    }
    ControlSection("Voice isolation") {
        GlasmioAdaptiveSlider(
            value = isolation,
            onValueChange = { isolation = it },
            backdrop = backdrop,
            labels = isolationLevels,
            showLabels = true,
            discrete = true,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Voice isolation" },
        )
    }
    ControlSection("Balance", {
        val offset = ((balance - 0.5f) * 200).roundToInt()
        when {
            offset < 0 -> "Left ${-offset}%"
            offset > 0 -> "Right $offset%"
            else -> "Center"
        }
    }) {
        GlasmioGroupedList {
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                GlasmioSlider(
                    value = balance,
                    onValueChange = { balance = it },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Balance" },
                    trackConfiguration = balanceStops,
                    backdrop = backdrop,
                )
            }
        }
    }
}

@Composable
private fun FadePreview(name: String, seconds: Int) {
    var running by rememberSaveable(seconds) { mutableStateOf(false) }
    var elapsed by rememberSaveable(seconds) { mutableFloatStateOf(0f) }
    // Only this preview requests frames. Unmounting a profile pauses its clock.
    LaunchedEffect(running, seconds) {
        if (!running) return@LaunchedEffect
        val start = withFrameNanos { it }
        val initial = elapsed
        while (elapsed < 1f) {
            val delta = withFrameNanos { it } - start
            elapsed = (initial + delta / (seconds * 1_000_000_000.0)).toFloat().coerceIn(0f, 1f)
        }
        running = false
    }
    ControlSection("Fade preview", { "$seconds s" }) {
        GlasmioGroupedList {
            GlasmioListRow(
                title = name,
                showTopSeparator = false,
                trailing = { if (running) GlasmioActivityIndicator(size = 20.dp) },
            )
            GlasmioProgressView(
                progress = elapsed,
                animated = false,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp)
                    .semantics { contentDescription = "Fade progress" },
            )
        }
        GlasmioButton(
            onClick = {
                if (elapsed >= 1f) elapsed = 0f
                running = !running
            },
            modifier = Modifier.fillMaxWidth(),
            size = GlasmioButtonSize.Large,
            emphasis = GlassEmphasis.Prominent,
        ) {
            Text(when {
                running -> "Pause"
                elapsed >= 1f -> "Replay fade"
                elapsed > 0f -> "Resume"
                else -> "Preview fade"
            })
        }
    }
}

@Composable
private fun ControlSection(
    title: String,
    detail: (() -> String)? = null,
    content: @Composable () -> Unit,
) {
    val colors = LocalGlassColors.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = IosTypography.headline, color = colors.content)
            if (detail != null) Text(detail(), style = IosTypography.subheadline, color = colors.secondaryContent)
        }
        content()
    }
}
