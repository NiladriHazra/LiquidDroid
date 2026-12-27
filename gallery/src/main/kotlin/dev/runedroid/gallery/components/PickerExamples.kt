package dev.runedroid.gallery.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassDatePickerStyle
import dev.liquiddroid.compose.LiquidColorPicker
import dev.liquiddroid.compose.LiquidDatePicker
import dev.liquiddroid.compose.LiquidTimePicker
import dev.runedroid.gallery.LocalPageVisible
import dev.runedroid.gallery.rememberGalleryPhoto
import io.github.neoruaa.glasmio.ui.GlasmioColorWell as GlassColorWell
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList as GlassGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioGroupedTableFooter as GlassGroupedTableFooter
import io.github.neoruaa.glasmio.ui.GlasmioListRow as GlassListRow
import io.github.neoruaa.glasmio.ui.GlasmioSectionTitle as GlassSectionTitle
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
    val argb = rememberSaveable { mutableIntStateOf(0xFFFF8A24.toInt()) }
    // Give only the presentation state a new save key. A rotation reuses the same key.
    var expanded by key(colorVisit) { rememberSaveable { mutableStateOf(!overview) } }
    val source = rememberGalleryPhoto()
    val feedback = LocalHapticFeedback.current

    GlassSectionTitle("拍摄活动", Modifier.semantics { heading() })
    GlassGroupedList {
        if (overview) {
            AppointmentFields(start) { start = it }
        } else if (source != null) {
            Image(
                bitmap = source, contentDescription = "取色照片",
                modifier = Modifier.fillMaxWidth().aspectRatio(2f), contentScale = ContentScale.Crop,
            )
        }
        GlassListRow(
            title = "活动颜色", showTopSeparator = overview,
            trailing = {
                GlassColorWell(
                    Color(argb.intValue), contentDescription = "更换活动颜色",
                    onClick = {
                        if (!expanded) {
                            expanded = true
                            feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        }
                    },
                )
            },
        )
        if (!overview) EventColorDetails(argb)
    }

    if (overview) {
        PickerSection("日期和时间")
        GlassGroupedList {
            GlassListRow("日期选择器", showTopSeparator = false, onClick = { open(PickerFocus.Date) })
            GlassListRow("时间选择器", onClick = { open(PickerFocus.Time) })
            GlassListRow("日期和时间", onClick = { open(PickerFocus.DateTime) })
            GlassListRow("年月", onClick = { open(PickerFocus.MonthYear) })
            GlassListRow("日历", onClick = { open(PickerFocus.Calendar) })
        }
        PickerSection("时长")
        GlassGroupedList {
            GlassListRow("计时器", showTopSeparator = false, onClick = { open(PickerFocus.Timer) })
            GlassListRow("倒计时", onClick = { open(PickerFocus.Countdown) })
            GlassListRow("滚轮", onClick = { open(PickerFocus.Wheels) })
        }
        PickerSection("颜色")
        GlassGroupedList {
            GlassListRow(
                "颜色", subtitle = "色格、光谱、滑杆与取色器",
                showTopSeparator = false, onClick = { open(PickerFocus.Color) },
            )
        }
    } else {
        GlassGroupedTableFooter("点色块可以编辑颜色，或在照片上取一个点的颜色。")
    }

    // Keep the sheet mounted while its closing transition completes, outside the clipped list.
    EventColorSheet(argb, expanded && LocalPageVisible.current, source) { expanded = false }
}

// Read color state only inside the changing rows and sheet. A spectrum drag
// should not recompose the photo, navigation rows or appointment editors.
@Composable
private fun EventColorDetails(argb: IntState) {
    val locale = LocalLocale.current.platformLocale
    val percent = remember(locale) { NumberFormat.getPercentInstance(locale) }
    val rgb = argb.intValue and 0xFFFFFF
    val alpha = argb.intValue ushr 24
    val hex = remember(rgb) { "#" + rgb.toString(16).padStart(6, '0').uppercase(Locale.ROOT) }
    val opacity = remember(percent, alpha) { percent.format(alpha / 255.0) }
    GlassListRow("十六进制颜色", detail = hex)
    GlassListRow("不透明度", detail = opacity)
}

@Composable
private fun EventColorSheet(argb: MutableIntState, visible: Boolean, source: ImageBitmap?, dismiss: () -> Unit) {
    LiquidColorPicker(
        visible = visible,
        color = Color(argb.intValue), onColorChange = { argb.intValue = it.toArgb() }, onDismiss = dismiss,
        title = "颜色", eyedropperSource = source,
    )
}

@Composable
private fun PickerSection(title: String) {
    GlassSectionTitle(title, Modifier.padding(top = 14.dp).semantics { heading() })
}

@Composable
internal fun AppointmentFields(start: LocalDateTime, onChange: (LocalDateTime) -> Unit) {
    CompactPickerRow("日期", first = true) {
        LiquidDatePicker(start.toLocalDate(), { onChange(start.with(it)) }, style = GlassDatePickerStyle.Compact)
    }
    CompactPickerRow("开始时间", first = false) {
        LiquidTimePicker(start.toLocalTime(), { onChange(start.with(it)) }, style = GlassDatePickerStyle.Compact)
    }
}

/** Move the value onto its own line when the label and pill would have to compete for space. */
@Composable
internal fun CompactPickerRow(label: String, first: Boolean = true, field: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 290.dp * LocalDensity.current.fontScale) {
            GlassListRow(label, showTopSeparator = !first, adjustment = { field() })
        } else {
            GlassListRow(label, showTopSeparator = !first, trailing = field)
        }
    }
}
