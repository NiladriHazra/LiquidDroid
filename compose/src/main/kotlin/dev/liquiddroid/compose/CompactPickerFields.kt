package dev.liquiddroid.compose

import android.icu.text.DateTimePatternGenerator
import android.icu.util.ULocale
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.ui.GlasmioListValuePill as GlassListValuePill
import io.github.neoruaa.glasmio.ui.GlasmioPopover as GlassPopover
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.Locale

/** Use the same picker inside a compact field, including its selection and feedback rules. */
@Composable
private fun PickerField(
    text: String, title: String, enabled: Boolean, modifier: Modifier, content: @Composable () -> Unit,
) {
    var open by remember(enabled) { mutableStateOf(false) }
    val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    Box(modifier) {
        GlassPopover(
            visible = open, title = title,
            onDismissRequest = feedbackClick(enabled && open) { open = false },
            maxWidth = 354.dp, adaptToSheet = height < 480.dp,
            anchor = {
                GlassListValuePill(
                    text, enabled = enabled,
                    onClick = feedbackClick(enabled && !open) { open = true },
                )
            },
        ) { content() }
    }
}

@Composable
internal fun CompactDay(
    date: LocalDate, onChange: (LocalDate) -> Unit, minimum: LocalDate?, maximum: LocalDate?,
    locale: Locale, enabled: Boolean, modifier: Modifier = Modifier,
) {
    val bounded = date.coerceIn(minimum ?: LocalDate.MIN, maximum ?: LocalDate.MAX)
    val format = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withDecimalStyle(DecimalStyle.of(locale))
    }
    val title = remember(locale) {
        DateTimePatternGenerator.getInstance(ULocale.forLocale(locale)).getAppendItemName(DateTimePatternGenerator.DAY)
    }
    PickerField(remember(bounded, format) { bounded.format(format) }, title, enabled, modifier) {
        LiquidCalendar(
            bounded, onChange, Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            minimum, maximum, locale, enabled = enabled,
        )
    }
}

@Composable
internal fun CompactClock(
    value: LocalDateTime, onChange: (LocalDateTime) -> Unit, bounds: ClockBounds,
    locale: Locale, is24Hour: Boolean, enabled: Boolean, modifier: Modifier = Modifier,
) {
    val formats = remember(locale, is24Hour) {
        val generator = DateTimePatternGenerator.getInstance(ULocale.forLocale(locale))
        val time = DateTimeFormatter.ofPattern(generator.getBestPattern(if (is24Hour) "Hm" else "hm"), locale)
            .withDecimalStyle(DecimalStyle.of(locale))
        time to generator.getAppendItemName(DateTimePatternGenerator.HOUR)
    }
    val current = bounds.select(value)
    val text = remember(current.toLocalTime(), formats) { current.format(formats.first) }
    PickerField(text, formats.second, enabled, modifier) {
        ClockWheels(current, onChange, Modifier.fillMaxWidth(), bounds, false, locale, is24Hour, enabled)
    }
}
