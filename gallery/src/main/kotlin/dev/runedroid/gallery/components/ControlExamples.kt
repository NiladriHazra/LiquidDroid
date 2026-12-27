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
import dev.liquiddroid.compose.GlassTrack
import dev.liquiddroid.compose.LiquidAdaptiveSlider
import dev.liquiddroid.compose.LiquidSegments
import dev.liquiddroid.compose.LiquidSlider
import dev.liquiddroid.compose.LiquidStepper
import dev.liquiddroid.compose.LiquidSwitch
import dev.runedroid.gallery.LocalPageVisible
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.ui.GlasmioActivityIndicator as GlassActivityIndicator
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList as GlassGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow as GlassListRow
import io.github.neoruaa.glasmio.ui.GlasmioPageControl as GlassPageControl
import io.github.neoruaa.glasmio.ui.GlasmioProgressView as GlassProgressView
import io.github.neoruaa.glasmio.ui.GlasmioTextField as GlassTextField
import dev.liquiddroid.compose.LiquidVolumeSlider
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import kotlin.math.roundToInt

private val profiles = listOf("清晨", "专注", "傍晚")
private val rooms = listOf(0 to "录音棚", 1 to "大厅", 2 to "现场")
private val isolationLevels = listOf("环境", "自动", "人声")
private val balanceStops = GlassTrack(numberOfTicks = 9, neutralValue = 0.5f)

@Composable
fun ControlExamples() {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val savedProfiles = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    val feedback = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                profiles[page],
                modifier = Modifier.weight(1f).semantics { heading() },
                color = LocalGlassColors.current.content,
                style = IosTypography.title2,
            )
            GlassPageControl(
                numberOfPages = profiles.size,
                currentPage = page,
                onPageChange = {
                    if (page != it) {
                        focus.clearFocus()
                        page = it
                        feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                },
                modifier = Modifier.semantics { contentDescription = "声音配置" },
            )
        }
        savedProfiles.SaveableStateProvider(page) { ProfileControls(page) }
    }
}

@Composable
private fun ProfileControls(page: Int) {
    val focus = LocalFocusManager.current
    var spatial by rememberSaveable { mutableStateOf(page != 1) }
    var tracking by rememberSaveable { mutableStateOf(page == 0) }
    var seconds by rememberSaveable { mutableIntStateOf(3 + page) }
    var name by rememberSaveable { mutableStateOf("") }
    var room by rememberSaveable { mutableIntStateOf(page) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(22.dp)) {
        GlassGroupedList {
            GlassListRow(
                title = "空间音频",
                showTopSeparator = false,
                trailing = {
                    LiquidSwitch(
                        checked = spatial,
                        onCheckedChange = { spatial = it },
                        modifier = Modifier.semantics { contentDescription = "空间音频" },
                    )
                },
            )
            GlassListRow(
                title = "头部追踪",
                enabled = spatial,
                trailing = {
                    LiquidSwitch(
                        checked = spatial && tracking,
                        onCheckedChange = { tracking = it },
                        enabled = spatial,
                        modifier = Modifier.semantics { contentDescription = "头部追踪" },
                    )
                },
            )
            GlassListRow(
                title = "淡入淡出 · $seconds 秒",
                trailing = {
                    LiquidStepper(
                        value = seconds, onValueChange = { seconds = it }, range = 1..12,
                        decreaseContentDescription = "缩短淡入淡出",
                        increaseContentDescription = "延长淡入淡出",
                    )
                },
            )
            GlassTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = "预设名称",
                modifier = Modifier.semantics { contentDescription = "预设名称" },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            )
        }
        ControlSection("房间") {
            LiquidSegments(
                items = rooms,
                selected = room,
                onSelected = { room = it },
                modifier = Modifier.fillMaxWidth(),
                height = 36.dp,
            )
        }
        MixerSliders(page)
        FadePreview(name.ifBlank { profiles[page] }, seconds)
        MixerSettings()
    }
}

@Composable
private fun MixerSliders(page: Int) {
    var reverb by rememberSaveable { mutableFloatStateOf(0.45f - page * 0.1f) }
    var volume by rememberSaveable { mutableFloatStateOf(0.65f - page * 0.15f) }
    var isolation by rememberSaveable { mutableFloatStateOf(if (page == 1) 1f else 0.5f) }
    var balance by rememberSaveable { mutableFloatStateOf(0.5f) }
    ControlSection("混响", { "${(reverb * 100).roundToInt()}%" }) {
        GlassGroupedList {
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                LiquidSlider(
                    value = reverb,
                    onValueChange = { reverb = it },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "混响" },
                    isContinuous = true,
                )
            }
        }
    }
    ControlSection("音量", { "${(volume * 100).roundToInt()}%" }) {
        LiquidVolumeSlider(
            value = volume,
            onValueChange = { volume = it },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "音量" },
        )
    }
    ControlSection("人声隔离") {
        LiquidAdaptiveSlider(
            value = isolation,
            onValueChange = { isolation = it },
            labels = isolationLevels,
            showLabels = true,
            discrete = true,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "人声隔离" },
        )
    }
    ControlSection("左右平衡", {
        val offset = ((balance - 0.5f) * 200).roundToInt()
        when {
            offset < 0 -> "偏左 ${-offset}%"
            offset > 0 -> "偏右 $offset%"
            else -> "居中"
        }
    }) {
        GlassGroupedList {
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                LiquidSlider(
                    value = balance,
                    onValueChange = { balance = it },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "左右平衡" },
                    track = balanceStops,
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
    val visible = LocalPageVisible.current
    LaunchedEffect(visible, running, seconds) {
        if (!running || !visible) return@LaunchedEffect
        val start = withFrameNanos { it }
        val initial = elapsed
        while (elapsed < 1f) {
            val delta = withFrameNanos { it } - start
            // A reset or skip can land before the effect is cancelled on the next frame.
            if (!running) return@LaunchedEffect
            elapsed = (initial + delta / (seconds * 1_000_000_000.0)).toFloat().coerceIn(0f, 1f)
        }
        running = false
    }
    ControlSection("淡入淡出预览", { "$seconds 秒" }) {
        GlassGroupedList {
            GlassListRow(
                title = name,
                showTopSeparator = false,
                trailing = { if (running) GlassActivityIndicator(size = 20.dp) },
            )
            GlassProgressView(
                progress = elapsed,
                animated = false,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp)
                    .semantics { contentDescription = "淡入淡出进度" },
            )
        }
        FadePlaybackActions(
            running = running,
            started = elapsed > 0f,
            finished = elapsed >= 1f,
            onReset = {
                running = false
                elapsed = 0f
            },
            onToggle = {
                if (elapsed >= 1f) elapsed = 0f
                running = !running
            },
            onFinish = {
                running = false
                elapsed = 1f
            },
        )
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
