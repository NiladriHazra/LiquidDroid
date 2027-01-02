package dev.liquiddroid.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

@Composable
internal fun LockInspector(
    draft: LockDraft, modifier: Modifier, maxHeight: Dp,
    pick: () -> Unit, onAndroid: () -> Unit, onSecurity: () -> Unit
) {
    val part = draft.part
    val quiet = LocalStyle.current.quiet
    val scope = rememberCoroutineScope()
    val drag = remember(part) { RuneMotion() }
    val arrival = remember(part) { Animatable(if (quiet || part == null) 1f else 0f) }
    LaunchedEffect(part, quiet) {
        if (quiet) arrival.snapTo(1f) else arrival.animateTo(1f, tween(235, easing = HomeEase))
    }
    val bounds = modifier.padding(horizontal = 12.dp, vertical = 8.dp).heightIn(max = maxHeight)
        .graphicsLayer {
            if (!quiet) translationY = 19.dp.toPx() * (1 - arrival.value) + size.height * drag.value
            alpha = if (quiet) 1f else (.7f + .3f * arrival.value) * (1 - .55f * drag.value)
        }
    HomePane(bounds, shape = RoundedCornerShape(if (part == null) 38.dp else 30.dp)) {
        if (part == null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically) {
                @Composable fun RowScope.entry(item: LockPart, symbol: Glyph, label: String) {
                    Column(Modifier.weight(1f).heightIn(min = 55.dp).semantics { contentDescription = item.title }
                        .press { draft.part = item }, horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
                        Symbol(symbol, 21.dp, LocalContentColor.current)
                        FittedLabel(label, LocalContentColor.current, size = 13, weight = FontWeight.SemiBold)
                    }
                }
                entry(LockPart.Background, Glyph.Photos, "Wallpaper")
                entry(LockPart.Looks, Glyph.Wallpaper, "Looks")
                entry(LockPart.Options, Glyph.Controls, "Options")
            }
        } else {
            Column(Modifier.fillMaxWidth().semantics { paneTitle = part.title }) {
                Row(Modifier.fillMaxWidth().padding(start = 17.dp, end = 7.dp, top = 5.dp)
                    .pointerInput(part) {
                        detectVerticalDragGestures(onDragStart = { drag.snap(drag.value) },
                            onVerticalDrag = { change, delta ->
                                change.consume()
                                drag.snap((drag.value + delta / (size.height * 3)).coerceIn(0f, 1f))
                            }, onDragEnd = {
                                if (drag.value >= .32f) draft.part = null
                                else drag.aim(scope, 0f, .32f, immediate = quiet)
                            }, onDragCancel = { drag.aim(scope, 0f, .32f, immediate = quiet) })
                    }, verticalAlignment = Alignment.CenterVertically) {
                    Text(part.title, Modifier.weight(1f).semantics { heading() }, fontSize = 18.sp,
                        color = LocalContentColor.current, fontWeight = FontWeight.SemiBold)
                    if (part == LockPart.Time) {
                        GlassButton("Clock position", Glyph.Controls) { draft.part = LockPart.Position }
                        Spacer(Modifier.width(7.dp))
                    }
                    GlassButton("Close controls", Glyph.Close) { draft.part = null }
                }
                key(part) {
                    Column(Modifier.fillMaxWidth().weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)
                        .padding(bottom = 13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        LockPanel(part, draft, pick, onAndroid, onSecurity)
                    }
                }
            }
        }
    }
}

// Establish the interactive and selected semantics at the cell, independently
// from the sample's text or checkmark. Keep every tap target at least 48 dp.
@Composable
private fun Option(
    name: String, chosen: Boolean, modifier: Modifier = Modifier, select: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    val tint = LocalContentColor.current
    val shape = RoundedCornerShape(18.dp)
    Box(modifier.heightIn(min = 48.dp).clip(shape)
        .background(tint.copy(if (chosen) .18f else .06f))
        .then(if (chosen) Modifier.border(1.6.dp, tint.copy(.9f), shape) else Modifier)
        .semantics { contentDescription = name; selected = chosen }
        .press(select), contentAlignment = Alignment.Center, content = content)
}

@Composable
private fun <T> Grid(
    entries: List<T>, current: T?, columns: Int, label: (T) -> String, select: (T) -> Unit,
    content: @Composable BoxScope.(T) -> Unit
) {
    entries.chunked(columns).forEach { line ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            line.forEach { item ->
                Option(label(item), item == current, Modifier.weight(1f), { select(item) }) { content(item) }
            }
            repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun FaceOptions(draft: LockDraft) {
    val style = draft.design
    val tint = LocalContentColor.current
    DisposableEffect(draft) { onDispose { draft.endResize() } }
    Grid(ClockFont.entries, style.font, 4, { it.name }, { draft.change { copy(font = it) } }) {
        TimeNumerals("09", it, style.weight, tint, 36.dp, Modifier.padding(horizontal = 6.dp, vertical = 4.dp))
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("A", color = tint, fontSize = 14.sp)
        var thumb by remember { mutableStateOf<Float?>(null) }
        HomeLevel(thumb ?: style.size.ordinal.toFloat(), { next ->
            thumb = next
            val size = ClockSize.entries[next.roundToInt().coerceIn(0, 2)]
            draft.resize(size)
        }, Modifier.weight(1f).semantics {
            contentDescription = "Clock size"
            stateDescription = style.size.name
        }, 0f..2f, finished = { thumb = null; draft.endResize() })
        Text("A", color = tint, fontSize = 24.sp)
    }
    Grid(ClockWeight.entries, style.weight, 3, { it.name }, { draft.change { copy(weight = it) } }) {
        FittedLabel(it.name, tint, Modifier.padding(horizontal = 4.dp), size = 16, weight = FontWeight(it.value))
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.SpaceEvenly) {
        ClockInk.entries.forEach { ink ->
            val chosen = style.ink == ink
            Box(Modifier.size(48.dp).semantics { contentDescription = ink.name; selected = chosen }
                .press { draft.change { copy(ink = ink) } }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(36.dp).background(Color(ink.argb), CircleShape)
                    .border(1.dp, tint.copy(.4f), CircleShape), contentAlignment = Alignment.Center) {
                    if (chosen) Symbol(Glyph.Check, 21.dp, if (ink == ClockInk.Ink) Color.White else Slate)
                }
            }
        }
    }
}

@Composable
private fun PictureOptions(draft: LockDraft, preset: Boolean) {
    val style = draft.design
    val tint = LocalContentColor.current
    val pictures = LockLook.entries.map { it to it.applyTo(style) }
    val active = pictures.find { (_, item) ->
        if (preset) style == item else style.art == item.art && style.sky == item.sky
    }
    Grid(pictures, active, 3, { it.first.name }, { (look, wallpaper) ->
        draft.change {
            if (preset) look.applyTo(this) else copy(sky = wallpaper.sky, art = wallpaper.art, photo = null)
        }
    }) { (look, item) ->
        Column(Modifier.fillMaxWidth().padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(55.dp).clip(RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center) {
                ArtSwatch(item, Modifier.matchParentSize())
                if (preset) TimeNumerals("09", item.font, item.weight, Color(item.ink.argb), 36.dp, lifted = true)
            }
            FittedLabel(look.name, tint, Modifier.padding(vertical = 4.dp), size = 13)
        }
    }
}

@Composable
private fun LockPanel(
    part: LockPart, draft: LockDraft, pick: () -> Unit, onAndroid: () -> Unit, onSecurity: () -> Unit
) {
    val style = draft.design
    val tint = LocalContentColor.current
    @Composable fun link(text: String, icon: Glyph, action: () -> Unit) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).press(action).padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Symbol(icon, 21.dp, tint)
            Text(text, Modifier.weight(1f), color = tint, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Symbol(Glyph.Right, 17.dp, tint)
        }
    }
    @Composable fun toggle(text: String, on: Boolean, change: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .toggleable(on, role = Role.Switch, onValueChange = change).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), color = tint, fontSize = 16.sp)
            HomeSwitch(on, change)
        }
    }
    @Composable fun hint(text: String) {
        Text(text, Modifier.padding(horizontal = 6.dp, vertical = 5.dp), color = tint, fontSize = 14.sp,
            lineHeight = 19.sp)
    }
    when (part) {
        LockPart.Time -> FaceOptions(draft)
        LockPart.Position -> {
            Grid(ClockPosition.entries, style.position, 3, { it.name },
                { draft.change { copy(position = it) } }) { slot ->
                Column(Modifier.height(90.dp).padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.weight(1f).width(38.dp).border(1.dp, tint.copy(.5f), RoundedCornerShape(9.dp))) {
                        Box(Modifier.align(androidx.compose.ui.BiasAlignment(0f, slot.fraction * 2 - 1f))
                            .padding(5.dp).width(28.dp).height(9.dp).background(tint, CircleShape))
                    }
                    FittedLabel(slot.name, tint, Modifier.padding(top = 4.dp), size = 14)
                }
            }
            if (style.hasRidge && !style.contrast && !LocalStyle.current.solid)
                toggle("Depth behind the fold", style.depth) { draft.change { copy(depth = it) } }
            link("Clock face and color", Glyph.Edit) { draft.part = LockPart.Time }
        }
        LockPart.Date -> Grid(LockDate.entries, style.date, 2, { it.name },
            { draft.change { copy(date = it) } }) { FittedLabel(it.name, tint) }
        LockPart.Widgets -> Grid(GlanceWidget.entries, style.widgets, 2, { it.name },
            { draft.change { copy(widgets = it) } }) {
            FittedLabel(when (it) {
                GlanceWidget.Both -> "Charge + alarm"
                GlanceWidget.Week -> "Week number"
                GlanceWidget.Progress -> "Day of year"
                else -> it.name
            }, tint, Modifier.padding(horizontal = 6.dp), size = 15)
        }
        LockPart.Left, LockPart.Right -> {
            val left = part == LockPart.Left
            val current = if (left) style.left.takeIf { style.leftVisible } else style.right.takeIf { style.rightVisible }
            Grid(LockStyle.shortcuts + null, current, 2, { it?.title ?: "None" },
                { draft.change { assign(left, it) } }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Symbol(if (it == null) Glyph.Close else Glyph.valueOf(it.name), 19.dp, tint)
                    FittedLabel(it?.title ?: "None", tint, size = 14)
                }
            }
        }
        LockPart.Alerts -> {
            toggle("Show notification count", style.counts) { draft.change { copy(counts = it) } }
            hint("With alert access, Home shows only a count after Android unlocks. App names and messages stay hidden.")
        }
        LockPart.Background -> {
            link("Choose a photo", Glyph.Photos, pick)
            PictureOptions(draft, preset = false)
            hint("Home keeps a private copy of the selected photo on this device.")
        }
        LockPart.Looks -> {
            PictureOptions(draft, preset = true)
            link("Reset design", Glyph.Undo) { draft.change { LockStyle() } }
        }
        LockPart.Options -> {
            hint("This design belongs to Liquid Home. Android handles your lock screen and authentication.")
            toggle("Show after unlock", style.afterUnlock) { draft.change { copy(afterUnlock = it) } }
            toggle("Increase contrast", style.contrast) { draft.change { copy(contrast = it) } }
            link("Notification privacy", Glyph.Notifications) { draft.part = LockPart.Alerts }
            link("Clock position and depth", Glyph.Display) { draft.part = LockPart.Position }
            toggle("Charging clock", style.bedside) { draft.change { copy(bedside = it) } }
            hint("When Liquid Home is the default, the charging clock can appear after unlock in landscape. Android’s screen timeout still applies.")
            link("Preview charging clock", Glyph.Alarm) {
                draft.bedside = true
                draft.preview = true
            }
            link("Preview wallpaper in Android", Glyph.Wallpaper) { draft.wallpaper = true }
            link("Android wallpaper settings", Glyph.Photos, onAndroid)
            link("Android security", Glyph.Settings, onSecurity)
        }
    }
}
