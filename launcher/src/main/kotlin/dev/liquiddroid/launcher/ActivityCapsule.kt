package dev.liquiddroid.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
internal fun capsuleHeight() = maxOf(48.dp, with(LocalDensity.current) { 20.sp.toDp() + 18.dp })

@Composable
internal fun BoxScope.ActivityCapsule(home: Home, items: List<LiveItem>) {
    val quiet = home.style.quiet
    val scope = rememberCoroutineScope()
    val expansion = remember { RuneMotion() }
    val pan = remember { RuneMotion().apply { snap(.5f) } }
    var expanded by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<Any?>(null) }
    val index = items.indexOfFirst { it.key == chosen }.coerceAtLeast(0)
    val item = items[index]
    val scroll = rememberScrollState()
    val moving by remember { derivedStateOf { expansion.value > 0f } }
    fun expand(open: Boolean) {
        expanded = open
        expansion.aim(scope, if (open) 1f else 0f, .36f, immediate = quiet)
    }
    fun step(direction: Int) {
        chosen = items[(index + direction + items.size) % items.size].key
    }
    LaunchedEffect(item.key, home.host.homePress, quiet) {
        // Keep the same event on reordering. Never leave an action aimed at
        // a new event after the one the user expanded has ended.
        if (chosen != item.key) {
            chosen = item.key
            expand(false)
        }
        pan.aim(scope, .5f, .3f, immediate = quiet)
        if (quiet) expansion.finish()
        scroll.scrollTo(0)
    }
    LaunchedEffect(home.host.homePress) { if (home.host.homePress > 0) expand(false) }
    BackHandler(expanded) { expand(false) }
    if (expanded) Box(Modifier.matchParentSize().blockBackground { expand(false) })
    val finish by rememberUpdatedState<(ActivityRelease, Boolean) -> Unit> { result, wasOpen ->
        pan.aim(scope, .5f, .31f, immediate = quiet)
        when (result) {
            ActivityRelease.Next -> step(1)
            ActivityRelease.Previous -> step(-1)
            ActivityRelease.Expand -> expand(true)
            ActivityRelease.Collapse -> expand(false)
            ActivityRelease.Restore -> expand(wasOpen)
        }
    }
    val input = remember { MutableInteractionSource() }
    val held by input.collectIsPressedAsState()
    val pressure = remember { RuneMotion() }
    LaunchedEffect(held, quiet) { pressure.aim(scope, if (held) 1f else 0f, .19f, immediate = quiet) }
    val shape = RoundedCornerShape(27.dp)
    val gesture = Modifier.activityDrag(item.key, { expanded }, { scroll.maxValue > 0 },
        expansion, pan, quiet) { result, open -> finish(result, open) }
    HomePane(Modifier.padding(horizontal = 12.dp, vertical = 4.dp).widthIn(max = 444.dp)
        .graphicsLayer {
            if (!quiet) {
                translationX = (pan.value - .5f) * 52.dp.toPx()
                scaleX = 1f - pressure.value * .035f
                scaleY = scaleX
            }
        }
        .clip(shape).then(gesture)
        .onPreviewKeyEvent {
            if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when {
                it.key == Key.Escape && expanded -> expand(false)
                it.key == Key.DirectionDown && !expanded -> expand(true)
                it.key == Key.DirectionRight && !expanded && items.size > 1 -> step(1)
                it.key == Key.DirectionLeft && !expanded && items.size > 1 -> step(-1)
                else -> return@onPreviewKeyEvent false
            }
            true
        }, shape) {
        val readout = readout(item)
        val ink = when (item) {
            is LiveItem.Timer -> Color(0xffffc068)
            is LiveItem.Player -> Color(0xffffa8be)
            is LiveItem.Posted -> if (item.row.ongoing is Ongoing.Clock) Color(0xffffc068) else Color(0xff82d7ff)
        }
        // One moving artwork layer, even during a reversal. The labels are
        // measured against the current width and never stretched or doubled.
        val resting = 94.dp + with(LocalDensity.current) { 72.sp.toDp() }
        Layout(modifier = Modifier.background(if (home.style.solid) Color(0xff101116) else Color(0xce04060d)),
            content = {
                CompactFace(item, readout, ink, index, items.size, input, expanded,
                    { if (item.canOpen) item.open(home.host) else expand(true) }, { expand(true) }, { step(1) })
                if (expanded || moving) {
                    ExpandedFace(home, item, readout, ink, scroll, index, items.size, expanded, expansion,
                        { expand(false) }, { step(1) })
                }
                Box(Modifier.size(50.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                    ActivityArt(home.host, item, 50.dp, ink)
                }
            }
        ) { children, constraints ->
            val t = expansion.value
            val start = resting.roundToPx().coerceIn(constraints.minWidth, constraints.maxWidth)
            val width = start + ((constraints.maxWidth - start) * t).roundToInt()
            val bounds = constraints.copy(minWidth = width, maxWidth = width, minHeight = 0)
            val compact = children.first().measure(bounds)
            val large = if (children.size == 3) children[1].measure(bounds) else null
            val side = 50.dp.roundToPx()
            val art = children.last().measure(Constraints.fixed(side, side))
            val height = compact.height + (((large?.height ?: compact.height) - compact.height) * t).roundToInt()
            layout(width, height) {
                if (large != null && t > .28f) large.placeWithLayer(0, 0) {
                    alpha = ((t - .28f) / .35f).coerceIn(0f, 1f)
                }
                if (t < .28f) compact.placeWithLayer(0, 0) { alpha = 1f - t / .28f }
                val target = 31.dp.toPx() + t * 19.dp.toPx()
                val left = (12.dp.toPx() + t * 4.dp.toPx()).roundToInt()
                val top = ((compact.height - 31.dp.toPx()) * .5f * (1f - t) + 16.dp.toPx() * t).roundToInt()
                art.placeRelativeWithLayer(left, top - scroll.value) {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = target / side
                    scaleY = scaleX
                }
            }
        }
    }
}

@Composable
private fun ActivityArt(host: HomeActivity, item: LiveItem, size: Dp, ink: Color) {
    when (item) {
        is LiveItem.Timer -> Symbol(Glyph.Alarm, size * .84f, ink)
        is LiveItem.Player -> Cover(item.track, Modifier.size(size))
        is LiveItem.Posted -> if (item.app != null) AppIcon(item.app, size, host.icons, preview = true)
        else Symbol(when (item.row.ongoing) {
            is Ongoing.Clock -> Glyph.Alarm
            Ongoing.State.Navigation -> Glyph.Location
            else -> Glyph.Notifications
        }, size * .82f, ink)
    }
}

@Composable
private fun CompactFace(
    item: LiveItem, readout: ActivityReadout, ink: Color, index: Int, count: Int,
    input: MutableInteractionSource, expanded: Boolean, tap: () -> Unit, expand: () -> Unit, next: () -> Unit
) {
    val details = if (count > 1) ", ${index + 1} of $count" else ""
    val behavior = if (expanded) Modifier.clearAndSetSemantics {} else Modifier
        .combinedClickable(input, indication = null, role = Role.Button, onClick = tap,
            onClickLabel = if (item.canOpen) "Open activity" else "Expand activity",
            onLongClickLabel = "Expand activity", onLongClick = expand)
        .semantics {
            contentDescription = "Live activity, ${item.title}"
            stateDescription = readout.text + details
            customActions = buildList {
                add(CustomAccessibilityAction("Expand activity") { expand(); true })
                if (count > 1) add(CustomAccessibilityAction("Next activity") { next(); true })
            }
        }
    Row(Modifier.fillMaxWidth().height(capsuleHeight()).then(behavior).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(31.dp))
        Box(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            readout.fraction?.let { fraction ->
                Box(Modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = .24f), CircleShape)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(ink, CircleShape))
                }
            }
        }
        Counter(readout.text, ink, Modifier)
        if (count > 1) {
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(6.dp).background(ink, CircleShape))
        }
    }
}

@Composable
private fun ExpandedFace(
    home: Home, item: LiveItem, readout: ActivityReadout, ink: Color, scroll: ScrollState,
    index: Int, count: Int, open: Boolean, expansion: RuneMotion, collapse: () -> Unit, next: () -> Unit
) {
    val guard = if (open) Modifier.semantics { paneTitle = "Activity details" }
        else Modifier.clearAndSetSemantics {}.focusProperties { canFocus = false }
    Column(Modifier.fillMaxWidth().then(guard).verticalScroll(scroll).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(50.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(item.title, color = Color.White, fontSize = 17.sp, lineHeight = 21.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                Text(item.subtitle, color = Color(0xffc8c9d1), fontSize = 14.sp, lineHeight = 18.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            GlassButton("Collapse activity", Glyph.Collapse) { if (open) collapse() }
        }
        if (item is LiveItem.Posted && item.row.body.isNotBlank()) {
            Text(item.row.body, color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, maxLines = 3,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
        }
        readout.fraction?.let { fraction ->
            Box(Modifier.fillMaxWidth().padding(top = 14.dp).height(5.dp)
                .background(Color.White.copy(alpha = .23f), CircleShape)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(ink, CircleShape))
            }
        }
        FlowRow(Modifier.fillMaxWidth().padding(top = 10.dp).graphicsLayer {
            alpha = ((expansion.value - .7f) / .3f).coerceIn(0f, 1f)
        },
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            itemVerticalAlignment = Alignment.CenterVertically) {
            Counter(readout.text, ink, Modifier)
            if (item is LiveItem.Player) {
                val transport = item.track.transport
                TransportButton(if (transport.pause) "Pause" else "Play", transport.toggleEnabled && open,
                    pause = transport.pause) {
                    if (open && home.host.interactive && home.host.hasWindowFocus() && home.host.unlocked()) {
                        home.host.sessions.toggle(item.track)
                    }
                }
            }
            if (item is LiveItem.Timer) Pill("Stop countdown") {
                if (open) home.host.stopCountdown(item.timer)
            }
            if (item.canOpen) Pill("Open") { if (open) item.open(home.host) }
            if (count > 1) {
                Text("${index + 1} / $count", color = Color.White, fontSize = 13.sp)
                GlassButton("Next activity", Glyph.Right) { if (open) next() }
            }
        }
    }
}

@Composable
private fun Counter(value: String, ink: Color, modifier: Modifier) {
    Text(value, modifier, color = ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
        maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFeatureSettings = "tnum"))
}
