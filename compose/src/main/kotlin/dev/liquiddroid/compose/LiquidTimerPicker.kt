package dev.liquiddroid.compose

import android.icu.text.DateTimePatternGenerator
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme as GlassTheme
import io.github.neoruaa.glasmio.core.IosTypography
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

private class TimerLabels(private val locale: Locale, interval: Int) {
    private val numbers = NumberFormat.getIntegerInstance(locale)
    val hours = (0..23).map { numbers.format(it) }
    val minutes = (0..59 step interval).map { numbers.format(it) }
    val sample = numbers.format(88)
    private val units = listOf(MeasureUnit.HOUR, MeasureUnit.MINUTE, MeasureUnit.SECOND)
    private fun labels(width: MeasureFormat.FormatWidth): List<String> {
        val formatter = MeasureFormat.getInstance(locale, width)
        return units.map { formatter.getUnitDisplayName(it) }
    }
    private val wide = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE)
    val full by lazy(LazyThreadSafetyMode.NONE) { units.map { wide.getUnitDisplayName(it) } }
    val short = if (locale.language == "en") listOf("hr", "min", "sec") else labels(MeasureFormat.FormatWidth.SHORT)
    val narrow by lazy(LazyThreadSafetyMode.NONE) { labels(MeasureFormat.FormatWidth.NARROW) }
    val countdownNames by lazy(LazyThreadSafetyMode.NONE) {
        val generator = DateTimePatternGenerator.getInstance(ULocale.forLocale(locale))
        listOf(DateTimePatternGenerator.HOUR, DateTimePatternGenerator.MINUTE).map(generator::getAppendItemName)
    }
    fun hourUnit(hour: Int): String {
        val value = hours[hour]
        return wide.format(Measure(hour, MeasureUnit.HOUR))
            .removePrefix(value).removeSuffix(value).trim().ifEmpty { full.first() }
    }
}

private data class TimerUnit(val text: String, val width: Dp)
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
    DurationPicker(duration, onDurationChange, modifier, 1, LocalLocale.current.platformLocale, enabled, seconds = true)
}

@Composable
internal fun DurationPicker(
    duration: Duration,
    onDurationChange: (Duration) -> Unit,
    modifier: Modifier,
    minuteInterval: Int,
    locale: Locale,
    enabled: Boolean,
    seconds: Boolean,
) {
    require(minuteInterval in 1..30 && 60 % minuteInterval == 0) { "Minute interval must divide 60 and be in 1..30." }
    val labels = remember(locale, minuteInterval) { TimerLabels(locale, minuteInterval) }
    val step = if (seconds) 1 else minuteInterval * 60
    val total = duration.timerSeconds() / step * step
    // Merge independent flings settling in the same frame, then honor the owner's value.
    val pending = remember(total) { mutableIntStateOf(total) }
    if (pending.intValue != total) SideEffect { pending.intValue = total }
    val hour = total / 3600
    val hourUnit = remember(labels, hour) { labels.hourUnit(hour) }
    val wheels = remember(labels, total, seconds) {
        val names = if (seconds) labels.full else labels.countdownNames
        buildList {
            add(GlassWheelColumn(labels.hours, hour, names[0]))
            add(GlassWheelColumn(labels.minutes, total / 60 % 60 / minuteInterval, names[1]))
            if (seconds) add(GlassWheelColumn(labels.minutes, total % 60, names[2]))
        }
    }
    val ink = GlassTheme.colors.content
    val numberStyle = wheelNumberStyle()
    val unitStyle = IosTypography.body.copy(fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    Box(modifier, contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.width(320.dp)) {
            val wheelWidth = (maxWidth - PickerGutter.dp * (wheels.size - 1)) / wheels.size
            val numberWidth = remember(measurer, density, labels, numberStyle) {
                val sample = measurer.measure(labels.sample, numberStyle, softWrap = false)
                with(density) { sample.size.width.toDp() } + 1.dp
            }
            val units = remember(measurer, density, wheelWidth, numberWidth, labels, hourUnit, unitStyle, seconds) {
                fun measure(text: String): TimerUnit {
                    val size = measurer.measure(text, unitStyle, softWrap = false).size
                    return TimerUnit(text, with(density) { size.width.toDp() })
                }
                val available = wheelWidth - numberWidth - unitGap - 12.dp
                List(wheels.size) { index ->
                    // Stop at the first fitting unit. Most screens never need the
                    // narrow ICU forms or a second text layout for minutes/seconds.
                    if (index == 0 && hourUnit != labels.short[index]) {
                        val longUnit = measure(hourUnit)
                        if (longUnit.width <= available) return@List longUnit
                    }
                    val compact = measure(labels.short[index])
                    if (compact.width <= available) compact else measure(labels.narrow[index])
                }
            }
            val inline = units.all { numberWidth + unitGap + it.width + 12.dp <= wheelWidth }
            val unitInk = if (enabled) ink else ink.copy(alpha = ink.alpha * .4f)
            Column {
                if (!inline) TimerUnits(units, null, unitStyle, unitInk)
                PickerWheelFrame(
                    components = wheels,
                    onSelect = { column, row ->
                        val value = if (column == 1) row * minuteInterval else row
                        val next = replaceTimerRow(pending.intValue, column, value)
                        pending.intValue = next
                        onDurationChange(Duration.ofSeconds(next.toLong()))
                    },
                    enabled = enabled,
                    overlay = {
                        if (inline) TimerUnits(units, numberWidth, unitStyle, unitInk)
                    },
                ) { column, label ->
                    val unit = units[column]
                    val reserve = if (inline) unit.width + unitGap else 0.dp
                    Box(Modifier.fillMaxWidth(), contentAlignment = alignment(column, inline && !seconds)) {
                        Text(
                            label, modifier = Modifier.width(numberWidth + reserve).padding(end = reserve),
                            style = numberStyle, color = ink, maxLines = 1, textAlign = TextAlign.End,
                        )
                    }
                }
            }
        }
    }
}

private fun alignment(index: Int, paired: Boolean) = when {
    !paired -> Alignment.Center
    index == 0 -> Alignment.CenterEnd
    else -> Alignment.CenterStart
}

@Composable
private fun TimerUnits(units: List<TimerUnit>, numberWidth: Dp?, style: TextStyle, color: Color) {
    // The wheel owns its adjustable semantics. These unit labels stay put as numbers turn.
    Row(
        Modifier.fillMaxWidth().clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(PickerGutter.dp),
    ) {
        units.forEachIndexed { index, unit ->
            Box(
                Modifier.weight(1f).padding(horizontal = PickerRowInset.dp),
                contentAlignment = alignment(index, numberWidth != null && units.size == 2),
            ) {
                val inset = if (numberWidth == null) 0.dp else numberWidth + unitGap
                Text(
                    unit.text, modifier = Modifier.padding(start = inset).offset(y = 2.dp),
                    style = style, color = color, maxLines = 1,
                )
            }
        }
    }
}
