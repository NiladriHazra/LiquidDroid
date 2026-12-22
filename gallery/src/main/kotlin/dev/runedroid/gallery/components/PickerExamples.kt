package dev.runedroid.gallery.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.runedroid.compose.GlassDatePickerStyle
import dev.runedroid.compose.LiquidColorPicker
import dev.runedroid.compose.LiquidDatePicker
import dev.runedroid.compose.LiquidTimePicker
import dev.runedroid.gallery.LocalPageVisible
import dev.runedroid.gallery.rememberGalleryPhoto
import io.github.neoruaa.glasmio.ui.GlasmioColorWell
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioGroupedTableFooter
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSectionTitle
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

internal enum class PickerFocus { Overview, Color, Date, Time, DateTime, Countdown, Wheels, Calendar, MonthYear, Timer }

private val appointmentSaver = Saver<LocalDateTime, String>(
    save = { it.toString() },
    restore = { LocalDateTime.parse(it) },
)

@Composable
internal fun PickerExamples(focus: PickerFocus = PickerFocus.Overview, colorVisit: Int = 0, open: (PickerFocus) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        when (focus) {
            PickerFocus.Overview, PickerFocus.Color -> PhotoSession(focus, colorVisit, open)
            PickerFocus.Date, PickerFocus.Time, PickerFocus.DateTime -> AppointmentPicker(focus)
            PickerFocus.MonthYear -> MonthYearPicker()
            PickerFocus.Calendar -> CalendarPicker()
            PickerFocus.Wheels -> DurationWheels()
            PickerFocus.Countdown -> CountdownPicker()
            PickerFocus.Timer -> TimerExample()
        }
    }
}

@Composable
internal fun rememberAppointment() = rememberSaveable(stateSaver = appointmentSaver) {
    mutableStateOf(LocalDate.now().plusDays(1).atTime(17, 30))
}

@Composable
private fun PhotoSession(focus: PickerFocus, colorVisit: Int, open: (PickerFocus) -> Unit) {
    val overview = focus == PickerFocus.Overview
    var start by rememberAppointment()
    var argb by rememberSaveable { mutableIntStateOf(0xFFFF8A24.toInt()) }
    // Give only the presentation state a new save key. A rotation reuses the same key.
    var expanded by key(colorVisit) { rememberSaveable { mutableStateOf(!overview) } }
    val source = rememberGalleryPhoto()
    val color = Color(argb)
    val feedback = LocalHapticFeedback.current

    GlasmioSectionTitle("Photo session", Modifier.semantics { heading() })
    GlasmioGroupedList {
        if (overview) {
            AppointmentFields(start) { start = it }
        } else if (source != null) {
            Image(
                bitmap = source, contentDescription = "Eyedropper photo",
                modifier = Modifier.fillMaxWidth().aspectRatio(2f), contentScale = ContentScale.Crop,
            )
        }
        GlasmioListRow(
            title = "Event color", showTopSeparator = overview,
            trailing = {
                GlasmioColorWell(
                    color, contentDescription = "Change event color",
                    onClick = {
                        if (!expanded) {
                            expanded = true
                            feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        }
                    },
                )
            },
        )
        if (!overview) {
            val locale = LocalConfiguration.current.locales[0]
            GlasmioListRow("Hex Color", detail = "#%06X".format(Locale.ROOT, argb and 0xFFFFFF))
            GlasmioListRow("Opacity", detail = NumberFormat.getPercentInstance(locale).format(color.alpha))
        }
    }

    if (overview) {
        PickerSection("Date & time")
        GlasmioGroupedList {
            GlasmioListRow("Date picker", showTopSeparator = false, onClick = { open(PickerFocus.Date) })
            GlasmioListRow("Time picker", onClick = { open(PickerFocus.Time) })
            GlasmioListRow("Date & Time", onClick = { open(PickerFocus.DateTime) })
            GlasmioListRow("Month & Year", onClick = { open(PickerFocus.MonthYear) })
            GlasmioListRow("Calendar", onClick = { open(PickerFocus.Calendar) })
        }
        PickerSection("Duration")
        GlasmioGroupedList {
            GlasmioListRow("Timer", showTopSeparator = false, onClick = { open(PickerFocus.Timer) })
            GlasmioListRow("Countdown", onClick = { open(PickerFocus.Countdown) })
            GlasmioListRow("Wheels", onClick = { open(PickerFocus.Wheels) })
        }
        PickerSection("Color")
        GlasmioGroupedList {
            GlasmioListRow(
                "Colors", subtitle = "Grid, spectrum, sliders and eyedropper",
                showTopSeparator = false, onClick = { open(PickerFocus.Color) },
            )
        }
    } else {
        GlasmioGroupedTableFooter("Tap the color well to edit the color or sample a point in the photo.")
    }

    // Keep the sheet mounted while its closing transition completes, outside the clipped list.
    LiquidColorPicker(
        visible = expanded && LocalPageVisible.current,
        color = color, onColorChange = { argb = it.toArgb() }, onDismiss = { expanded = false },
        title = "Colors", eyedropperSource = source,
    )
}

@Composable
private fun PickerSection(title: String) {
    GlasmioSectionTitle(title, Modifier.padding(top = 14.dp).semantics { heading() })
}

@Composable
internal fun AppointmentFields(start: LocalDateTime, onChange: (LocalDateTime) -> Unit) {
    CompactPickerRow("Date", first = true) {
        LiquidDatePicker(start.toLocalDate(), { onChange(start.with(it)) }, style = GlassDatePickerStyle.Compact)
    }
    CompactPickerRow("Start time", first = false) {
        LiquidTimePicker(start.toLocalTime(), { onChange(start.with(it)) }, style = GlassDatePickerStyle.Compact)
    }
}

/** Move the value onto its own line when the label and pill would have to compete for space. */
@Composable
internal fun CompactPickerRow(label: String, first: Boolean = true, field: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 290.dp * LocalDensity.current.fontScale) {
            GlasmioListRow(label, showTopSeparator = !first, adjustment = { field() })
        } else {
            GlasmioListRow(label, showTopSeparator = !first, trailing = field)
        }
    }
}
