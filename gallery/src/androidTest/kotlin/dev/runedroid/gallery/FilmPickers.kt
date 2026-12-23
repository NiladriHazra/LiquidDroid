package dev.runedroid.gallery

import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.liquiddroid.compose.GlassDatePickerStyle
import dev.liquiddroid.compose.GlassWheelColumn
import dev.liquiddroid.compose.LiquidCalendar
import dev.liquiddroid.compose.LiquidColorPicker
import dev.liquiddroid.compose.LiquidColorWell
import dev.liquiddroid.compose.LiquidCountdownPicker
import dev.liquiddroid.compose.LiquidDatePicker
import dev.liquiddroid.compose.LiquidDateTimePicker
import dev.liquiddroid.compose.LiquidMonthYearPicker
import dev.liquiddroid.compose.LiquidPane
import dev.liquiddroid.compose.LiquidTimePicker
import dev.liquiddroid.compose.LiquidTimerPicker
import dev.liquiddroid.compose.LiquidWheelPicker
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale

private val filmDay = LocalDate.of(2027, 6, 16)
private val filmTime = LocalTime.of(9, 30)
private val destinations = listOf(
    "Amsterdam", "Berlin", "Copenhagen", "Florence", "Kyoto", "Lisbon",
    "Milan", "Oslo", "Paris", "Prague", "Rome", "Seoul", "Tokyo", "Vienna",
)

// Keep the dates, language and wheel order repeatable across takes. Every selection
// belongs to the control being filmed and changes through its normal input path.
@Composable
internal fun FilmPickers(id: String) {
    key(id) {
        when (id) {
            "color-well" -> {
                var accent by remember { mutableStateOf(Color(0xFF5E30EB)) }
                LiquidPane(Modifier.width(288.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 24.dp, end = 18.dp, top = 16.dp, bottom = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Accent color", Modifier.weight(1f), color = Color(0xFF18181B),
                            fontSize = 19.sp, fontWeight = FontWeight.Medium,
                        )
                        LiquidColorWell(accent, { accent = it }, "Colors", Modifier.size(50.dp))
                    }
                }
            }
            "color" -> {
                var color by remember { mutableStateOf(Color(0xFFFE6250)) }
                var visible by remember { mutableStateOf(true) }
                LiquidColorPicker(visible, color, { color = it }, { visible = false }, "Colors")
            }
            else -> LiquidPane(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().padding(14.dp), contentAlignment = Alignment.Center) {
                    FilmWheelOrCalendar(id)
                }
            }
        }
    }
}

@Composable
private fun FilmWheelOrCalendar(id: String) {
    val width = Modifier.fillMaxWidth()
    val wheels = GlassDatePickerStyle.Wheels
    when (id) {
        "calendar", "date" -> {
            var day by remember { mutableStateOf(filmDay) }
            if (id == "calendar") {
                LiquidCalendar(day, { day = it }, width, locale = Locale.US)
            } else {
                LiquidDatePicker(day, { day = it }, width, wheels, locale = Locale.US)
            }
        }
        "month-year" -> {
            var month by remember { mutableStateOf(YearMonth.from(filmDay)) }
            LiquidMonthYearPicker(month, { month = it }, width, locale = Locale.US)
        }
        "time" -> {
            var time by remember { mutableStateOf(filmTime) }
            LiquidTimePicker(
                time, { time = it }, width, wheels, minuteInterval = 5, locale = Locale.US, is24Hour = false,
            )
        }
        "date-time" -> {
            var start by remember { mutableStateOf(filmDay.atTime(filmTime)) }
            LiquidDateTimePicker(
                start, { start = it }, width, wheels, minuteInterval = 5, locale = Locale.US, is24Hour = false,
            )
        }
        "timer" -> {
            var duration by remember { mutableStateOf(Duration.ofMinutes(75).plusSeconds(30)) }
            LiquidTimerPicker(duration, { duration = it }, width)
        }
        "countdown" -> {
            var duration by remember { mutableStateOf(Duration.ofMinutes(90)) }
            LiquidCountdownPicker(duration, { duration = it }, width, minuteInterval = 5, locale = Locale.US)
        }
        "wheel" -> {
            var selected by remember { mutableIntStateOf(4) }
            LiquidWheelPicker(
                components = listOf(GlassWheelColumn(destinations, selected, "Destination")),
                onSelectedRowChange = { _, row -> selected = row },
                modifier = width, rowHeight = 32.dp, visibleRowCount = 7,
            )
        }
        else -> error("Unknown picker scene $id")
    }
}

internal fun pickerFilmGesture(
    id: String,
    tap: (Float, Float) -> Unit,
    swipe: (Float, Float, Float, Float, Long) -> Unit,
) {
    // Normalized portrait display positions. Let each wheel coast to its natural detent.
    fun scroll(x: Float, reverse: Boolean = false) {
        val delta = if (reverse) -.043f else .043f
        swipe(x, .5f + delta, x, .5f - delta, 460L)
    }
    when (id) {
        "calendar" -> {
            swipe(.78f, .543f, .19f, .543f, 420L)
            SystemClock.sleep(550)
            tap(.5f, .543f)
        }
        "month-year" -> scroll(.34f)
        "date" -> scroll(.54f)
        "time" -> scroll(.49f, reverse = true)
        "date-time" -> scroll(.34f)
        "timer" -> scroll(.47f)
        "countdown" -> scroll(.66f, reverse = true)
        "wheel" -> scroll(.5f)
        "color-well" -> {
            tap(.745f, .5f)
            SystemClock.sleep(920)
            tap(.54f, .628f)
            SystemClock.sleep(670)
            tap(.109f, .338f)
        }
        "color" -> {
            tap(.5f, .389f)
            SystemClock.sleep(370)
            swipe(.23f, .55f, .77f, .62f, 860L)
        }
        else -> error("Unknown picker gesture $id")
    }
}
