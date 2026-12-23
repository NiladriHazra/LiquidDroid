package dev.runedroid.gallery.components

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.LiquidSelect
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList as GlassGroupedList
import dev.liquiddroid.compose.LiquidIconButton
import io.github.neoruaa.glasmio.ui.GlasmioListRow as GlassListRow
import io.github.neoruaa.glasmio.ui.GlasmioTextField as GlassTextField
import java.text.NumberFormat

internal data class RecentTimer(val seconds: Long, val label: String, val feedback: Boolean)

private val recentSaver = listSaver<List<RecentTimer>, Any>(
    save = { entries -> entries.flatMap { listOf(it.seconds, it.label, it.feedback) } },
    restore = { entries -> entries.chunked(3).map { RecentTimer(it[0] as Long, it[1] as String, it[2] as Boolean) } },
)

@Composable
internal fun rememberTimerHistory() = rememberSaveable(stateSaver = recentSaver) {
    mutableStateOf(emptyList<RecentTimer>())
}

@Composable
internal fun TimerFields(label: String, setLabel: (String) -> Unit, feedback: Boolean, setFeedback: (Boolean) -> Unit) {
    val focus = LocalFocusManager.current
    GlassGroupedList {
        GlassTextField(
            value = label, onValueChange = { if (it.length <= 80) setLabel(it) }, placeholder = "Label",
            modifier = Modifier.semantics { contentDescription = "Timer label" },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        )
        CompactPickerRow("When Timer Ends", first = false) {
            LiquidSelect(
                selected = feedback, items = listOf(true, false), onSelected = setFeedback,
                label = { if (it) "Haptic" else "Silent" },
            )
        }
    }
}

private val presetMinutes = listOf(1, 2, 3, 4, 5, 10, 15, 20, 30, 45, 60)

@Composable
internal fun TimerShortcuts(recents: List<RecentTimer>, onPreset: (Long) -> Unit, onRecent: (RecentTimer) -> Unit) {
    val colors = LocalGlassColors.current
    val locale = LocalLocale.current.platformLocale
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val duration = remember(locale) { MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE) }
    val short = remember(locale) {
        MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT)
            .getUnitDisplayName(MeasureUnit.MINUTE).uppercase(locale)
    }
    TimerHeading("Presets")
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val diameter = ((maxWidth - 36.dp) / 4).coerceIn(68.dp * scale, 88.dp * scale)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(presetMinutes, key = { it }) { minutes ->
                val spoken = remember(locale, minutes) { duration.format(Measure(minutes, MeasureUnit.MINUTE)) }
                val digits = remember(locale, minutes) { numbers.format(minutes) }
                LiquidIconButton(
                    onClick = { onPreset(minutes * 60L) }, size = diameter,
                    modifier = Modifier.semantics { contentDescription = "Start $spoken" },
                ) {
                    Column(Modifier.clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(digits, style = IosTypography.title2, color = colors.content)
                        Text(
                            short, style = IosTypography.footnote, maxLines = 1,
                            color = if (colors.isDark) Color(0xFFFF9F0A) else Color(0xFF9C4600),
                        )
                    }
                }
            }
        }
    }
    if (recents.isNotEmpty()) {
        val feedback = LocalHapticFeedback.current
        TimerHeading("Recents")
        GlassGroupedList {
            recents.forEachIndexed { index, timer ->
                GlassListRow(
                    titleContent = {
                        Text(
                            timerDigits(timer.seconds), style = IosTypography.title1,
                            color = colors.content, fontWeight = FontWeight.Light,
                        )
                    },
                    subtitleContent = timer.label.takeIf { it.isNotBlank() }?.let { text ->
                        @Composable { Text(text, style = IosTypography.subheadline, color = colors.secondaryContent) }
                    },
                    showTopSeparator = index != 0,
                    onClick = {
                        onRecent(timer)
                        feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    },
                    trailing = {
                        SfIcon(
                            "play.fill", "Start timer", size = 20.dp,
                            tint = if (colors.isDark) Color(0xFF30D158) else Color(0xFF116D31),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun TimerHeading(label: String) {
    Text(
        label, modifier = Modifier.padding(top = 18.dp, bottom = 12.dp).semantics { heading() },
        style = IosTypography.title3, color = LocalGlassColors.current.content, fontWeight = FontWeight.SemiBold,
    )
}
