package dev.runedroid.compose

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.ui.GlasmioColorPicker
import io.github.neoruaa.glasmio.ui.GlasmioColorPickerLabels
import io.github.neoruaa.glasmio.ui.GlasmioColorWell
import io.github.neoruaa.glasmio.ui.GlasmioDatePicker
import io.github.neoruaa.glasmio.ui.GlasmioDatePickerMode
import io.github.neoruaa.glasmio.ui.GlasmioDatePickerStyle
import io.github.neoruaa.glasmio.ui.GlasmioPickerComponent
import io.github.neoruaa.glasmio.ui.GlasmioPickerView
import io.github.neoruaa.glasmio.ui.GlasmioPopUpButton
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

public typealias GlassDatePickerStyle = GlasmioDatePickerStyle
public typealias GlassWheelColumn = GlasmioPickerComponent
public typealias GlassColorPickerLabels = GlasmioColorPickerLabels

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
    // Wheel detents already emit feedback. Only a tapped calendar day needs a tick here.
    val request = selectionFeedback(date, enabled && style != GlassDatePickerStyle.Wheels)
    GlasmioDatePicker(
        date = date.atStartOfDay(),
        onDateChange = {
            val day = it.toLocalDate()
            request(day)
            onDateChange(day)
        },
        modifier = modifier, mode = GlasmioDatePickerMode.Date, style = style,
        minimumDate = minimumDate?.atStartOfDay(), maximumDate = maximumDate?.atStartOfDay(),
        locale = locale, enabled = enabled,
    )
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
    GlasmioDatePicker(
        date = time.atDate(clockDay), onDateChange = { onTimeChange(it.toLocalTime()) },
        modifier = modifier, mode = GlasmioDatePickerMode.Time, style = style,
        minimumDate = minimumTime?.atDate(clockDay), maximumDate = maximumTime?.atDate(clockDay),
        minuteInterval = minuteInterval, locale = locale, is24Hour = is24Hour, enabled = enabled,
    )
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
    val request = selectionFeedback(dateTime.toLocalDate(), enabled && style != GlassDatePickerStyle.Wheels)
    GlasmioDatePicker(
        date = dateTime,
        onDateChange = {
            request(it.toLocalDate())
            onDateTimeChange(it)
        },
        modifier = modifier,
        mode = GlasmioDatePickerMode.DateAndTime, style = style,
        minimumDate = minimumDateTime, maximumDate = maximumDateTime,
        minuteInterval = minuteInterval, locale = locale, is24Hour = is24Hour, enabled = enabled,
    )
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
    GlasmioDatePicker(
        countDownDuration = duration, onCountDownDurationChange = onDurationChange, modifier = modifier,
        minuteInterval = minuteInterval, locale = locale, enabled = enabled,
    )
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
    GlasmioPickerView(
        components = components, onSelectedRowChange = onSelectedRowChange, modifier = modifier,
        enabled = enabled, rowHeight = rowHeight, visibleRowCount = visibleRowCount, rowContent = rowContent,
    )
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
        GlasmioPopUpButton(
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
    GlasmioColorWell(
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
    GlasmioColorPicker(
        visible = visible, selectedColor = color, onColorSelected = onColorChange,
        onDismiss = onDismiss, title = title, labels = labels, eyedropperSource = eyedropperSource,
    )
}
