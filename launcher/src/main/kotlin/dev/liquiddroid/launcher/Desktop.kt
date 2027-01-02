package dev.liquiddroid.launcher

import androidx.compose.foundation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class HomeMetrics(
    val width: Dp, val icon: Dp, val row: Dp, val top: Dp, val dock: Dp, val navigation: Dp,
    val live: Boolean = false
)

@Composable
internal fun homeMetrics(width: Dp, height: Dp, style: Preferences, live: Boolean = false): HomeMetrics {
    val icon = (width * if (style.large) .179f else .158f).coerceIn(44.dp, 80.dp)
    val caption = if (style.labels) with(LocalDensity.current) { 19.sp.toDp() } else 2.dp
    val dock = (width * .251f).coerceIn(icon + 26.dp, icon + 44.dp)
    val top = if (live) capsuleHeight() + 8.dp else (height * .045f).coerceIn(10.dp, 44.dp)
    val navigation = (height * .084f).coerceIn(52.dp, 70.dp)
    val available = (height - dock - 7.dp - navigation - top) / 6
    val minimum = icon + caption + 5.dp
    val row = available.coerceIn(minimum, maxOf(minimum, width * .257f))
    return HomeMetrics(width, icon, row, top, dock, navigation, live)
}

@Composable
internal fun HomePage(home: Home, page: Int, apps: Map<String, App>, m: HomeMetrics) {
    val scroll = rememberScrollState()
    val feedback = LocalHapticFeedback.current
    val rows = if (page == 0) 4 else 6
    val widgets = page == 0 && home.style.widgets
    val visibleHeight = m.dock + m.navigation + 7.dp
    Box(Modifier.fillMaxSize().padding(top = if (m.live) m.top else 0.dp, bottom = visibleHeight), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.width(m.width).fillMaxHeight()
                .homeSwipes(home, scroll).verticalScroll(scroll)
                .pointerInput(home.editing) {
                    if (home.editing) return@pointerInput
                    detectTapGestures(onLongPress = {
                        if (!home.editing) {
                            feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            home.edit()
                        }
                    })
                }
                .padding(horizontal = m.width * .04f)
                .graphicsLayer {
                    if (!home.style.quiet) {
                        val offset = home.pager.currentPage - page + home.pager.currentPageOffsetFraction
                        val factor = 1f - .035f * abs(offset).coerceAtMost(1f)
                        scaleX = factor
                        scaleY = factor
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(if (m.live) 0.dp else m.top))
            if (widgets) {
                Widgets(home.host, Modifier.fillMaxWidth().height(m.row * 2).padding(horizontal = m.width * .027f))
            }
            if (home.style.minimal && !home.editing) MinimalPage(home, page, rows, apps)
            else repeat(rows) { row ->
                Row(Modifier.fillMaxWidth().height(m.row), verticalAlignment = Alignment.CenterVertically) {
                    repeat(4) { column ->
                        val slot = pageStart(page) + row * 4 + column
                        Cell(home, page, slot, apps[home.layout.cells[slot]], m.icon, Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

@Composable
internal fun DockPane(shape: DockShape, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    when (shape) {
        DockShape.Floating -> Box(modifier, contentAlignment = Alignment.Center, content = content)
        DockShape.Tray -> HomePane(modifier, clear = true, content = content)
        DockShape.Capsule -> HomePane(modifier, CircleShape, clear = true, content = content)
    }
}

@Composable
internal fun Dock(home: Home, apps: Map<String, App>, m: HomeMetrics) {
    val page = home.pager.currentPage.coerceAtMost(home.library - 1)
    Column(Modifier.fillMaxWidth().padding(horizontal = m.width * .041f).padding(bottom = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(m.navigation),
            horizontalArrangement = if (home.editing) Arrangement.SpaceBetween else Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically) {
            if (home.inspecting) {
                // This row is reserved for Back to plan and the other view.
            } else if (home.editing) {
                GlassButton("Add an app", Glyph.Plus) { home.browse(false) }
                GlassButton("Home settings", Glyph.Settings) { home.settings = true }
                if (page > 0) GlassButton("Previous page", Glyph.Left) { home.go(page - 1) }
                Text(if (home.grouping) "Group" else if (home.moving != null) "Place" else if (page == home.layout.pageCount) "New page"
                    else "Page ${page + 1}", fontSize = 13.sp, color = Color.White, maxLines = 1,
                    modifier = Modifier.weight(1f, fill = false))
                if (page < home.layout.pageCount) GlassButton("Next page", Glyph.Right) { home.go(page + 1) }
                Pill("Done", true) { home.finishEdit() }
            } else {
                Box(Modifier.weight(1f), Alignment.CenterStart) {
                    GlassButton("Control Center", Glyph.Controls) { home.showControls(true) }
                }
                PageNavigation(home, m)
                Box(Modifier.weight(1f), Alignment.CenterEnd) {
                    GlassButton("Home settings", Glyph.Settings) { home.settings = true }
                }
            }
        }
        val slots = dockSlots.filter { home.editing || apps[home.layout.cells[it]] != null }
        if (slots.isNotEmpty()) {
            DockPane(home.style.dock, Modifier.fillMaxWidth().height(m.dock)) {
                Row(Modifier.fillMaxSize().padding(horizontal = m.width * .015f),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    for (slot in slots) key(slot) {
                        Cell(home, -1, slot, apps[home.layout.cells[slot]], m.icon,
                            Modifier.width(m.width * .22f).fillMaxHeight())
                    }
                }
            }
        }

    }
}

// Phase offsets keep nearby icons from moving in unison. All visible slots
// share a single clock, with no frame requests once the last edit settles.
internal class EditMotion {
    private val time = Animatable(0f)
    private var start = 0f
    private var initial = 0f

    private fun envelope(now: Float): Float {
        val elapsed = now - start
        val attack = (elapsed / 95f).coerceIn(0f, 1f)
        val release = ((DURATION - elapsed) / 430f).coerceIn(0f, 1f)
        return (initial + (1f - initial) * attack) * release * release * (3f - 2f * release)
    }

    fun degrees(slot: Int): Float {
        val now = time.value
        val amplitude = envelope(now)
        if (amplitude == 0f) return 0f
        val halfCycle = 128 + (slot and 3) * 8
        val phase = now / halfCycle + .25f * ((slot * 5) and 7)
        return 1.45f * amplitude * kotlin.math.sin(Math.PI * phase).toFloat()
    }

    suspend fun play() {
        // If another edit arrives mid-swing, continue from its phase and
        // amplitude. A new edit at rest always starts perfectly level.
        initial = envelope(time.value)
        if (initial == 0f) time.snapTo(0f)
        start = time.value
        time.animateTo(start + DURATION, tween(DURATION, easing = LinearEasing))
    }

    private companion object { const val DURATION = 1920 }
}

internal val LocalEditMotion = compositionLocalOf<EditMotion?> { null }

@Composable
internal fun rememberEditMotion(home: Home): EditMotion? {
    if (!home.editing || home.settings || home.controlsVisible || home.menu != null ||
        home.pager.currentPage == home.library) return null
    val style = home.style
    if (style.quiet || !style.styling.hasGlass) return null
    if (!style.styling.full) {
        val visible = home.layout.pageIcons(home.pager.currentPage, includeGrid = true)
        if (home.host.apps.orEmpty().none { it.id in visible && it.installation in style.styling.selected }) {
            return null
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val motion = remember(lifecycle) { EditMotion() }
    LaunchedEffect(motion, home.pager.settledPage, home.layout, home.moving) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { motion.play() }
    }
    return motion
}

@Composable
private fun Modifier.iconMotion(home: Home, app: App?, interaction: MutableInteractionSource, slot: Int): Modifier {
    if (paintProbe == "icon") return this
    if (home.style.quiet || app == null || home.style.styling.icon(app.installation, home.style.finish) == IconTreatment.Android) return this
    val pressed by interaction.collectIsPressedAsState()
    val hover = home.hover == slot && home.dragging != null
    val scale = animateFloatAsState(when {
        hover -> 1.08f
        pressed -> .924f
        else -> 1f
    }, spring(dampingRatio = .72f, stiffness = 710f), label = "Icon lift")
    val motion = LocalEditMotion.current?.takeIf {
        !hover && (slot < 0 || pageOf(slot) == home.pager.currentPage)
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scaleX
        rotationZ = motion?.degrees(slot) ?: 0f
    }
}

@Composable
private fun Cell(home: Home, page: Int, slot: Int, app: App?, icon: Dp, modifier: Modifier) {
    val dock = slot < 0
    val interaction = remember { MutableInteractionSource() }
    val editing = home.editing
    if (!editing && !dock && app == null) {
        Spacer(modifier)
        return
    }
    val arrival = home.arrival
    val start = when (slot) {
        arrival?.slot -> arrival.shift
        arrival?.source -> arrival.swap
        else -> null
    }
    val shift = remember(slot) { Animatable(Offset.Zero, Offset.VectorConverter) }
    LaunchedEffect(arrival) {
        if (start != null && !home.style.quiet) {
            shift.snapTo(start)
            shift.animateTo(Offset.Zero, spring(.74f, 510f))
        } else shift.snapTo(Offset.Zero)
    }
    val focused = home.moving != null && home.moving == app?.id
    val hovered = home.hover == slot
    val shape = RoundedCornerShape(20)
    val location = if (dock) "Dock, position ${slot + 5}" else "Page ${page + 1}, position ${slot - pageStart(page) + 1}"
    val members = app?.let { home.layout.folders[it.id] }
    val label = if (members != null) "Folder, ${app.name}" else app?.name ?: if (home.moving != null) "Place app" else "Add app"
    DisposableEffect(page, slot) {
        onDispose { home.bounds.remove(slot); home.origins.remove(slot) }
    }
    Box(modifier
        .onGloballyPositioned { home.bounds[slot] = it.boundsInRoot() }
        .semantics { contentDescription = "$label, $location" }
        .then(if (focused || hovered) Modifier.background(Color.White.copy(.21f), shape)
            .border(1.5.dp, Color.White, shape) else Modifier)
        .combinedClickable(
            role = Role.Button, interactionSource = interaction, indication = null,
            onLongClickLabel = if (editing || app == null) null else "App options",
            onLongClick = if (editing || app == null) null else ({ home.menu = app }),
            onClick = { home.tap(slot, app) }
        ),
        contentAlignment = Alignment.Center
    ) {
        if (app == null) {
            HomePane(Modifier.size(icon), iconShape(icon), clear = true) {
                Symbol(if (home.moving != null) Glyph.Check else Glyph.Plus, 23.dp, Mist)
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    val selected = app.installation in home.style.styling.selected
                    if (when (paintProbe) {
                        "slot" -> true
                        "oneSlot" -> selected
                        "nativeSlot" -> !selected
                        "dockOnly" -> dock
                        else -> false
                    }) compositingStrategy = CompositingStrategy.Offscreen
                    alpha = if (home.dragging?.id == app.id) .25f else 1f
                    translationX = shift.value.x
                    translationY = shift.value.y
                }) {
                Box(Modifier.onGloballyPositioned { home.origins[slot] = it.boundsInRoot() }
                    .iconMotion(home, app, interaction, slot)) {
                    if (members == null) AppIcon(app, icon, home.host.icons, inDock = dock)
                    else HomePane(Modifier.size(icon), iconShape(icon), clear = true) {
                        val thumbnails = listOf(app) + members.mapNotNull { id ->
                            home.host.apps?.firstOrNull { it.id == id }
                        }
                        Column(Modifier.fillMaxSize().padding(icon * .09f)) {
                            thumbnails.chunked(2).forEach { pair ->
                                Row { pair.forEach { AppIcon(it, icon * .39f, home.host.icons, preview = true) } }
                            }
                        }
                    }
                    if (editing) {
                        Box(Modifier.offset((-3).dp, (-3).dp).size(20.dp).background(Color.White, CircleShape),
                            Alignment.Center) { Symbol(Glyph.Edit, 12.dp, Slate) }
                    }
                }
                if (!dock && home.style.labels && paintProbe != "labels") {
                    WallpaperText(if (members == null) app.name else "Folder", fontSize = 12.sp, lineHeight = 16.sp,
                        modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp).clearAndSetSemantics {})
                }
            }
        }
    }
}

// A second presentation of the same sparse page. Editing temporarily returns
// to that page's grid so a move never changes the saved slot numbering.
@Composable
private fun MinimalPage(home: Home, page: Int, rows: Int, apps: Map<String, App>) {
    val start = pageStart(page)
    val items = (start until start + rows * 4).mapNotNull { slot ->
        apps[home.layout.cells[slot]]
    }
    if (items.isEmpty()) {
        Pill("Add an app") { home.browse(false, start) }
    }
    items.forEach { app ->
        var origin by remember(app.id) { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
        Row(Modifier.fillMaxWidth().heightIn(min = 58.dp)
            .onGloballyPositioned { origin = it.boundsInRoot() }
            .combinedClickable(role = Role.Button, onLongClickLabel = "App options",
                onLongClick = { home.menu = app }, onClick = { if (app.id in home.layout.folders) home.menu = app else home.host.launchApp(app, origin) })
            .padding(vertical = 8.dp, horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!home.style.styling.full && app.installation in home.style.styling.selected) {
                AppIcon(app, 36.dp, home.host.icons)
                Spacer(Modifier.width(12.dp))
            }
            WallpaperText(if (app.id in home.layout.folders) "Folder · ${app.name}" else app.name, fontSize = 24.sp, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Start)
        }
    }
}

@Composable
private fun PageNavigation(home: Home, metrics: HomeMetrics) {
    val count = home.layout.pageCount
    val page = home.pager.currentPage.coerceIn(0, count - 1)
    val pinned = count > 1 && home.style.pageDots
    val swiping = home.pager.isScrollInProgress && count > 1
    // Keep the current page's offset read inside the gallery control. No
    // frame-driven recomposition of the app grid, its dock or the wallpaper.
    if (pinned || swiping) {
        val cap = (metrics.width * .918f - if (pinned) 174.dp else 112.dp).coerceAtLeast(52.dp)
        PageScrubber(home, Modifier.widthIn(max = cap).heightIn(min = 48.dp)
            .semantics { contentDescription = "Home pages" })
    }
    if (pinned) Spacer(Modifier.width(8.dp))
    if (pinned || !swiping) {
        val compact = pinned || LocalDensity.current.fontScale > 1.55f
        Box(Modifier.heightIn(min = 48.dp), Alignment.Center) {
            HomePane(Modifier.heightIn(min = if (compact) 48.dp else 34.dp)
                .widthIn(min = if (compact) 48.dp else 86.dp).semantics {
                    contentDescription = "Search App Library, page ${page + 1} of $count"
                    customActions = listOf(
                        CustomAccessibilityAction("Home settings") { home.settings = true; true },
                        CustomAccessibilityAction("Control Center") { home.showControls(true); true },
                        CustomAccessibilityAction("Edit Home Screen") { home.edit(); true }
                    )
                }, CircleShape, onClick = { home.browse(true) }, onLongClick = { home.settings = true }) {
                if (compact) Symbol(Glyph.Search, 21.dp, LocalContentColor.current)
                else Row(Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically) {
                    Symbol(Glyph.Search, 13.dp, LocalContentColor.current)
                    Text("Search", fontSize = 12.sp, lineHeight = 15.sp,
                        color = LocalContentColor.current, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}
