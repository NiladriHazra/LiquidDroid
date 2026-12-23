package dev.liquiddroid.compose

import android.text.format.DateFormat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun CalendarHeader(
    month: YearMonth, first: YearMonth, last: YearMonth, locale: Locale, enabled: Boolean,
    expanded: Boolean, onToggle: () -> Unit, onBrowse: (YearMonth) -> Unit,
) {
    val colors = LocalGlassColors.current
    val title = remember(locale) {
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "yLLLL"), locale)
            .withDecimalStyle(DecimalStyle.of(locale))
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val rotation by animateFloatAsState(
        if (!expanded) 0f else if (rtl) -90f else 90f, label = "Month chooser",
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        Row(
            Modifier.weight(1f).heightIn(min = 44.dp).semantics { heading() }
                .clickable(interaction, null, enabled, role = Role.Button, onClick = onToggle)
                .alpha(if (pressed || !enabled) .5f else 1f).padding(start = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                month.atDay(1).format(title), Modifier.weight(1f, fill = false),
                color = colors.content, style = IosTypography.headline,
                fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            SfIcon(
                if (rtl) "chevron.left" else "chevron.right", null,
                Modifier.graphicsLayer { rotationZ = rotation }, size = 13.dp,
                tint = colors.accent, weight = FontWeight.Bold,
            )
        }
        if (!expanded) {
            repeat(2) { index ->
                val forward = index == 1
                val canMove = if (forward) month < last else month > first
                val target = when {
                    forward && month == YearMonth.from(LocalDate.MAX) -> null
                    !forward && month == YearMonth.from(LocalDate.MIN) -> null
                    else -> month.plusMonths(if (forward) 1L else -1L)
                }
                val source = remember { MutableInteractionSource() }
                val held by source.collectIsPressedAsState()
                Box(
                    Modifier.size(45.dp)
                        .clickable(source, null, enabled && canMove, role = Role.Button) {
                            target?.let(onBrowse)
                        }.alpha(if (held) .45f else 1f),
                    contentAlignment = Alignment.Center,
                ) {
                    SfIcon(
                        if (forward xor rtl) "chevron.right" else "chevron.left",
                        (target ?: month).atDay(1).format(title), size = 20.dp, weight = FontWeight.Bold,
                        tint = if (enabled && canMove) colors.accent else colors.tertiaryContent,
                    )
                }
            }
        }
    }
}

/** Use the same locale for visible numbers, weekday order and full spoken dates. */
@Composable
internal fun CalendarMonths(
    month: YearMonth, first: LocalDate, last: LocalDate, locale: Locale, firstWeekday: DayOfWeek,
    enabled: Boolean, selected: LocalDate, selectedDates: Set<LocalDate>?,
    decoration: (@Composable (LocalDate) -> Unit)?, onBrowse: (YearMonth) -> Unit,
    onDay: (LocalDate) -> Unit,
) {
    val spoken = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale).withDecimalStyle(DecimalStyle.of(locale))
    }
    val days = remember(locale) { NumberFormat.getIntegerInstance(locale).let { f -> (1..31).map { f.format(it) } } }
    val weekdays = remember(firstWeekday) { List(7) { firstWeekday.plus(it.toLong()) } }
    val today = LocalDate.now()
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val column = maxWidth / 7
        val numberSize = with(LocalDensity.current) { (column * .74f).toSp().value.coerceAtMost(20f).sp }
        val narrow = column < 38.dp * scale
        Column {
            Row(Modifier.fillMaxWidth().padding(top = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                weekdays.forEach { day ->
                    val fullName = remember(day, locale) { day.getDisplayName(TextStyle.FULL_STANDALONE, locale) }
                    val name = remember(day, locale, narrow) {
                        val short = day.getDisplayName(TextStyle.SHORT_STANDALONE, locale).trimEnd('.').uppercase(locale)
                        if (narrow || short.length > 4) day.getDisplayName(TextStyle.NARROW_STANDALONE, locale)
                        else short
                    }
                    Box(Modifier.weight(1f).heightIn(min = 20.dp), contentAlignment = Alignment.Center) {
                        Text(
                            name, Modifier.clearAndSetSemantics { contentDescription = fullName },
                            color = Color(0xFF8E8E93), style = IosTypography.footnote,
                            fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            MonthPager(month, first, last, enabled, onBrowse) { displayed ->
                val dates = remember(displayed) { List(displayed.lengthOfMonth()) { displayed.atDay(it + 1) } }
                val offset = Math.floorMod(dates.first().dayOfWeek.value - firstWeekday.value, 7)
                val weeks = (offset + dates.size + 6) / 7
                Column(Modifier.fillMaxWidth()) {
                    repeat(weeks) { week ->
                        Row(Modifier.fillMaxWidth()) {
                            repeat(7) { weekday ->
                                val index = week * 7 + weekday - offset
                                val cell = Modifier.weight(1f).height(45.dp * scale.coerceIn(1f, 1.35f))
                                val date = dates.getOrNull(index)
                                if (date == null) {
                                    Spacer(cell)
                                } else {
                                    CalendarDay(
                                        date, days[index], spoken, numberSize, cell,
                                        selectedDates?.contains(date) ?: (date == selected),
                                        selectedDates != null, date == today, enabled && date >= first && date <= last,
                                        decoration, onDay,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthPager(
    month: YearMonth, first: LocalDate, last: LocalDate, enabled: Boolean, onBrowse: (YearMonth) -> Unit,
    content: @Composable (YearMonth) -> Unit,
) {
    // A rolling window keeps even LocalDate.MIN..MAX bounded to a small page index.
    // Far jumps from the year wheel rebase the pager without walking every intervening month.
    val firstMonth = YearMonth.from(first)
    val lastMonth = YearMonth.from(last)
    val anchor = remember(firstMonth, lastMonth, Math.floorDiv(month.year, 1_000)) { month }
    val start = anchor.minusMonths(minOf(12_000L, ChronoUnit.MONTHS.between(firstMonth, anchor)))
    val end = anchor.plusMonths(minOf(12_000L, ChronoUnit.MONTHS.between(anchor, lastMonth)))
    val target = ChronoUnit.MONTHS.between(start, month).toInt()
    val count = ChronoUnit.MONTHS.between(start, end).toInt() + 1
    val browse by rememberUpdatedState(onBrowse)
    key(start, end) {
        val pager = rememberPagerState(initialPage = target) { count }
        LaunchedEffect(pager, target) {
            // A finger interrupting a scroll cancels its Job. Keep the swipe observer
            // alive so the next gesture still updates the header and the owner.
            suspend fun moveToTarget() = coroutineScope {
                launch {
                    val distance = kotlin.math.abs(pager.currentPage - target)
                    if (distance <= 3) pager.animateScrollToPage(target, animationSpec = tween(220))
                    else pager.scrollToPage(target)
                }
            }
            if (pager.currentPage != target || pager.currentPageOffsetFraction != 0f) moveToTarget()
            snapshotFlow { if (pager.isScrollInProgress) null else pager.currentPage }.collect { page ->
                if (page == null || page == target) return@collect
                browse(start.plusMonths(page.toLong()))
                // An externally controlled month may reject the swipe.
                withFrameNanos { }
                if (pager.currentPage != target && !pager.isScrollInProgress) moveToTarget()
            }
        }
        HorizontalPager(
            state = pager, userScrollEnabled = enabled, verticalAlignment = Alignment.Top,
            modifier = Modifier.fillMaxWidth(),
        ) { page -> content(start.plusMonths(page.toLong())) }
    }
}

@Composable
private fun CalendarDay(
    date: LocalDate, label: String, spoken: DateTimeFormatter, numberSize: TextUnit, modifier: Modifier,
    checked: Boolean, multiple: Boolean, today: Boolean, available: Boolean,
    decoration: (@Composable (LocalDate) -> Unit)?, onDay: (LocalDate) -> Unit,
) {
    val colors = LocalGlassColors.current
    val scale = LocalDensity.current.fontScale
    // Separate neighboring highlights without shrinking each day's touch target.
    val diameter = (if (multiple) 34.dp else 44.dp) * scale.coerceIn(1f, 1.35f)
    val selectedInk = if (!multiple && colors.isDark) Color.Black else Color.White
    val press = CalendarDayPress(
        if (checked) selectedInk.copy(alpha = .2f) else colors.content.copy(alpha = .12f),
        checked, diameter,
    )
    val interaction = if (multiple) {
        Modifier.toggleable(checked, null, press, available, Role.Checkbox) { onDay(date) }
    } else {
        Modifier.selectable(checked, null, press, available, Role.RadioButton) { onDay(date) }
    }
    val fill = when {
        checked -> if (multiple) colors.accent else colors.content
        today && !multiple && available -> colors.accent.copy(alpha = .12f)
        else -> Color.Transparent
    }
    val ink = when {
        checked -> selectedInk
        !available -> colors.tertiaryContent
        today -> colors.accent
        else -> colors.content
    }
    Box(modifier.then(interaction).semantics { contentDescription = date.format(spoken) }, contentAlignment = Alignment.Center) {
        Box(
            Modifier.widthIn(max = diameter).aspectRatio(1f).background(fill, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label, Modifier.clearAndSetSemantics {}, color = ink, style = IosTypography.title3,
                fontSize = numberSize, maxLines = 1, fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
        if (decoration != null) Box(Modifier.align(Alignment.BottomCenter)) { decoration(date) }
    }
}

// Compose creates the indication only on first interaction with a date. Paging
// through the calendar no longer starts a press collector for every day.
private data class CalendarDayPress(val color: Color, val checked: Boolean, val diameter: Dp) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        object : Modifier.Node(), DrawModifierNode {
            private var pressed = false
            override fun onAttach() {
                coroutineScope.launch {
                    interactionSource.interactions.collect { interaction ->
                        when (interaction) {
                            is PressInteraction.Press -> pressed = true
                            is PressInteraction.Release, is PressInteraction.Cancel -> pressed = false
                            else -> return@collect
                        }
                        invalidateDraw()
                    }
                }
            }

            override fun onDetach() {
                pressed = false
            }

            override fun ContentDrawScope.draw() {
                if (checked) drawContent()
                if (pressed) {
                    drawCircle(color, minOf(size.minDimension, diameter.toPx()) / 2)
                }
                if (!checked) drawContent()
            }
        }
}
