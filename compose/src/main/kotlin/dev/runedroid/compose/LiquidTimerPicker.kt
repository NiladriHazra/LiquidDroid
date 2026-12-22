package dev.runedroid.compose

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.ui.GlasmioPickerComponent
import io.github.neoruaa.glasmio.ui.GlasmioPickerView
import java.text.NumberFormat
import java.time.Duration
import java.util.Locale

internal fun Duration.timerSeconds(): Int = seconds.coerceIn(0L, 86_399L).toInt()

internal fun replaceTimerRow(seconds: Int, column: Int, row: Int): Int = when (column) {
    0 -> row * 3600 + seconds % 3600
    1 -> seconds / 3600 * 3600 + row * 60 + seconds % 60
    2 -> seconds / 60 * 60 + row
    else -> error("Unknown timer column $column")
}

private class TimerLabels(private val locale: Locale) {
    private val numbers = NumberFormat.getIntegerInstance(locale)
    val hours = (0..23).map { numbers.format(it) }
    val minutesOrSeconds = (0..59).map { numbers.format(it) }
    val sample = numbers.format(88)
    private val units = listOf(MeasureUnit.HOUR, MeasureUnit.MINUTE, MeasureUnit.SECOND)
    private fun labels(width: MeasureFormat.FormatWidth): List<String> {
        val formatter = MeasureFormat.getInstance(locale, width)
        return units.map { formatter.getUnitDisplayName(it) }
    }
    private val wide = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE)
    val full = labels(MeasureFormat.FormatWidth.WIDE)
    fun hourUnit(hour: Int): String {
        // Keep ICU's plural form, including languages that put the number after the unit.
        val value = hours[hour]
        return wide.format(Measure(hour, MeasureUnit.HOUR))
            .removePrefix(value).removeSuffix(value).trim().ifEmpty { full.first() }
    }
    val short = labels(MeasureFormat.FormatWidth.SHORT)
    val narrow = labels(MeasureFormat.FormatWidth.NARROW)
}

private data class TimerUnit(val text: String, val width: Dp)

// Match the columns and gutter in GlasmioPickerView. Only the numbers turn under these labels.
private val wheelGap = 5.dp
private val unitGap = 5.dp

/**
 * Select a whole-second duration with independent hour, minute and second wheels. Values
 * outside 00:00:00 through 23:59:59 are clamped for display. Scrolling never carries
 * into a neighboring wheel. Use [LiquidCountdownPicker] for hours and minutes only.
 */
@Composable
public fun LiquidTimerPicker(
    duration: Duration,
    onDurationChange: (Duration) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val locale = LocalLocale.current.platformLocale
    val labels = remember(locale) { TimerLabels(locale) }
    val seconds = duration.timerSeconds()
    // Two flings may settle before the host recomposes. Merge both edits into the next
    // callback, then let the caller's value win even if it declined an edit.
    val pending = remember(seconds) { mutableIntStateOf(seconds) }
    if (pending.intValue != seconds) SideEffect { pending.intValue = seconds }

    val hour = seconds / 3600
    val hourUnit = remember(labels, hour) { labels.hourUnit(hour) }
    val wheels = listOf(
        GlasmioPickerComponent(labels.hours, hour, labels.full[0]),
        GlasmioPickerComponent(labels.minutesOrSeconds, seconds / 60 % 60, labels.full[1]),
        GlasmioPickerComponent(labels.minutesOrSeconds, seconds % 60, labels.full[2]),
    )
    val ink = GlasmioTheme.colors.content
    val numberStyle = IosTypography.title3.copy(fontFeatureSettings = "'tnum' 1")
    val unitStyle = IosTypography.body.copy(fontWeight = FontWeight.SemiBold)
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()

    BoxWithConstraints(modifier.width(320.dp)) {
        val wheelWidth = (maxWidth - wheelGap * 2) / 3
        val sample = remember(measurer, labels, numberStyle) {
            measurer.measure(labels.sample, numberStyle, softWrap = false).size
        }
        val numberWidth = with(density) { sample.width.toDp() } + 2.dp
        val rowHeight = maxOf(36.dp, with(density) { sample.height.toDp() } + 6.dp)
        val units = remember(measurer, density, wheelWidth, numberWidth, labels, hourUnit, unitStyle) {
            List(3) { index ->
                val preferred = if (index == 0) hourUnit else labels.short[index]
                val options = listOf(preferred, labels.short[index], labels.narrow[index]).distinct()
                options.map { text ->
                    val size = measurer.measure(text, unitStyle, softWrap = false).size
                    TimerUnit(text, with(density) { size.width.toDp() })
                }.let { sizes ->
                    sizes.firstOrNull { numberWidth + unitGap + it.width + 16.dp <= wheelWidth } ?: sizes.last()
                }
            }
        }
        val inline = units.all { numberWidth + unitGap + it.width + 16.dp <= wheelWidth }
        val unitInk = if (enabled) ink else ink.copy(alpha = ink.alpha * .4f)
        Column {
            if (!inline) TimerUnits(units, 0.dp, unitStyle, unitInk)
            Box {
                GlasmioPickerView(
                    components = wheels,
                    onSelectedRowChange = { column, row ->
                        val next = replaceTimerRow(pending.intValue, column, row)
                        pending.intValue = next
                        onDurationChange(Duration.ofSeconds(next.toLong()))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    rowHeight = rowHeight,
                    visibleRowCount = if (rowHeight > 40.dp) 5 else 7,
                ) { column, _, label ->
                    val inset = if (inline) units[column].width + unitGap else 0.dp
                    Text(
                        label, modifier = Modifier.padding(end = inset),
                        style = numberStyle, color = ink, maxLines = 1,
                    )
                }
                if (inline) {
                    TimerUnits(units, numberWidth + unitGap, unitStyle, unitInk, Modifier.align(Alignment.Center))
                }
            }
        }
    }
}

@Composable
private fun TimerUnits(
    units: List<TimerUnit>,
    inset: Dp,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    // Each underlying wheel already exposes its full localized name and adjustable value.
    Row(
        modifier.fillMaxWidth().clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(wheelGap),
    ) {
        units.forEach { unit ->
            Box(Modifier.weight(1f).padding(start = inset), contentAlignment = Alignment.Center) {
                Text(unit.text, style = style, color = color, maxLines = 1)
            }
        }
    }
}
