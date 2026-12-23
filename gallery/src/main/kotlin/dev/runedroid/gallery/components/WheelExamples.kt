package dev.runedroid.gallery.components

import android.icu.text.DateTimePatternGenerator
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import android.text.format.DateFormat
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassWheelColumn
import dev.liquiddroid.compose.LiquidCountdownPicker
import dev.liquiddroid.compose.LiquidSelect
import dev.liquiddroid.compose.LiquidWheelPicker
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList as GlassGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow as GlassListRow
import java.time.Duration

@Composable
internal fun CountdownPicker() {
    var minutes by rememberSaveable { mutableLongStateOf(30L) }
    var interval by rememberSaveable { mutableIntStateOf(1) }
    val locale = LocalLocale.current.platformLocale
    val short = remember(locale) { MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT) }
    GlassGroupedList {
        LiquidCountdownPicker(
            duration = Duration.ofMinutes(minutes), onDurationChange = { minutes = it.toMinutes() },
            modifier = Modifier.fillMaxWidth().padding(vertical = 15.dp), minuteInterval = interval,
        )
    }
    GlassGroupedList(Modifier.padding(top = 20.dp)) {
        CompactPickerRow("Minute interval") {
            LiquidSelect(
                selected = interval, items = listOf(1, 5, 10, 15, 30),
                onSelected = { step ->
                    interval = step
                    minutes -= minutes % step
                },
                label = { short.format(Measure(it, MeasureUnit.MINUTE)) },
            )
        }
    }
}

/** A two-component custom picker with independent winding and five-minute resolution. */
@Composable
internal fun DurationWheels() {
    val locale = LocalLocale.current.platformLocale
    val clock24 = DateFormat.is24HourFormat(LocalContext.current)
    val units = remember(locale) {
        val wide = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE)
        val short = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT)
        val names = DateTimePatternGenerator.getInstance(ULocale.forLocale(locale))
        listOf(
            GlassWheelColumn(
                labels = (0..11).map { wide.format(Measure(it, MeasureUnit.HOUR)) },
                selectedRow = 0,
                contentDescription = names.getAppendItemName(DateTimePatternGenerator.HOUR),
            ),
            GlassWheelColumn(
                labels = (0..55 step 5).map { short.format(Measure(it, MeasureUnit.MINUTE)) },
                selectedRow = 0,
                contentDescription = names.getAppendItemName(DateTimePatternGenerator.MINUTE),
            ),
        )
    }
    val start by rememberAppointment()
    var hours by rememberSaveable { mutableIntStateOf(1) }
    var fiveMinuteSteps by rememberSaveable { mutableIntStateOf(2) }
    val end = start.plusMinutes(hours * 60L + fiveMinuteSteps * 5L)
    val clock = if (clock24) "Hm" else "hm"
    val label = if (start.toLocalDate() == end.toLocalDate()) clock else "EEE$clock"
    GlassGroupedList {
        GlassListRow("Starts", detail = start.format(pickerFormat(clock)), showTopSeparator = false)
        LiquidWheelPicker(
            modifier = Modifier.fillMaxWidth(),
            components = listOf(units[0].copy(selectedRow = hours), units[1].copy(selectedRow = fiveMinuteSteps)),
            onSelectedRowChange = { column, row ->
                if (column == 0) hours = row else fiveMinuteSteps = row
            },
            rowHeight = 24.dp * LocalDensity.current.fontScale.coerceAtLeast(1f),
        )
        GlassListRow("Ends", detail = if (end == start) "No end time" else end.format(pickerFormat(label)))
    }
}
