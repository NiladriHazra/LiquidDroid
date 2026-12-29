package dev.liquiddroid.launcher

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
internal fun Widgets(host: HomeActivity, modifier: Modifier) {
    val owner = LocalLifecycleOwner.current
    val now by produceState(ZonedDateTime.now(), owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = ZonedDateTime.now()
                delay(60_000 - System.currentTimeMillis() % 60_000)
            }
        }
    }
    val locale = LocalConfiguration.current.locales[0]
    val date = now.format(DateTimeFormatter.ofPattern("EEEE d MMMM", locale))
    val time = DateFormat.getTimeFormat(host).format(java.util.Date.from(now.toInstant()))
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(19.dp), verticalAlignment = Alignment.CenterVertically) {
        Widget(Modifier.weight(1f), "Clock", "Alarms, $time", { host.open(Tool.Alarm) }) {
            Canvas(Modifier.fillMaxSize().padding(12.dp)) {
                val r = size.minDimension / 2
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(.05f), Color.White.copy(.01f),
                    Color.White.copy(.13f))), r)
                drawCircle(Mist.copy(.39f), r, style = androidx.compose.ui.graphics.drawscope.Stroke(.6.dp.toPx()))
                for (i in 0 until 60) {
                    rotate(i * 6f) {
                        val major = i % 5 == 0
                        drawLine(if (major) Color.White else Mist.copy(.62f),
                            center - Offset(0f, r * if (major) .8f else .9f), center - Offset(0f, r * .95f),
                            (if (major) 2.15.dp else .88.dp).toPx(), StrokeCap.Round)
                    }
                }
                fun hand(rotation: Float, length: Float, width: Float, color: Color) {
                    rotate(rotation) {
                        drawLine(color, center + Offset(0f, r * .09f), center - Offset(0f, r * length),
                            width.dp.toPx(), StrokeCap.Round)
                    }
                }
                hand((now.hour % 12) * 30f + now.minute * .5f, .51f, 5f, Color.White)
                hand(now.minute * 6f, .72f, 3.25f, Color.White)
                drawCircle(Color.White, 4.4.dp.toPx())
                drawCircle(Color.Black.copy(.46f), 1.8.dp.toPx())
            }
        }
        Widget(Modifier.weight(1f), "Calendar", "Calendar, $date", { host.open(Tool.Calendar) }) {
            Month(now, locale)
        }
    }
}

@Composable
private fun Widget(modifier: Modifier, label: String, description: String, action: () -> Unit, content: @Composable () -> Unit) {
    Column(modifier.semantics { contentDescription = description }.press(action),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().weight(1f, fill = false).aspectRatio(1f)
            .crystal(.174f, .52f).clearAndSetSemantics {}, Alignment.Center) { content() }
        if (LocalStyle.current.labels) {
            Text(label, color = Color.White, fontSize = 12.sp, lineHeight = 16.sp,
                style = TextStyle(shadow = Shadow(Color.Black.copy(.64f), Offset(0f, 1.5f), 4f)),
                fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics {})
        }
    }
}

@Composable
private fun Month(now: ZonedDateTime, locale: Locale) {
    val today = now.toLocalDate()
    val first = today.withDayOfMonth(1)
    val start = WeekFields.of(locale).firstDayOfWeek
    val leading = (first.dayOfWeek.value - start.value + 7) % 7
    val weeks = (leading + today.lengthOfMonth() + 6) / 7
    BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp)) {
        val month = today.format(DateTimeFormatter.ofPattern("MMMM", locale))
        val compact = maxWidth < 112.dp || maxHeight < 110.dp || LocalDensity.current.fontScale > 1.17f
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            Text(month, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, color = Color.White,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 3.dp))
            if (compact) {
                Text(today.dayOfMonth.toString(), fontSize = 32.sp, lineHeight = 40.sp, color = Color.White)
            } else {
                Spacer(Modifier.height(5.dp))
                repeat(weeks + 1) { row ->
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        repeat(7) { col ->
                            val day = (row - 1) * 7 + col - leading + 1
                            val current = day == today.dayOfMonth
                            val text = when {
                                row == 0 -> start.plus(col.toLong()).getDisplayName(java.time.format.TextStyle.NARROW, locale)
                                day in 1..today.lengthOfMonth() -> day.toString()
                                else -> ""
                            }
                            Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) {
                                if (current) Box(Modifier.fillMaxHeight().aspectRatio(1f).background(Color.White, CircleShape))
                                Text(text, color = if (current) Slate else if (row == 0) Mist else Color.White,
                                    fontSize = if (row == 0 || weeks == 6) 9.sp else 10.sp, lineHeight = 11.sp,
                                    fontWeight = if (row == 0 || current) FontWeight.Bold else FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    }
}
