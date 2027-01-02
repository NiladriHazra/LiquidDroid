package dev.liquiddroid.launcher

import androidx.compose.foundation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
internal fun ControlCenter(home: Home) {
    val host = home.host
    var notifications by rememberSaveable { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    if (notifications) {
        NotificationSettings(home) { notifications = false }
        return
    }
    if (home.style.showPlayer && !home.editingTools && host.interactive && !home.inspecting) ObserveMusic(host.sessions)
    LaunchedEffect(host, lifecycle, home.editingTools) {
        if (home.editingTools) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            host.observeLevels()
        }
    }
    val dragHandle = Modifier.controlHandle(home)
    val editing = home.editingTools
    val style = home.style
    val body = rememberScrollState()
    val editor = rememberScrollState()
    LaunchedEffect(editing) {
        if (editing) editor.scrollTo(0)
    }
    Box(Modifier.fillMaxSize().blockBackground()
        .semantics {
            paneTitle = if (editing) "Edit controls" else "Control Center"
            dismiss { home.showControls(false); true }
        }
        .graphicsLayer { alpha = home.controls }
        .background(if (style.solid || !style.glassFor(HomeSurface.Controls)) Slate else Color.Black.copy(ControlShade))
        .safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxSize()
                .graphicsLayer {
                    if (!style.quiet) {
                        translationY = (home.controls - 1) * 120.dp.toPx()
                        scaleX = .89f + .11f * home.controls
                        scaleY = scaleX
                        transformOrigin = TransformOrigin(.85f, 0f)
                    }
                }
        ) {
            HomeHeader(if (editing) "Edit controls" else "Control Center",
                Modifier.fillMaxWidth().then(dragHandle).padding(vertical = 9.dp),
                navigation = { GlassButton("Close Control Center", Glyph.Close) { home.showControls(false) } }) {
                Pill(if (editing) "Done" else "Edit", editing) {
                    home.expandedPlayer = false
                    home.editingTools = !editing
                }
            }
            Column(
                Modifier.weight(1f).verticalScroll(if (editing) editor else body)
                    .padding(horizontal = 18.dp).padding(bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (!editing) {
                    if (style.showPlayer) {
                        MusicPanel(home)
                        Spacer(Modifier.height(14.dp))
                    }
                    Level("Home brightness", host.brightness, Glyph.Display, .08f, host::adjustLight)
                    Spacer(Modifier.height(10.dp))
                    if (host.fixedVolume) {
                        Pill("Open volume panel") { host.open(Tool.Sound) }
                    } else {
                        Level("Media volume", host.volume, Glyph.Sound, change = host::adjustVolume)
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        WallpaperText("Brightness affects Home only", fontSize = 13.sp, maxLines = Int.MAX_VALUE,
                            textAlign = TextAlign.Start, fontWeight = FontWeight.Normal,
                            modifier = Modifier.weight(1f))
                        if (host.overridesBrightness) Pill("Reset") { host.adjustLight(null) }
                    }
                    Spacer(Modifier.height(8.dp))
                } else {
                    WallpaperText("Hold and drag to reorder, or tap two controls to move one. Use the minus button to remove.",
                        textAlign = TextAlign.Start, fontWeight = FontWeight.Normal, maxLines = Int.MAX_VALUE,
                        fontSize = 15.sp, lineHeight = 21.sp,
                        modifier = Modifier.padding(bottom = 12.dp))
                }
                ToolGrid(home) { notifications = true }
                if (editing) {
                    WallpaperText("Panel layout", fontSize = 19.sp, textAlign = TextAlign.Start, maxLines = Int.MAX_VALUE,
                        modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp))
                    Choices("Panel layout", ControlLayout.entries, style.controls, { it.label }) {
                        home.store.customize(home.style.copy(controls = it))
                    }
                    Toggle("Show Now Playing", style.showPlayer) {
                        home.store.customize(home.style.copy(showPlayer = it))
                    }
                    WallpaperText("Add a control", fontSize = 19.sp, textAlign = TextAlign.Start, maxLines = Int.MAX_VALUE,
                        modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp))
                    Tool.entries.filter { it !in style.tools }.forEach { tool ->
                        MenuItem(tool.title, Glyph.valueOf(tool.name)) {
                            val current = home.style
                            if (tool !in current.tools) home.store.customize(current.copy(tools = current.tools + tool))
                        }
                    }
                    Pill("Reset controls") {
                        home.store.customize(home.style.copy(tools = defaultTools, controls = ControlLayout.Tiles, showPlayer = true))
                    }
                } else {
                    WallpaperText("Shortcuts open Android panels and apps.", fontSize = 13.sp, maxLines = Int.MAX_VALUE,
                        fontWeight = FontWeight.Normal, modifier = Modifier.padding(top = 20.dp))
                }
            }
            if (home.inspecting) Spacer(Modifier.height(66.dp))
            else Box(Modifier.fillMaxWidth().height(48.dp).then(dragHandle)
                .semantics { contentDescription = "Dismiss controls" }
                .press { home.showControls(false) }, Alignment.Center) {
                WallpaperInk { position, ink ->
                    Box(Modifier.width(50.dp).height(5.dp).then(position).background(ink.copy(.82f), CircleShape))
                }
            }
        }
    }
}

@Composable
private fun Level(title: String, value: Float, glyph: Glyph, min: Float = 0f, change: (Float) -> Unit) {
    val percent = (value * 100).roundToInt()
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        // Keep text away from the moving fill, including at large font scales.
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
            WallpaperInk { position, ink -> Box(position) { Symbol(glyph, 18.dp, ink) } }
            WallpaperText(title, fontSize = 15.sp, textAlign = TextAlign.Start, maxLines = Int.MAX_VALUE,
                modifier = Modifier.weight(1f).padding(horizontal = 9.dp))
            WallpaperText("$percent%", fontSize = 14.sp)
        }
        Spacer(Modifier.height(6.dp))
        HomeLevel(value.coerceIn(min, 1f), change, Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .semantics { contentDescription = title; stateDescription = "$percent%" },
            min..1f, volume = glyph == Glyph.Sound)
    }
}

@Composable
private fun ToolGrid(home: Home, notifications: () -> Unit) {
    val style = home.style
    val editing = home.editingTools
    val tools = style.tools
    val haptic = LocalHapticFeedback.current
    val bounds = remember(tools, editing) { mutableMapOf<Tool, Rect>() }
    var picked by remember(tools, editing) { mutableStateOf<Tool?>(null) }
    var point by remember { mutableStateOf(Offset.Zero) }
    var grab by remember(tools, editing) { mutableStateOf<Offset?>(null) }
    var target by remember(tools, editing) { mutableStateOf<Tool?>(null) }
    fun move(from: Int, to: Int) {
        // Pointer input survives a change to layout or player visibility. Only
        // reorder the same shortcut list, applying it to the latest preferences.
        val current = home.style
        if (current.tools == tools) home.store.customize(current.copy(tools = tools.reorder(from, to)))
        picked = null
        target = null
    }
    val columns = if (editing) 2 else style.controls.columns
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tools.chunked(columns).forEachIndexed { row, entries ->
            Row(Modifier.fillMaxWidth().zIndex(if (grab != null && entries.any { it == picked }) 1f else 0f),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                entries.forEachIndexed { col, tool ->
                    val index = row * columns + col
                    val glyph = Glyph.valueOf(tool.name)
                    if (!editing) {
                        val tile = style.controls == ControlLayout.Tiles
                        val open: () -> Unit = {
                            if (tool == Tool.Notifications) notifications() else home.host.open(tool)
                        }
                        if (tile) {
                            HomePane(
                                Modifier.weight(1f).heightIn(min = 88.dp),
                                onClick = open
                            ) {
                                Column(Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally) {
                                    Symbol(glyph, 26.dp, LocalContentColor.current)
                                    Text(tool.title, color = LocalContentColor.current, textAlign = TextAlign.Center,
                                        fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(top = 7.dp))
                                }
                            }
                        } else {
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                GlassButton(tool.title, glyph, open)
                                WallpaperText(tool.title, maxLines = Int.MAX_VALUE,
                                    fontSize = 12.sp, lineHeight = 16.sp,
                                    modifier = Modifier.padding(top = 6.dp).clearAndSetSemantics {})
                            }
                        }
                    } else {
                        val highlighted = picked == tool || target == tool
                        val lifted = picked == tool && grab != null
                        val scale = animateFloatAsState(if (lifted && !style.quiet) 1.055f else 1f,
                            spring(.77f, 645f), label = "Control lift")
                        // Keep drag, tap and keyboard actions on one stable parent. The
                        // surface underneath uses the same material as a live control.
                        HomePane(
                            Modifier.weight(1f).heightIn(min = 76.dp).zIndex(if (lifted) 1f else 0f)
                                .onGloballyPositioned { bounds[tool] = it.boundsInRoot() }
                                .pointerInput(tool, tools) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            picked = tool
                                            point = it + (bounds[tool]?.topLeft ?: Offset.Zero)
                                            target = null
                                            grab = point
                                        },
                                        onDragEnd = {
                                            grab = null
                                            target?.let { move(index, tools.indexOf(it)) }
                                            target = null
                                            picked = null
                                        },
                                        onDragCancel = { picked = null; target = null; grab = null }
                                    ) { change, delta ->
                                        change.consume()
                                        point += delta
                                        target = bounds.entries.firstOrNull { it.key != tool && it.value.contains(point) }?.key
                                    }
                                }
                                .graphicsLayer {
                                    val delta = if (lifted) point - (grab ?: point) else Offset.Zero
                                    translationX = delta.x
                                    translationY = delta.y
                                    scaleX = scale.value
                                    scaleY = scaleX
                                }
                                .semantics {
                                    selected = picked == tool
                                    stateDescription = "Position ${index + 1} of ${tools.size}"
                                    customActions = buildList {
                                        if (index > 0) add(CustomAccessibilityAction("Move earlier") { move(index, index - 1); true })
                                        if (index < tools.lastIndex) add(CustomAccessibilityAction("Move later") { move(index, index + 1); true })
                                    }
                                }
                                .clickable(interactionSource = null, indication = null, role = Role.Button) {
                                    if (picked == null) picked = tool else move(tools.indexOf(picked), index)
                                },
                            clear = highlighted
                        ) {
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 9.dp, bottom = 9.dp, end = 9.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).padding(end = 4.dp)) {
                                    Symbol(if (highlighted) Glyph.Check else glyph, 22.dp,
                                        if (highlighted) Accent else LocalContentColor.current)
                                    Text(tool.title, color = LocalContentColor.current, fontSize = 14.sp, lineHeight = 17.sp,
                                        modifier = Modifier.padding(top = 4.dp))
                                }
                                GlassButton("Remove ${tool.title}", Glyph.Minus) {
                                    home.store.customize(home.style.copy(tools = home.style.tools - tool))
                                }
                            }
                        }
                    }
                }
                repeat(columns - entries.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
