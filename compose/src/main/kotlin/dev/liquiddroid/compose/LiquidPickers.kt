package dev.liquiddroid.compose

import android.os.SystemClock
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.ui.GlasmioColorPicker as GlassColorPicker
import io.github.neoruaa.glasmio.ui.GlasmioColorPickerLabels as SourceColorPickerLabels
import io.github.neoruaa.glasmio.ui.GlasmioColorWell as GlassColorWell
import io.github.neoruaa.glasmio.ui.GlasmioDatePicker as GlassDatePicker
import io.github.neoruaa.glasmio.ui.GlasmioDatePickerMode as GlassDatePickerMode
import io.github.neoruaa.glasmio.ui.GlasmioDatePickerStyle as SourceDatePickerStyle
import io.github.neoruaa.glasmio.ui.GlasmioPickerComponent as GlassPickerComponent
import io.github.neoruaa.glasmio.ui.GlasmioPickerView as GlassPickerView
import io.github.neoruaa.glasmio.ui.GlasmioPopUpButton as GlassPopUpButton
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

public typealias GlassDatePickerStyle = SourceDatePickerStyle
public typealias GlassWheelColumn = GlassPickerComponent
public typealias GlassColorPickerLabels = SourceColorPickerLabels

@Composable
private fun pickerLocale(): Locale = LocalLocale.current.platformLocale

/** Select a calendar day with inclusive bounds. No time zone conversion takes place. */
@Composable
public fun LiquidDatePicker(
    date: LocalDate,
    onDateChange: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    style: GlassDatePickerStyle = GlassDatePickerStyle.Automatic,
    minimumDate: LocalDate? = null,
    maximumDate: LocalDate? = null,
    locale: Locale = pickerLocale(),
    enabled: Boolean = true,
) {
    when (style) {
        GlassDatePickerStyle.Inline ->
            LiquidCalendar(date, onDateChange, modifier, minimumDate, maximumDate, locale, enabled = enabled)
        GlassDatePickerStyle.Compact, GlassDatePickerStyle.Automatic ->
            CompactDay(date, onDateChange, minimumDate, maximumDate, locale, enabled, modifier)
        GlassDatePickerStyle.Wheels -> {
            val request = selectionFeedback(date, enabled, HapticFeedbackType.SegmentFrequentTick)
            val wheel = modifier.wheelDetents(enabled)
            DeferWheelTick {
                GlassDatePicker(
                    date = date.atStartOfDay(),
                    onDateChange = { next ->
                        val day = next.toLocalDate()
                        request(day)
                        onDateChange(day)
                    },
                    modifier = wheel, mode = GlassDatePickerMode.Date, style = style,
                    minimumDate = minimumDate?.atStartOfDay(), maximumDate = maximumDate?.atStartOfDay(),
                    locale = locale, enabled = enabled,
                )
            }
        }
    }
}

// All clock values share one arbitrary day. Crossing midnight cannot change a time-only picker.
private val clockDay = LocalDate.ofEpochDay(0)

/**
 * Select a wall-clock time within a single day. Bounds are inclusive and ordered.
 * [minuteInterval] must divide 60 and be in 1..30.
 */
@Composable
public fun LiquidTimePicker(
    time: LocalTime,
    onTimeChange: (LocalTime) -> Unit,
    modifier: Modifier = Modifier,
    style: GlassDatePickerStyle = GlassDatePickerStyle.Automatic,
    minimumTime: LocalTime? = null,
    maximumTime: LocalTime? = null,
    minuteInterval: Int = 1,
    locale: Locale = pickerLocale(),
    is24Hour: Boolean = DateFormat.is24HourFormat(LocalContext.current),
    enabled: Boolean = true,
) {
    val bounds = remember(minimumTime, maximumTime, minuteInterval) {
        ClockBounds(minimumTime?.atDate(clockDay), maximumTime?.atDate(clockDay), minuteInterval)
    }
    val current = time.atDate(clockDay)
    val change: (LocalDateTime) -> Unit = { onTimeChange(it.toLocalTime()) }
    if (style == GlassDatePickerStyle.Wheels || style == GlassDatePickerStyle.Inline) {
        ClockWheels(current, change, modifier, bounds, false, locale, is24Hour, enabled)
    } else {
        CompactClock(current, change, bounds, locale, is24Hour, enabled, modifier)
    }
}

/** Use a single selection when a time limit applies only to the first or last day. */
@Composable
public fun LiquidDateTimePicker(
    dateTime: LocalDateTime,
    onDateTimeChange: (LocalDateTime) -> Unit,
    modifier: Modifier = Modifier,
    style: GlassDatePickerStyle = GlassDatePickerStyle.Automatic,
    minimumDateTime: LocalDateTime? = null,
    maximumDateTime: LocalDateTime? = null,
    minuteInterval: Int = 1,
    locale: Locale = pickerLocale(),
    is24Hour: Boolean = DateFormat.is24HourFormat(LocalContext.current),
    enabled: Boolean = true,
) {
    val bounds = remember(minimumDateTime, maximumDateTime, minuteInterval) {
        ClockBounds(minimumDateTime, maximumDateTime, minuteInterval)
    }
    val current = bounds.select(dateTime)
    val first = minimumDateTime?.toLocalDate()
    val last = maximumDateTime?.toLocalDate()
    val changeDay: (LocalDate) -> Unit = { onDateTimeChange(bounds.select(it.atTime(current.toLocalTime()))) }
    when (style) {
        GlassDatePickerStyle.Wheels ->
            ClockWheels(current, onDateTimeChange, modifier, bounds, true, locale, is24Hour, enabled)
        GlassDatePickerStyle.Compact, GlassDatePickerStyle.Automatic -> {
            Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompactDay(current.toLocalDate(), changeDay, first, last, locale, enabled)
                CompactClock(current, onDateTimeChange, bounds, locale, is24Hour, enabled)
            }
        }
        GlassDatePickerStyle.Inline -> {
            Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidCalendar(
                    date = current.toLocalDate(), onDateChange = changeDay,
                    minimumDate = first, maximumDate = last, locale = locale, enabled = enabled,
                )
                ClockWheels(current, onDateTimeChange, Modifier.fillMaxWidth(), bounds, false, locale, is24Hour, enabled)
            }
        }
    }
}

/** Duration wheels span zero through 23 hours and 59 minutes in steps of [minuteInterval]. */
@Composable
public fun LiquidCountdownPicker(
    duration: Duration,
    onDurationChange: (Duration) -> Unit,
    modifier: Modifier = Modifier,
    minuteInterval: Int = 1,
    locale: Locale = pickerLocale(),
    enabled: Boolean = true,
) {
    DurationPicker(duration, onDurationChange, modifier, minuteInterval, locale, enabled, seconds = false)
}

/**
 * Each column owns an independent zero-based selection and accessible label.
 * [visibleRowCount] must be positive and odd so one row aligns with the selection bar.
 */
@Composable
public fun LiquidWheelPicker(
    components: List<GlassWheelColumn>,
    onSelectedRowChange: (column: Int, row: Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    rowHeight: Dp = 24.dp,
    visibleRowCount: Int = 9,
    rowContent: (@Composable (column: Int, row: Int, label: String) -> Unit)? = null,
) {
    val wheel = modifier.wheelDetents(enabled, rowHeight)
    val owner = LocalHapticFeedback.current
    val requests = components.map { column ->
        selectionFeedback(column.selectedRow, enabled && column.labels.isNotEmpty(), HapticFeedbackType.SegmentFrequentTick)
    }
    DeferWheelTick {
        GlassPickerView(
            components = components, modifier = wheel,
            onSelectedRowChange = { column, row ->
                requests[column](row)
                onSelectedRowChange(column, row)
            },
            enabled = enabled, rowHeight = rowHeight, visibleRowCount = visibleRowCount,
            rowContent = rowContent?.let { render ->
                { column, row, label ->
                    // Keep a caller's own controls outside the engine's feedback filter.
                    CompositionLocalProvider(LocalHapticFeedback provides owner) { render(column, row, label) }
                }
            },
        )
    }
}

/** A single-choice menu. The current list row supplies accessory insets and the host supplies blur. */
@Composable
public fun <T> LiquidSelect(
    selected: T,
    items: List<T>,
    onSelected: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    // Dispose any presented window when its anchor is disabled. Re-enabling
    // the field must not surface a stale choice from the previous menu.
    key(enabled) {
        val request = selectionFeedback(selected, enabled)
        GlassPopUpButton(
            selected = selected, items = items,
            onSelected = {
                if (enabled) {
                    request(it)
                    onSelected(it)
                }
            },
            label = label, modifier = modifier, enabled = enabled,
        )
    }
}

/**
 * A color well that owns its picker presentation. Keep [color] updated as the user edits it.
 * [eyedropperSource] is the image to sample when the user activates the eyedropper.
 */
@Composable
public fun LiquidColorWell(
    color: Color,
    onColorChange: (Color) -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String = title,
    labels: GlassColorPickerLabels = GlassColorPickerLabels(),
    eyedropperSource: ImageBitmap? = null,
) {
    var expanded by rememberSaveable(enabled) { mutableStateOf(false) }
    GlassColorWell(
        color = color, onClick = feedbackClick(enabled && !expanded) { expanded = true },
        contentDescription = contentDescription,
        modifier = modifier, enabled = enabled,
    )
    LiquidColorPicker(
        visible = enabled && expanded, color = color, onColorChange = onColorChange,
        onDismiss = { expanded = false }, title = title, labels = labels, eyedropperSource = eyedropperSource,
    )
}

/** For a custom anchor, keep this sheet composed and change [visible] so dismissal can animate. */
@Composable
public fun LiquidColorPicker(
    visible: Boolean,
    color: Color,
    onColorChange: (Color) -> Unit,
    onDismiss: () -> Unit,
    title: String,
    labels: GlassColorPickerLabels = GlassColorPickerLabels(),
    eyedropperSource: ImageBitmap? = null,
) {
    val request = selectionFeedback(color.toArgb(), visible)
    // A dismissal can publish a final edit. Count just the close once the owner accepts it.
    val requestDismiss = selectionFeedback(visible, enabled = true)
    var lastEdit by remember(visible) { mutableLongStateOf(0L) }
    GlassColorPicker(
        visible = visible, selectedColor = color,
        onColorSelected = { next ->
            // The sheet publishes spectrum and slider edits once per frame. Arm only the
            // first change in a continuous burst, and only pulse if the host accepts it.
            val argb = next.toArgb()
            if (argb != color.toArgb()) {
                val now = SystemClock.uptimeMillis()
                if (now - lastEdit >= 120L) request(argb)
                lastEdit = now
            }
            onColorChange(next)
        },
        onDismiss = {
            requestDismiss(false)
            onDismiss()
        },
        title = title, labels = labels, eyedropperSource = eyedropperSource,
    )
}
