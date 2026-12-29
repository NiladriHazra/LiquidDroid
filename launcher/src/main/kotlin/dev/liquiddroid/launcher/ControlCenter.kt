package dev.liquiddroid.launcher

import androidx.compose.foundation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import kotlinx.coroutines.delay
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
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
    if (home.style.showPlayer && !home.editingTools) ObserveMusic(host.sessions)
    LaunchedEffect(host, lifecycle, home.editingTools) {
        if (home.editingTools) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                host.readSliders()
                delay(1000)
            }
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
        .background(if (style.solid || !style.glassFor(HomeSurface.Controls)) Slate else Color.Black.copy(.24f))
        .safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxSize().padding(horizontal = 18.dp)
                .graphicsLayer {
                    if (!style.quiet) {
                        translationY = (home.controls - 1) * 120.dp.toPx()
                        scaleX = .89f + .11f * home.controls
                        scaleY = scaleX
                        transformOrigin = TransformOrigin(.85f, 0f)
                    }
                }
        ) {
            Row(Modifier.fillMaxWidth().then(dragHandle).padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(if (editing) "Edit controls" else "Control Center", color = Color.White,
                    fontSize = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.8).sp,
                    modifier = Modifier.weight(1f).semantics { heading() })
                Pill(if (editing) "Done" else "Edit", editing) {
                    home.expandedPlayer = false
                    home.editingTools = !editing
                }
                Spacer(Modifier.width(6.dp))
                GlassButton("Close Control Center", Glyph.Close) { home.showControls(false) }
            }
            Column(
                Modifier.weight(1f).verticalScroll(if (editing) editor else body).padding(bottom = 20.dp),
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
                        Text("Brightness affects Home only", color = Mist, fontSize = 13.sp,
                            modifier = Modifier.weight(1f))
                        if (host.overridesBrightness) Pill("Reset") { host.adjustLight(null) }
                    }
                    Spacer(Modifier.height(8.dp))
                } else {
                    Text("Hold and drag to reorder, or tap two controls to move one. Use the minus button to remove.",
                        color = Mist, fontSize = 15.sp, lineHeight = 21.sp,
                        modifier = Modifier.padding(bottom = 12.dp))
                }
                ToolGrid(home) { notifications = true }
                if (editing) {
                    Text("Panel layout", color = Color.White, fontWeight = FontWeight.Medium, fontSize = 19.sp,
                        modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp))
                    Choices("Panel layout", ControlLayout.entries, style.controls, { it.label }) {
                        home.store.customize(style.copy(controls = it))
                    }
                    Toggle("Show Now Playing", style.showPlayer) {
                        home.store.customize(style.copy(showPlayer = it))
                    }
                    Text("Add a control", color = Color.White, fontWeight = FontWeight.Medium, fontSize = 19.sp,
                        modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp))
                    Tool.entries.filter { it !in style.tools }.forEach { tool ->
                        MenuItem(tool.title, Glyph.valueOf(tool.name)) {
                            home.store.customize(style.copy(tools = style.tools + tool))
                        }
                    }
                    Pill("Reset controls") {
                        home.store.customize(style.copy(tools = defaultTools, controls = ControlLayout.Tiles, showPlayer = true))
                    }
                } else {
                    Text("Shortcuts open Android panels and apps.", color = Mist, fontSize = 13.sp,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 20.dp))
                }
            }
            Box(Modifier.fillMaxWidth().height(48.dp).then(dragHandle)
                .semantics { contentDescription = "Dismiss controls" }
                .press { home.showControls(false) }, Alignment.Center) {
                Box(Modifier.width(50.dp).height(5.dp).background(Mist, CircleShape))
            }
        }
    }
}

@Composable
private fun Level(title: String, value: Float, glyph: Glyph, min: Float = 0f, change: (Float) -> Unit) {
    val percent = (value * 100).roundToInt()
    var touching by remember { mutableStateOf(false) }
    val quiet = LocalStyle.current.quiet
    val translucent = !LocalStyle.current.solid && LocalStyle.current.glassFor(HomeSurface.Controls)
    val lift = remember { RuneMotion() }
    val motionScope = rememberCoroutineScope()
    LaunchedEffect(touching, quiet) {
        lift.aim(motionScope, if (touching && !quiet) 1f else 0f,
            if (touching) .155f else .225f, immediate = quiet)
    }
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    Box(Modifier.fillMaxWidth().height(56.dp)
        .graphicsLayer {
            scaleY = 1f + lift.value * .045f
            scaleX = 1f + lift.value * .019f
        }
        .semantics(mergeDescendants = true) {
            progressBarRangeInfo = ProgressBarRangeInfo(value, min..1f)
            contentDescription = title
            stateDescription = "$percent%"
            setProgress { change(it.coerceIn(min, 1f)); true }
        }
        .adjustOnDrag(title, {
            touching = true
            change(it.coerceAtLeast(min))
        }) { released ->
            touching = false
            released?.let { change(it.coerceAtLeast(min)) }
        }.clip(CircleShape).crystal(.5f, 1f)
        .drawWithCache {
            val fill = Brush.verticalGradient(listOf(Color.White, Color.White.copy(.81f)))
            val w = size.width * value
            val edge = if (rtl) size.width - w else w
            val lens = Brush.radialGradient(
                0f to Color.Transparent, .68f to Color.White.copy(.09f),
                .88f to Color.Black.copy(.14f), .96f to Color.White.copy(.62f), 1f to Color.Transparent,
                center = Offset(edge, size.height * .5f), radius = size.height * .46f)
            onDrawBehind {
                val x = if (rtl) size.width - w else 0f
                drawRect(fill, Offset(x, 0f), Size(w, size.height))
                if (translucent && lift.value > .001f) {
                    drawCircle(lens, size.height * .46f, Offset(edge, center.y), alpha = lift.value.coerceIn(0f, 1f))
                }
                if (touching) {
                    drawRoundRect(Color.White.copy(.82f), Offset(edge - 1.25.dp.toPx(), size.height * .32f),
                        Size(2.5.dp.toPx(), size.height * .36f), CornerRadius(2.dp.toPx()))
                }
            }
        }, contentAlignment = Alignment.CenterStart) {
        // Clip the ink at the exact fill edge, including at values bisecting a letter.
        for (filled in listOf(false, true)) {
            val ink = if (filled) Slate else Color.White
            Row(Modifier.fillMaxWidth().clearAndSetSemantics {}.drawWithContent {
                val start = (if (rtl) 1f - value else value) * size.width
                val leftSide = filled != rtl
                clipRect(left = if (leftSide) 0f else start, right = if (leftSide) start else size.width) {
                    this@drawWithContent.drawContent()
                }
            }.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Symbol(glyph, 23.dp, ink)
                Text(title, color = ink, fontSize = 14.sp, maxLines = 2,
                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
                Text("$percent%", color = ink, fontSize = 14.sp)
            }
        }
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
        home.store.customize(style.copy(tools = tools.reorder(from, to)))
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
                        val iconColor = if (!style.glassFor(HomeSurface.Controls)) Color.White else when (tool) {
                            Tool.Network, Tool.Wifi, Tool.Bluetooth -> Color(0xffaeeaff)
                            Tool.Battery, Tool.Location -> Color(0xffafffd6)
                            Tool.Camera, Tool.Display, Tool.Alarm -> Color(0xffffdf9f)
                            Tool.Notifications, Tool.Calendar -> Color(0xffffc5d5)
                            else -> Color(style.theme.accent)
                        }
                        val tileSurface = if (tile) Modifier.crystal(.28f, .95f) else Modifier
                        Column(
                            Modifier.weight(1f).press {
                                if (tool == Tool.Notifications) notifications() else home.host.open(tool)
                            }.then(tileSurface).heightIn(min = if (tile) 82.dp else 74.dp)
                                .padding(vertical = if (tile) 10.dp else 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            val shape = if (tile) Modifier.size(33.dp)
                                else Modifier.size(54.dp).crystal(.33f, .85f)
                            Box(shape, Alignment.Center) {
                                Symbol(glyph, 25.dp, iconColor)
                            }
                            Text(tool.title, color = Color.White, textAlign = TextAlign.Center,
                                fontSize = if (tile) 13.sp else 12.sp, lineHeight = 16.sp,
                                fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
                        }
                    } else {
                        val shape = RoundedCornerShape(21.dp)
                        val highlighted = picked == tool || target == tool
                        val lifted = picked == tool && grab != null
                        val scale = animateFloatAsState(if (lifted && !style.quiet) 1.055f else 1f,
                            spring(.77f, 645f), label = "Control lift")
                        Row(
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
                                            picked = null
                                        },
                                        onDragCancel = { picked = null; target = null; grab = null }
                                    ) { change, delta ->
                                        change.consume()
                                        point += delta
                                        target = bounds.entries.firstOrNull { it.value.contains(point) }?.key
                                    }
                                }
                                .graphicsLayer {
                                    val delta = if (lifted) point - (grab ?: point) else Offset.Zero
                                    translationX = delta.x
                                    translationY = delta.y
                                    scaleX = scale.value
                                    scaleY = scaleX
                                }
                                .clip(shape)
                                .background(when {
                                    lifted -> Slate
                                    highlighted -> Color.White.copy(.3f)
                                    else -> Frost
                                }).border(1.dp, if (highlighted) Accent else Frost, shape)
                                .semantics {
                                    selected = picked == tool
                                    stateDescription = "Position ${index + 1} of ${tools.size}"
                                    customActions = buildList {
                                        if (index > 0) add(CustomAccessibilityAction("Move earlier") { move(index, index - 1); true })
                                        if (index < tools.lastIndex) add(CustomAccessibilityAction("Move later") { move(index, index + 1); true })
                                    }
                                }
                                .clickable {
                                    if (picked == null) picked = tool else move(tools.indexOf(picked), index)
                                }.padding(start = 12.dp, top = 7.dp, bottom = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Symbol(glyph, 22.dp)
                                Text(tool.title, color = Mist, fontSize = 13.sp, lineHeight = 16.sp)
                            }
                            Box(Modifier.size(48.dp).semantics { contentDescription = "Remove ${tool.title}" }
                                .press { home.store.customize(style.copy(tools = tools - tool)) },
                                Alignment.Center) { Symbol(Glyph.Minus, 20.dp) }
                        }
                    }
                }
                repeat(columns - entries.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
