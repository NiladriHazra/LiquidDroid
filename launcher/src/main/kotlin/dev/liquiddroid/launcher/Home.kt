package dev.liquiddroid.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import dev.liquiddroid.portable.rememberRuneBackdrop
import dev.liquiddroid.portable.runeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Stable
internal class Home(
    val host: HomeActivity,
    val pager: PagerState,
    private val scope: CoroutineScope,
    editMode: MutableState<Boolean>,
    private val proposed: Preferences? = null,
    settingsState: MutableState<Boolean> = mutableStateOf(false)
) {
    val store get() = host.store
    val style get() = if (proposed == null) store.style else store.effective(proposed)
    val inspecting get() = proposed != null
    var inspection by mutableStateOf<PlanInspection?>(null)
    val layout get() = store.layout ?: Layout(emptyMap())
    var editing by editMode
    var grouping by mutableStateOf(false)
    var moving by mutableStateOf<String?>(null)
    // Keep the departing sheet's content stable. A second long press on the
    // same installation starts a fresh menu even during the dismissal spring.
    var menuSession by mutableStateOf<AppMenuSession?>(null)
        private set
    var menu: App?
        get() = menuSession?.app
        set(value) { menuSession = value?.let(::AppMenuSession) }
    var settings by settingsState
    var glance by mutableStateOf(false)
    var planning by mutableStateOf(false)
    var query by mutableStateOf("")
    var focusSearch by mutableStateOf(false)
    var pickSlot by mutableStateOf<Int?>(null)
    val library get() = layout.pageCount + if (editing) 1 else 0

    // Only bounds of currently composed slots are kept, in the same root coordinate space.
    val bounds = mutableStateMapOf<Int, Rect>()
    val origins = mutableMapOf<Int, Rect>()
    var dragging by mutableStateOf<App?>(null)
    var finger by mutableStateOf(Offset.Zero)
    fun hit(point: Offset) = bounds.entries.firstOrNull {
        (it.key < 0 || pageOf(it.key) == pager.currentPage) && it.value.contains(point)
    }?.key
    val hover by derivedStateOf { if (dragging == null || pager.isScrollInProgress) null else hit(finger) }
    var arrival by mutableStateOf<Arrival?>(null)

    private val sheet = RuneMotion()
    val controls get() = sheet.value
    // Layout and accessibility only need the two threshold crossings. Read the
    // continuous value inside graphicsLayer so a drag never rebuilds every cell.
    val controlsVisible by derivedStateOf { controls > 0f }
    fun finishSettle() = sheet.finish()
    var editingTools by mutableStateOf(false)
    var expandedPlayer by mutableStateOf(false)
    var notifications by mutableStateOf(false)

    private var activeDrag: ControlDrag? = null

    fun beginControlDrag() = ControlDrag(controls, sheet.target == 1f).also { activeDrag = it }

    fun moveControls(drag: ControlDrag, deltaDp: Float) {
        if (drag !== activeDrag) return
        drag.move(deltaDp)
        sheet.snap(drag.progress)
    }

    fun endControlDrag(drag: ControlDrag, velocityDp: Float?) {
        if (drag === activeDrag) drag.finish(velocityDp, ::showControls)
    }

    fun showControls(open: Boolean, velocity: Float? = null) {
        activeDrag = null
        if (open) {
            focusSearch = false
        } else {
            editingTools = false
            notifications = false
            expandedPlayer = false
        }
        sheet.aim(scope, if (open) 1f else 0f, .36f, velocity, style.quiet)
    }

    fun go(page: Int, instant: Boolean = false) {
        scope.launch {
            if (instant || style.quiet) pager.scrollToPage(page)
            else pager.animateScrollToPage(page, animationSpec = tween(285, easing = FastOutSlowInEasing))
        }
    }

    fun browse(search: Boolean, slot: Int? = null) {
        pickSlot = slot
        focusSearch = search
        query = ""
        go(library)
    }

    fun closeLibrary() {
        val slot = pickSlot
        pickSlot = null
        focusSearch = false
        query = ""
        go(if (slot == null) 0 else pageOf(slot))
    }

    fun edit(id: String? = null, folder: Boolean = false) {
        grouping = folder
        val fromLibrary = pager.currentPage == library
        menu = null
        settings = false
        editing = true
        moving = id
        if (fromLibrary) go(pageOf(id?.let(layout::slotOf) ?: 0))
    }

    fun finishEdit() {
        if (pager.currentPage >= layout.pageCount) go(layout.pageCount - 1, true)
        editing = false
        grouping = false
        dragging = null
        arrival = null
        moving = null
        pickSlot = null
    }

    fun place(app: String, slot: Int) {
        if (grouping && moving == app) {
            val grouped = layout.group(app, slot)
            if (grouped == layout) {
                host.note("Choose another app or a folder with space")
                return
            }
            store.arrange(grouped)
            grouping = false
            moving = null
            dragging = null
            menu = null
            return
        }
        val origin = layout.slotOf(app)
        val old = origin?.let { bounds[it] }
        val dest = bounds[slot]
        if (!style.quiet && dest != null && origin != slot) {
            val from = if (dragging?.id == app) finger else old?.center
            if (from != null && (from - dest.center).getDistance() < dest.width * 5f) {
                arrival = Arrival(slot, from - dest.center, origin, old?.center?.let { dest.center - it })
            }
        }
        store.arrange(layout.move(app, slot))
        moving = null
        dragging = null
        menu = null
    }

    fun tap(slot: Int, app: App?) {
        val selected = moving
        when {
            grouping && selected != null -> place(selected, slot)
            editing && selected != null && app?.id != selected -> place(selected, slot)
            editing && app != null -> menu = app
            app == null -> browse(false, slot)
            app.id in layout.folders -> menu = app
            else -> host.launchApp(app, origins[slot])
        }
    }

    fun reset() {
        glance = false
        showControls(false)
        inspection = null
        planning = false
        settings = false
        menu = null
        finishEdit()
        query = ""
        focusSearch = false
        go(0, true)
    }

    fun back() {
        when {
            glance -> glance = false
            menu != null -> menu = null
            inspection != null -> inspection = null
            planning -> planning = false
            settings -> settings = false
            expandedPlayer -> expandedPlayer = false
            editingTools -> editingTools = false
            controls > 0 -> showControls(false)
            pager.currentPage == library -> closeLibrary()
            moving != null -> { moving = null; grouping = false }
            editing -> finishEdit()
            else -> go(0)
        }
    }
}

@Composable
internal fun StartingHome() {
    Box(Modifier.fillMaxSize().background(Slate), Alignment.Center) {
        // The user’s motion preference is still loading. Keep startup static.
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(R.drawable.home_symbol),
            contentDescription = "Liquid Home", modifier = Modifier.size(88.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LiquidHome(host: HomeActivity) {
    val scope = rememberCoroutineScope()
    val pages = host.store.layout?.pageCount ?: 1
    // The final page is always the library. Editing inserts one uncommitted page before it.
    val editing = remember { mutableStateOf(false) }
    val pager = rememberPagerState { pages + if (editing.value) 2 else 1 }
    val settingsState = rememberSaveable { mutableStateOf(false) }
    val home = remember { Home(host, pager, scope, editing, settingsState = settingsState) }
    // Render a pending plan with the real page and panel. The preview has
    // its own pager, edit state and motion scope, but never a second host.
    val inspection = home.inspection?.takeIf { home.planning && home.settings }
    val scene = if (inspection == null) home else {
        val previewScope = rememberCoroutineScope()
        val previewPager = rememberPagerState { pages + 1 }
        val preview = remember(inspection.style) {
            Home(host, previewPager, previewScope, mutableStateOf(false), inspection.style)
        }
        LaunchedEffect(preview, inspection.panel) { preview.showControls(inspection.panel) }
        preview
    }
    val style = scene.style
    // The player and activity capsule share a single set of controller callbacks.
    // No subscription while covered, backgrounded, or displaying a proposed layout.
    if (host.interactive && !home.glance && !home.settings && !scene.inspecting) {
        val active = home.store.alertPolicy
        val panel = home.controlsVisible && style.showPlayer && !home.editingTools && !home.notifications
        val desktop = active.playback && !home.controlsVisible && !home.editing &&
            home.menu == null && pager.currentPage != home.library
        if (panel || desktop) {
            val filter = remember(active, host.apps) { host.alertFilter() }
            ObserveMusic(host.sessions, filter, active.playback)
        }
    }
    // Only reveal Home after Android has dismissed its own keyguard.
    val reveal = remember { Animatable(1f) }
    LaunchedEffect(host.wake) {
        if (host.wake > 0) {
            home.showControls(false)
            home.finishSettle()
            if (host.interactive && host.isHome && home.store.lockStyle.afterUnlock &&
                !home.settings && !home.editing && home.menu == null) home.glance = true
            if (!style.quiet) {
                reveal.snapTo(0f)
                reveal.animateTo(1f, tween(310, easing = HomeEase))
            }
        }
    }
    LaunchedEffect(style.quiet) { if (style.quiet) reveal.snapTo(1f) }
    val backdrop = if (PortableLenses) rememberRuneBackdrop() else null
    var window by remember { mutableStateOf(IntSize.Zero) }
    val photo = rememberPhoto(style.sky.file)
    val wall = rememberWallpaper(style.sky, window, photo)
    val field = if (paintProbe == "fit" && wall != null) remember(wall) {
        WallpaperFrame(android.graphics.Bitmap.createScaledBitmap(wall.bitmap, wall.size.width, wall.size.height, true), wall.window)
    } else wall
    val pack = rememberIconPack(host, style.iconPack)
    val hasGlass = style.needsGlass && !style.solid
    val lens = rememberOptics(if (hasGlass) wall?.bitmap else null, window)
    val launch = host.launch
    val zoom = remember { Animatable(0f) }
    LaunchedEffect(launch, style.quiet) {
        when {
            launch == null || style.quiet -> {
                zoom.snapTo(0f)
                if (launch != null) host.finishLaunch(launch)
            }
            launch.returning -> {
                zoom.snapTo(1f)
                zoom.animateTo(0f, spring(.75f, 470f))
                host.finishLaunch(launch)
            }
            else -> {
                // Android has already accepted the request. Never delay a launch
                // for decoration, or hold a zoomed page if the caller stays visible.
                zoom.animateTo(1f, spring(.83f, 865f))
                zoom.animateTo(0f, spring(.80f, 410f))
                host.finishLaunch(launch)
            }
        }
    }
    val density = LocalDensity.current
    val blur = remember(density, style.solid, style.quiet, style.glassFor(HomeSurface.Controls)) {
        if (android.os.Build.VERSION.SDK_INT >= 31 && !style.solid && !style.quiet && style.glassFor(HomeSurface.Controls))
            Array(9) { index ->
                val radius = with(density) { (index * 2.5f).dp.toPx() }
                if (index == 0) null else BlurEffect(radius, radius, TileMode.Clamp)
            }
        else null
    }
    // Keep the sensor stopped when the visible surface has no light-sensitive
    // content. The gallery handles its own press feedback on Control Center.
    val portablePanel = lens != null
    val motionVisible by remember(home, portablePanel) {
        derivedStateOf {
            if (home.glance || home.settings || home.menu != null || host.apps.isNullOrEmpty()) return@derivedStateOf false
            val page = pager.currentPage
            val surface = when {
                home.controlsVisible -> HomeSurface.Controls
                page == home.library -> HomeSurface.Library
                else -> HomeSurface.Dock
            }
            home.style.motionTarget(surface, portablePanel) { selected, includeGrid ->
                val apps = host.apps.orEmpty()
                if (surface == HomeSurface.Library) {
                    val search = AppSearch(home.query)
                    apps.any { (selected == null || it.installation in selected) && it.rank(search) >= 0 }
                } else {
                    val visible = home.layout.pageIcons(page, includeGrid || home.editing)
                    apps.any { it.id in visible && (selected == null || it.installation in selected) }
                }
            }
        }
    }
    val light = rememberLight(host, style.quiet || !hasGlass, motionVisible)
    LaunchedEffect(style.quiet) { if (style.quiet) home.finishSettle() }
    LaunchedEffect(home.arrival) {
        if (home.arrival != null) { delay(620); home.arrival = null }
    }
    LaunchedEffect(host.homePress) { if (host.homePress > 0) home.reset() }
    // The pager can retain the offscreen text field after navigation. Dismiss the IME
    // explicitly so the dock remains reachable on both tap and swipe dismissal.
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val overlay = home.glance || home.settings || home.controlsVisible
    // Do this only on navigation. A keyboard opened by search in a panel
    // must not trigger the Library cleanup and immediately dismiss itself.
    LaunchedEffect(pager.targetPage, home.library, overlay) {
        if (pager.targetPage != home.library || overlay) {
            if (overlay) home.focusSearch = false
            focus.clearFocus(force = true)
            keyboard?.hide()
        }
    }
    LaunchedEffect(pager.settledPage) {
        if (pager.settledPage != home.library) {
            home.query = ""
            home.focusSearch = false
            home.pickSlot = null
        }
    }
    BackHandler(host.isHome || home.glance || pager.currentPage != 0 || home.settings || home.editing ||
        home.controlsVisible || home.menu != null) { home.back() }

    // Never capture the scene twice. The Compose build supplies its own host.
    val source = backdrop?.takeIf { hasGlass && lens == null }
    MaterialTheme(colorScheme = darkColorScheme(primary = Color(style.theme.accent), surface = Slate, onSurface = Color.White)) {
        CompositionLocalProvider(
            LocalStyle provides style, LocalIconPack provides pack,
            LocalGlass provides source, LocalWallpaperFrame provides wall,
            LocalLight provides light, LocalOptics provides lens,
            LocalLaunch provides if (launch == null || style.quiet) null else LaunchLift(launch.id, zoom.asState())
        ) {
            LauncherContainer(
                Modifier.fillMaxSize().background(Slate).onSizeChanged { window = it }
                    .illuminate(light, motionVisible).editDrag(home, window.width),
                wallpaper = {
                    Box(Modifier.fillMaxSize()
                        .then(if (source != null) Modifier.runeSource(source) else Modifier)
                        .then(when (paintProbe) {
                            "layer" -> Modifier.graphicsLayer()
                            "target" -> Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            else -> Modifier
                        }).wallpaper(field))
                }
            ) {
                Box(Modifier.matchParentSize().systemBarShade(style.sky))
                val apps = host.apps
                val appMap = remember(apps) { apps.orEmpty().associateBy { it.id } }
                val settings = remember { MutableTransitionState(false) }
                settings.targetState = home.settings
                val covered = home.glance || home.settings || home.controlsVisible || home.menu != null
                val behind = if (covered) Modifier.clearAndSetSemantics {}
                    .focusProperties { canFocus = false } else Modifier
                // A zero-alpha layer still composes clock, icons and their lenses on
                // every scope change. Detach only under the settled opaque screen.
                // Keep the pager itself and each page's saved scroll position.
                val pageState = rememberSaveableStateHolder()
                val hidden = inspection == null && settings.currentState && settings.targetState &&
                    !pager.isScrollInProgress
                if (!scene.inspecting && appMap.isNotEmpty()) WarmIcons(scene, appMap, hidden)
                if (!hidden) Box(
                    Modifier.fillMaxSize()
                        .then(behind)
                        .graphicsLayer {
                            // Keep the actual Home scene faintly visible while the controls
                            // move in. Reuse a small quantized set of effects during the drag.
                            if (paintProbe == "page") compositingStrategy = CompositingStrategy.Offscreen
                            renderEffect = blur?.get((scene.controls * 8f).toInt().coerceIn(0, 8))
                            alpha = (1f - scene.controls * (if (blur == null) 1f else .66f)) * (.55f + .45f * reveal.value)
                            if (!style.quiet) {
                                if (launch != null) {
                                    transformOrigin = TransformOrigin(
                                        (launch.x / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f),
                                        (launch.y / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    )
                                } else transformOrigin = TransformOrigin.Center
                                scaleX = 1f - scene.controls * .06f + zoom.value * .098f - .046f * (1f - reveal.value)
                                scaleY = scaleX
                            }
                        }
                ) {
                    if (apps.isNullOrEmpty()) {
                        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("No launchable apps available", color = Color.White)
                            Pill("Try again") { host.refresh() }
                            Pill("Home app settings") { host.open(Tool.Home) }
                        }
                    } else if (scene.inspecting) {
                        key(scene) { Pages(scene, appMap) }
                    } else {
                        pageState.SaveableStateProvider("desktop") {
                            CompositionLocalProvider(LocalEditMotion provides rememberEditMotion(scene)) {
                                Pages(scene, appMap)
                            }
                        }
                    }
                }
                if (scene.inspecting && scene.controlsVisible) {
                    Box(Modifier.fillMaxSize().then(behind)) {
                        CompositionLocalProvider(LocalSurface provides HomeSurface.Controls) {
                            ControlCenter(scene)
                        }
                    }
                }
                val duration = if (style.quiet) 0 else 400
                AnimatedVisibility(visibleState = settings,
                    modifier = if (home.settings) Modifier else Modifier.clearAndSetSemantics {},
                    enter = fadeIn(tween(if (style.quiet) 0 else 165)) + slideInVertically(tween(duration, easing = HomeEase)) { it / 8 },
                    exit = fadeOut(tween(if (style.quiet) 0 else 155)) + slideOutVertically(tween(duration / 2, easing = HomeEase)) { it / 8 }
                ) { PreferencesScreen(home) }
                if (home.controlsVisible) CompositionLocalProvider(LocalSurface provides HomeSurface.Controls) {
                    ControlCenter(home)
                }
                // Leave the current sheet in composition through its dismissal.
                // Drop its launcher metadata afterwards, including on cancellation.
                var departing by remember { mutableStateOf<AppMenuSession?>(null) }
                val menu = home.menuSession
                LaunchedEffect(menu) {
                    if (menu == null && departing != null && !style.quiet) delay(500)
                    departing = menu
                }
                (menu ?: departing)?.let { session ->
                    key(session) { AppMenu(home, session, visible = menu != null) }
                }
                if (home.glance) FullGlance(home, home.store.lockStyle, preview = false) { home.glance = false }
                home.dragging?.let { app ->
                    Box(Modifier.graphicsLayer {
                        translationX = home.finger.x - 35.dp.toPx()
                        translationY = home.finger.y - 46.dp.toPx()
                    }) { AppIcon(app, 70.dp, host.icons) }
                }
            }
        }
    }
}

internal class Arrival(val slot: Int, val shift: Offset, val source: Int?, val swap: Offset?)

// Keep the gesture above the pager. The cell at the starting point can be disposed when
// switching pages. A canceled drag must never commit its last hover target.
@Composable
private fun Modifier.editDrag(home: Home, width: Int): Modifier {
    if (!home.editing || home.grouping || home.settings || home.controlsVisible || home.menu != null ||
        home.pager.currentPage == home.library) return this
    val feedback = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val edge = remember(width, rtl) {
        derivedStateOf {
            if (home.dragging == null) 0
            else pageEdge(home.finger.x, width, rtl)
        }
    }
    LaunchedEffect(edge.value, home.pager.settledPage, home.dragging) {
        val dir = edge.value
        if (dir != 0) {
            delay(560)
            val next = home.pager.settledPage + dir
            if (home.dragging != null && !home.pager.isScrollInProgress && next in 0 until home.library) {
                feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                home.go(next)
            }
        }
    }
    return pointerInput(home) {
        try {
            detectDragGesturesAfterLongPress(
                onDragStart = { point ->
                    val id = home.hit(point)?.let { home.layout.cells[it] }
                    val app = home.host.apps?.firstOrNull { it.id == id }
                    if (app != null) {
                        feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        home.finger = point
                        home.dragging = app
                        home.moving = app.id
                    }
                },
                onDragEnd = {
                    val app = home.dragging
                    if (app != null) {
                        home.hover?.let { home.place(app.id, it) }
                        home.moving = null
                        home.dragging = null
                    }
                },
                onDragCancel = { if (home.dragging != null) { home.moving = null; home.dragging = null } }
            ) { event, _ ->
                if (home.dragging != null) {
                    event.consume()
                    home.finger = event.position
                }
            }
        } finally {
            if (home.dragging != null) {
                home.dragging = null
                home.moving = null
            }
        }
    }
}

@Composable
private fun Pages(home: Home, apps: Map<String, App>) {
    val pager = home.pager
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        val width = maxWidth.coerceAtMost(536.dp)
        // Safe drawing insets include the actual display cutout. Never draw
        // over the status bar or add a simulated camera on the device.
        val items = liveItems(home)
        val metrics = homeMetrics(width, maxHeight, home.style, items.isNotEmpty())
        HorizontalPager(
            pager, Modifier.fillMaxSize(),
            userScrollEnabled = !home.inspecting && home.dragging == null,
            verticalAlignment = Alignment.Top
        ) { page ->
            if (page == home.library) CompositionLocalProvider(LocalSurface provides HomeSurface.Library) { Library(home) }
            else HomePage(home, page, apps, metrics)
        }
        // A single dock belongs to Home. Paging moves only the grid underneath it.
        // The final transition to the library withdraws the dock with the page.
        if (pager.currentPage != home.library || pager.isScrollInProgress) {
            Box(Modifier.align(Alignment.BottomCenter).width(width).graphicsLayer {
                val leave = (pager.currentPage + pager.currentPageOffsetFraction - home.library + 1f)
                    .coerceIn(0f, 1f)
                alpha = 1f - leave
                if (!home.style.quiet) translationY = size.height * leave * .65f
            }) {
                CompositionLocalProvider(LocalSurface provides HomeSurface.Dock) { Dock(home, apps, metrics) }
            }
        }
        if (items.isNotEmpty()) {
            SecureSurface(home.host)
            if (!home.controlsVisible && !pager.isScrollInProgress) ActivityCapsule(home, items)
        }
    }
}

@Composable
internal fun Modifier.blockBackground(onBlank: () -> Unit = {}): Modifier =
    pointerInput(Unit) { detectTapGestures(onTap = { onBlank() }) }


// Interpolate samples from Rune's analytic Spring. MotionDurationScale and the
// existing zero-motion branch remain in charge of timing and cancellation.
internal val HomeEase = androidx.compose.animation.core.Easing { fraction ->
    val position = fraction.coerceIn(0f, 1f) * homeMorph.lastIndex
    val index = position.toInt().coerceAtMost(homeMorph.lastIndex - 1)
    val start = homeMorph[index]
    (start + (position - index) * (homeMorph[index + 1] - start)) / homeMorph.last()
}
