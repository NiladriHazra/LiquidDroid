package dev.runedroid.gallery

import android.graphics.Shader
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.core.view.WindowCompat
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.Scene
import dev.liquiddroid.compose.LiquidGlassTheme
import dev.liquiddroid.compose.LiquidTabHost
import dev.liquiddroid.compose.LiquidWallpaperLayer
import dev.runedroid.gallery.components.*
import dev.liquiddroid.liquid.GlassAppearance
import io.github.neoruaa.glasmio.core.IosCardGroupSpacing
import io.github.neoruaa.glasmio.core.IosPageHorizontalPadding
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost as GlassBackdropHost
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider as GlassBackdropProvider
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.createAnimatedBlurComposeRenderEffect
import io.github.neoruaa.glasmio.glass.rememberDetachedSharedGlassBackdrop
import io.github.neoruaa.glasmio.glass.rememberSharedGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.configureGlassDynamicRange
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.GlasmioAdaptiveNavigationDefaults as GlassAdaptiveNavigationDefaults
import io.github.neoruaa.glasmio.scaffold.GlasmioHeaderAction as GlassHeaderAction
import io.github.neoruaa.glasmio.scaffold.GlasmioHeaderGroup as GlassHeaderGroup
import io.github.neoruaa.glasmio.scaffold.GlasmioHeaderMotion as GlassHeaderMotion
import io.github.neoruaa.glasmio.scaffold.GlasmioHeaderScrollState as GlassHeaderScrollState
import io.github.neoruaa.glasmio.scaffold.GlasmioHeaderSpec as GlassHeaderSpec
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationBarWithTrailingItem as GlassNavigationBarWithTrailingItem
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationLayout as GlassNavigationLayout
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationOperation as GlassNavigationOperation
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationPhase as GlassNavigationPhase
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationScaffold as GlassNavigationScaffold
import io.github.neoruaa.glasmio.scaffold.GlasmioPageBody as GlassPageBody
import io.github.neoruaa.glasmio.scaffold.GlasmioPageTitle as GlassPageTitle
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalContentPadding as glassHorizontalContentPadding
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalEdgeToEdge as glassHorizontalEdgeToEdge
import io.github.neoruaa.glasmio.scaffold.glasmioNavigationBarBottomMargin as glassNavigationBarBottomMargin
import io.github.neoruaa.glasmio.scaffold.glasmioNavigationBarStyle as glassNavigationBarStyle
import io.github.neoruaa.glasmio.scaffold.glasmioNavigationLayout as glassNavigationLayout
import io.github.neoruaa.glasmio.scaffold.glasmioNavigationScrollHint as glassNavigationScrollHint
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioFlingBehavior as rememberGlassFlingBehavior
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderCollapseState as rememberGlassHeaderCollapseState
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderScrollEdgeState as rememberGlassHeaderScrollEdgeState
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioNavigationScrollState as rememberGlassNavigationScrollState
import io.github.neoruaa.glasmio.scaffold.navigation.GlasmioNavDisplay as GlassNavDisplay
import io.github.neoruaa.glasmio.scaffold.navigation.GlasmioNavHeaderMotion as GlassNavHeaderMotion
import io.github.neoruaa.glasmio.scaffold.navigation.iosPopTransitionSpec
import io.github.neoruaa.glasmio.scaffold.navigation.iosPredictivePopTransitionSpec
import io.github.neoruaa.glasmio.scaffold.navigation.iosTransitionSpec
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBarStyle as GlassNavigationBarStyle
import io.github.neoruaa.glasmio.ui.GlasmioSectionIndex as GlassSectionIndex
import io.github.neoruaa.glasmio.ui.GlasmioTabBar as GlassTabBar
import io.github.neoruaa.glasmio.ui.GlasmioTabBarDefaults as GlassTabBarDefaults
import io.github.neoruaa.glasmio.ui.GlasmioTabItem as GlassTabItem
import io.github.neoruaa.glasmio.ui.GlasmioTextSelectionHost as GlassTextSelectionHost
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

internal enum class Page(val label: String, val detail: String, val picker: PickerFocus? = null) {
    Catalog("Components", "All components"),
    Glass("Materials", "Regular, Clear, buttons and fusion"),
    Adaptive("Adaptive Glass", "Light and dark backgrounds"),
    Controls("Controls", "Switches, sliders, segments and steppers"),
    Navigation("Navigation", "Tab selection, badges and toolbars"),
    Lists("Lists", "Swipe, reorder and preferences"),
    Presentations("Presentations", "Menus, alerts, popovers and sheets"),
    Pickers("Pickers", "Plan a photo session and explore all picker styles", PickerFocus.Overview),
    Date("Date picker", "Inline, compact and wheel styles", PickerFocus.Date),
    Time("Time picker", "Set the hour and minute", PickerFocus.Time),
    DateTime("Date & Time", "Schedule an appointment", PickerFocus.DateTime),
    MonthYear("Month & Year", "Choose a month and year", PickerFocus.MonthYear),
    Calendar("Calendar", "Single, multiple and range selection", PickerFocus.Calendar),
    Timer("Timer", "Start, pause and resume", PickerFocus.Timer),
    Countdown("Countdown", "Pick a duration in hours and minutes", PickerFocus.Countdown),
    Wheels("Wheels", "Scroll and snap to a duration", PickerFocus.Wheels),
    Color("Colors", "Grid, spectrum, sliders and eyedropper", PickerFocus.Color),
    Type("Typography", "System sizes and text styles"),
    Editing("Text Editing", "Selection, magnification and input"),
    Messages("Messages", "Bubbles, reactions and replies"),
    Indicators("Indicators", "Progress, pages and empty states"),
    Search("Search", "Find a component"),
    Settings("Settings", "Appearance, accessibility and rendering"),
    About("About", "Version, source code and license"),
}

internal val tabs = listOf(
    GlassTabItem(Page.Catalog, "Browse", SfSymbol.House),
    GlassTabItem(Page.Glass, "Materials", SfSymbol.Layers),
    GlassTabItem(Page.Controls, "Controls", SfSymbol.Waveform),
    GlassTabItem(Page.Settings, "Settings", SfSymbol.Gearshape),
)
private val shortTabs = tabs.map { item ->
    if (item.key == Page.Glass) item.copy(label = "Glass", badge = item.badge) else item
}
private fun List<GlassTabItem<Page>>.withHomeSelected() =
    listOf(GlassTabItem(Page.Catalog, "Browse", SfSymbol.HouseFilled)) + drop(1)

private val homeTabs = tabs.withHomeSelected()
private val shortHomeTabs = shortTabs.withHomeSelected()
private val search = GlassTabItem(Page.Search, "Search", SfSymbol.Search)
private val roots = tabs.mapTo(mutableSetOf(Page.Search)) { it.key }
private val warmPages = listOf(Page.Settings, Page.Glass, Page.Controls, Page.Catalog, Page.Search)
private val rootEntry = listOf(Page.Catalog)
internal val LocalPageVisible = compositionLocalOf { true }

@Composable
internal fun Showcase(
    initialPage: String?, preferences: GalleryPreferences, onPresented: () -> Unit, openRune: (Example) -> Unit,
) {
    val initial = Page.entries.find { it.name.equals(initialPage, ignoreCase = true) } ?: Page.Catalog
    var photo by rememberSaveable { mutableStateOf(false) }
    val options = preferences.current
    val settings = options.glass
    val scheme = settings.appearance
    val dark = if (scheme == GlassAppearance.System) isSystemInDarkTheme() else scheme == GlassAppearance.Dark
    val window = LocalActivity.current?.window
    val hdr = options.hdr && !settings.reducedTransparency
    LaunchedEffect(window, hdr) { window?.let { configureGlassDynamicRange(it, hdr) } }
    LaunchedEffect(window, dark) {
        window?.let {
            val bars = WindowCompat.getInsetsController(it, it.decorView)
            bars.isAppearanceLightStatusBars = !dark
            bars.isAppearanceLightNavigationBars = !dark
        }
    }
    WithGalleryArtwork(initial, photo, dark, onPresented) {
        LiquidGlassTheme(settings) {
            val feedback = LocalHapticFeedback.current
            val openExample: (Example) -> Unit = {
                feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
                openRune(it)
            }
            GalleryNavigation(
                initial = initial, options = options, photo = photo, dark = dark, setPhoto = { photo = it },
                openRune = openExample, updateSettings = preferences::update,
                changeLayout = {
                    feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    preferences.update(options.copy(compactCatalog = !options.compactCatalog))
                },
                flip = {
                    feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    val theme = if (dark) GlassAppearance.Light else GlassAppearance.Dark
                    preferences.update(options.copy(glass = settings.copy(appearance = theme)))
                },
            ) { target, colorVisit, go ->
                when (target) {
                    Page.Catalog -> Unit // Preview rows share the page's lazy list.
                    Page.Glass -> Unit // Material samples live in independent lazy items.
                    Page.Adaptive -> Unit // This page fills the canvas instead of scrolling.
                    Page.Controls -> ControlExamples()
                    Page.Pickers, Page.Date, Page.Time, Page.DateTime, Page.MonthYear,
                    Page.Calendar, Page.Timer, Page.Countdown, Page.Wheels, Page.Color ->
                        PickerExamples(requireNotNull(target.picker), colorVisit) { focus ->
                            go(Page.entries.single { it.picker == focus })
                        }
                    Page.Presentations -> PresentationExamples()
                    Page.Lists -> ListExamples()
                    Page.Settings -> Unit // Each group has its own lazy key.
                    Page.About -> AboutExample()
                    Page.Search -> Unit // Search groups are keyed lazy items.
                    Page.Navigation -> NavigationExamples()
                    Page.Type, Page.Messages -> Unit // These pages publish keyed rows into the outer list.
                    Page.Editing -> Unit // The editor owns its own scrolling viewport.
                    Page.Indicators -> IndicatorExamples()
                }
            }
        }
    }
}

private class PageScroll(val list: LazyListState, val title: State<Float>, val edge: State<Float>) {
    val header = GlassHeaderScrollState(
        collapseProgress = { title.value },
        scrollEdgeProgress = { edge.value },
    )
}

@Composable
private fun rememberPageScroll(): PageScroll {
    val list = rememberLazyListState()
    val title = rememberGlassHeaderCollapseState(list)
    val edge = rememberGlassHeaderScrollEdgeState(list)
    return remember(list, title, edge) { PageScroll(list, title, edge) }
}

@Composable
private fun rememberPageScrolls(keys: Collection<Page>): Map<Page, PageScroll> {
    val states = keys.map { page -> key(page) { rememberPageScroll() } }
    return remember(keys, states) { keys.zip(states).toMap() }
}

@Composable
private fun GalleryNavigation(
    initial: Page, options: GalleryOptions, photo: Boolean, dark: Boolean, setPhoto: (Boolean) -> Unit, flip: () -> Unit,
    updateSettings: (GalleryOptions) -> Unit,
    openRune: (Example) -> Unit, changeLayout: () -> Unit,
    content: @Composable (Page, Int, (Page) -> Unit) -> Unit,
) {
    // One stable Navigation3 entry hosts the dock. Deeper pages keep their own
    // navigation entries so the interactive back gesture still owns their motion.
    var routes by rememberSaveable { mutableStateOf(GalleryRoutes().open(initial)) }
    // Keep drag fractions outside the transient navigation scene. Bounds
    // change on rotation, but the fraction of the available travel survives.
    val paneX = rememberSaveable { mutableFloatStateOf(.5f) }
    val paneY = rememberSaveable { mutableFloatStateOf(.5f) }
    val pages = rememberSaveableStateHolder()
    var colorVisit by rememberSaveable { mutableIntStateOf(0) }
    val path = routes.path
    val current = path.last()
    val top = path.first()
    val searching = current == Page.Search
    val detailStack = remember(path) { rootEntry + path.drop(1) }
    val dockSelection = if (top == Page.Search && !options.joinedSearch) routes.tab else top
    val requested = remember { mutableStateOf<Page?>(null) }
    val selectedRoot = rememberUpdatedState(top)
    val currentPage = rememberUpdatedState(current)
    val scrolls = rememberPageScrolls(Page.entries)
    val resultScrolls = rememberPageScrolls(resultRoots)
    fun scrollFor(page: Page, result: Boolean) =
        if (result && page in resultRoots) resultScrolls.getValue(page) else scrolls.getValue(page)
    val editorScroll = rememberScrollState()
    val nav = rememberGlassNavigationScrollState(
        scrollState = if (current == Page.Editing) editorScroll else scrollFor(current, path.size > 1).list,
        enabled = !options.fixedNavigation && current != Page.Adaptive && !searching,
    )
    val scope = rememberCoroutineScope()
    val feedback = LocalHapticFeedback.current
    fun navigate(next: GalleryRoutes, opening: Boolean = false) {
        requested.value = null
        if (next == routes) return
        if (opening) feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
        if (opening && next.path.last() == Page.Color && Page.Color !in routes.path) {
            // A fresh visit reopens the sheet without clearing the user's color or swatches.
            colorVisit++
        }
        nav.expand()
        routes = next
    }
    fun chooseTab(target: Page, fromDock: Boolean = false) {
        // The bar keeps its gesture callback while the outgoing page is retained.
        // A second, fast tap must read the committed stack instead of the old frame.
        val active = routes.path
        if (requested.value == target) return
        if (requested.value != null && active.singleOrNull() == target) {
            requested.value = null
            feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
            return
        }
        if (active.size == 1 && target == active.first() && target != Page.Search) {
            nav.expand()
            val list = scrolls.getValue(target).list
            if (list.canScrollBackward) {
                feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                scope.launch { list.animateScrollToItem(0) }
            }
        } else {
            val next = routes.select(target)
            if (next != routes) {
                feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                if (fromDock && target != Page.Search && active.size == 1 && next.path.size == 1) {
                    requested.value = target
                } else navigate(next)
            }
        }
    }
    fun open(target: Page) = navigate(routes.open(target), opening = true)
    val back: () -> Unit = {
        if (routes.path == path) navigate(routes.back())
    }
    BackHandler(enabled = detailStack.size == 1 && current != Page.Catalog, onBack = back)
    val motion = remember {
        GlassNavHeaderMotion(detailStack.last()) { from, to, pop ->
            when {
                changesTab(selectedRoot.value, from.pageFor(selectedRoot.value), to.pageFor(selectedRoot.value)) ->
                    GlassNavigationOperation.Tab
                pop -> GlassNavigationOperation.Pop
                else -> GlassNavigationOperation.Push
            }
        }
    }
    val headerMotion = rememberDockHeader(motion, top)
    val layer = rememberLayerBackdrop()
    val bar = rememberSharedGlassBackdrop(layer, layer)
    val dialogs = rememberDetachedSharedGlassBackdrop(bar) { true }
    val bottom = WindowInsets.navigationBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Bottom))
    val margin = glassNavigationBarBottomMargin(bottom)
    val style = glassNavigationBarStyle()
    val layout = glassNavigationLayout()
    val large = layout == GlassNavigationLayout.TopTabs
    val direction = LocalLayoutDirection.current
    val rtl = direction == LayoutDirection.Rtl
    val density = LocalDensity.current.density
    val bottomInset = bottom.asPaddingValues().calculateBottomPadding()

    GlassTextSelectionHost(backdrop = bar) {
        GalleryBrowser(
            searching, current, path, layer, tabs, layout, ::open, { chooseTab(it) }, back, openRune, options.showFps,
            openResult = { navigate(routes.follow(Page.Search, it), opening = true) },
            backTo = { navigate(routes.backTo(it)) },
        ) { sidebar, progress, anchor, pop ->
            // Keep the moving dock outside the header transition. The shared
            // backdrop only captures page content, never the bar sampling it.
            Box(Modifier.fillMaxSize()) {
                GlassNavigationScaffold(
                    motion = headerMotion, contentBackdrop = layer,
                    header = { token ->
                        val target = token as Page
                        header(target, scrollFor(target, target != top), dark, flip, options.compactCatalog, changeLayout,
                            if (target !in roots || target == current && path.size > 1) pop(target) else null,
                        )
                    },
                    topBarPreferredWidth = if (large) GlassTabBarDefaults.preferredWidth(tabs) else null,
                    topBar = if (!large) null else { width ->
                        GlassTabBar(
                            items = tabs, selectedKey = dockSelection, onSelected = { chooseTab(it) }, onReselect = { chooseTab(it) },
                            searchKey = Page.Search, onSearchClick = { chooseTab(Page.Search) },
                            onSidebarToggle = sidebar::toggleSidebar, onSearchBoundsChanged = anchor,
                                sidebarToggleLabel = if (sidebar.sidebarExpanded) "Hide sidebar" else "Show sidebar",
                                modifier = Modifier.widthIn(max = minOf(560.dp, width))
                                    .onGloballyPositioned { sidebar.tabBarBounds.value = it.boundsInWindow() },
                                backdrop = bar,
                        )
                    },
                ) { padding ->
                    // Retained entries keep their original content lambda. Dereference
                    // the latest page state, insets and callbacks when an entry draws.
                    val followPage = rememberUpdatedState<(Page, Page) -> Unit> { source, target ->
                        navigate(routes.follow(source, target), opening = true)
                    }
                    val drawPage = rememberUpdatedState<@Composable (Page, Boolean) -> Unit> { page, result ->
                        val bottomPadding = bottomInset +
                            if (large || page == Page.Search) 0.dp else margin + style.surfaceHeight
                        val follow: (Page) -> Unit = remember(page) { { followPage.value(page, it) } }
                        val visible by remember(page, result) { derivedStateOf {
                            currentPage.value == page && (result || selectedRoot.value == page)
                        } }
                        val body = Modifier.fillMaxSize().nestedScroll(nav.nestedScrollConnection)
                        pages.SaveableStateProvider(if (result && page in resultRoots) "result:${page.name}" else page.name) {
                            CompositionLocalProvider(LocalPageVisible provides visible) {
                                Box(body) {
                                    if (page == Page.Adaptive) {
                                        AdaptiveExample(padding.calculateTopPadding(), bottomPadding, paneX, paneY) { tone ->
                                            Wallpaper(false, tone)
                                        }
                                    } else if (page == Page.Editing) {
                                        EditingPage(padding.calculateTopPadding(), bottomPadding, editorScroll)
                                    } else {
                                        ScrollPage(
                                            page, scrollFor(page, result), padding, bottomPadding, dialogs,
                                            photo, dark, setPhoto, follow, openRune, options, updateSettings,
                                        ) {
                                            content(page, if (page == Page.Color) colorVisit else 0, follow)
                                        }
                                    }
                                    if (page == Page.Catalog && !large) {
                                        // Soften the hard thumbnail edges only where the pill
                                        // travels. The artwork still moves beneath the glass.
                                        val background = LocalGlassColors.current.groupedBackground
                                        val edge = remember(background) {
                                            Brush.verticalGradient(
                                                0f to background.copy(alpha = 0f),
                                                .48f to background.copy(alpha = .63f),
                                                1f to background.copy(alpha = .88f),
                                            )
                                        }
                                        Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                            .height(bottomPadding + 18.dp).background(edge))
                                    }
                                    GlassPageTitle(page)
                                }
                            }
                        }
                    }
                    GlassNavDisplay(
                        backStack = detailStack, motion = motion, onBack = back,
                        retainedTabKeys = setOf(Page.Catalog),
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            if (switchingTabs(selectedRoot.value)) fadeIn() togetherWith fadeOut()
                            else iosTransitionSpec<Page>(direction, density).invoke(this)
                        },
                        popTransitionSpec = {
                            if (switchingTabs(selectedRoot.value)) fadeIn() togetherWith fadeOut()
                            else iosPopTransitionSpec<Page>(direction, density).invoke(this)
                        },
                        predictivePopTransitionSpec = { edge ->
                            if (switchingTabs(selectedRoot.value)) fadeIn() togetherWith fadeOut()
                            else iosPredictivePopTransitionSpec<Page>(direction, density).invoke(this, edge)
                        },
                    ) { page ->
                        NavEntry(key = page, contentKey = page) {
                            if (page == Page.Catalog) {
                                LiquidTabHost(selectedRoot.value, prepare = warmPages) { tab, _ -> drawPage.value(tab, false) }
                            } else drawPage.value(page, true)
                        }
                    }
                }
                val dockVisible by remember(progress) { derivedStateOf { progress.value < 1f } }
                if (!large && (!searching || dockVisible)) {
                    val side = if (style == GlassNavigationBarStyle.Horizontal)
                        GlassAdaptiveNavigationDefaults.HorizontalLayoutSideMargin
                    else GlassAdaptiveNavigationDefaults.PortraitLayoutSideMargin
                    val compact = LocalDensity.current.fontScale > 1.2f ||
                        LocalConfiguration.current.screenWidthDp < 350
                    GlassBackdropProvider(bar) {
                        // Commit after the dock has applied its pressed state. An
                        // extra frame wait here delays a warm page on fast displays.
                        val pending = requested.value
                        LaunchedEffect(pending) {
                            if (pending != null && requested.value == pending) navigate(routes.select(pending))
                        }
                        val selected = pending ?: dockSelection
                        val items = when {
                            selected == Page.Catalog && compact -> shortHomeTabs
                            selected == Page.Catalog -> homeTabs
                            compact -> shortTabs
                            else -> tabs
                        }
                        GlassNavigationBarWithTrailingItem(
                            detachTrailingItem = !options.joinedSearch,
                            items = items,
                            trailingItem = search, selectedKey = selected, style = style, backdrop = bar,
                            onSelected = { chooseTab(it, fromDock = true) },
                            onReselect = { chooseTab(it, fromDock = true) }, onExpand = {
                                nav.expand()
                                feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            },
                            compactProgress = nav.compactProgress,
                            onItemBoundsChanged = { key, bounds -> if (key == Page.Search && !searching) anchor(bounds) },
                            modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = 620.dp)
                                .graphicsLayer {
                                    val p = progress.value.coerceIn(0f, 1f)
                                    alpha = 1f - p
                                    scaleX = 1f - .08f * p
                                    scaleY = scaleX
                                    transformOrigin = TransformOrigin(if (rtl) 0f else 1f, 1f)
                                }
                                .fillMaxWidth().padding(horizontal = side).padding(bottom = margin)
                                .glassNavigationScrollHint(nav.scrollHintProgress).windowInsetsPadding(bottom),
                        )
                    }
                }
            }
        }
    }
}

private fun Any.pageFor(tab: Page): Page = if (this == Page.Catalog) tab else this as Page

/** Only the header observes both clocks. Changing a tab never reconstructs a detail stack. */
@Composable
private fun rememberDockHeader(detail: GlassNavHeaderMotion, selected: Page): GlassHeaderMotion {
    val tab = remember { GlassNavHeaderMotion(selected) }
    val active = rememberUpdatedState(selected)
    LaunchedEffect(selected) {
        val previous = tab.interactionKey
        if (previous != selected) {
            tab.begin(previous, selected, GlassNavigationOperation.Tab, GlassNavigationPhase.Settling)
            delay(190)
            tab.finish(selected)
        }
    }
    return remember(detail, tab) {
        object : GlassHeaderMotion {
            override val frame = derivedStateOf {
                val nav = detail.frame.value
                val dock = tab.frame.value
                val id = nav.transitionId + dock.transitionId
                if (nav.fromEntryKey == Page.Catalog && nav.toEntryKey == Page.Catalog) {
                    dock.copy(transitionId = id)
                } else {
                    nav.copy(
                        transitionId = id,
                        fromEntryKey = nav.fromEntryKey.pageFor(active.value),
                        toEntryKey = nav.toEntryKey.pageFor(active.value),
                    )
                }
            }
        }
    }
}

private fun AnimatedContentTransitionScope<Scene<Page>>.switchingTabs(tab: Page) = changesTab(
    tab,
    initialState.entries.last().contentKey.pageFor(tab),
    targetState.entries.last().contentKey.pageFor(tab),
)

private fun header(
    page: Page, state: PageScroll, dark: Boolean,
    flip: () -> Unit, compact: Boolean, changeLayout: () -> Unit,
    pop: GlassHeaderAction?,
): GlassHeaderSpec {
    val leading = if (page == Page.Catalog) {
        GlassHeaderAction("layout", compact, if (compact) "Show grid" else "Show list", {
            state.list.requestScrollToItem(0)
            changeLayout()
        }) {
            SfIcon(if (compact) "square.grid.2x2" else "list.bullet", null, size = 19.dp)
        }
    } else pop
    val toggle = GlassHeaderAction("scheme", dark, if (dark) "Light mode" else "Dark mode", flip) {
        SfIcon(if (dark) "sun.max" else "moon", null)
    }
    return GlassHeaderSpec(
        title = page.label, scrollState = state.header.takeUnless { page == Page.Adaptive || page == Page.Editing },
        leading = if (leading == null) emptyList() else listOf(GlassHeaderGroup("start", listOf(leading))),
        trailing = listOf(GlassHeaderGroup("end", listOf(toggle))),
    )
}

@Composable
private fun ScrollPage(
    target: Page, scroll: PageScroll, inset: PaddingValues, bottom: Dp, dialogs: Backdrop,
    photo: Boolean, dark: Boolean, setPhoto: (Boolean) -> Unit, go: (Page) -> Unit, openRune: (Example) -> Unit,
    options: GalleryOptions,
    updateSettings: (GalleryOptions) -> Unit,
    content: @Composable () -> Unit,
) {
    val collapse = scroll.title
    val edge = scroll.edge
    val padding = PaddingValues(
        start = IosPageHorizontalPadding, end = IosPageHorizontalPadding,
        top = inset.calculateTopPadding(), bottom = bottom + if (target == Page.Search) 72.dp else 24.dp,
    )
    val page: @Composable (LayerBackdrop?) -> Unit = { artwork ->
        CompositionLocalProvider(LocalBlurBackdrop provides dialogs) {
            GlassPageBody(
                contentPadding = padding, scrollBarState = scroll.list.takeUnless { target == Page.Search },
                topBarBlurProgress = { edge.value },
                background = artwork?.let { backdrop ->
                    { Box(Modifier.fillMaxSize().drawWithContent { drawLayer(backdrop.graphicsLayer) }) }
                },
            ) { body ->
                val exampleRows = when (target) {
                    Page.Catalog -> catalogRows(scroll.list, options.compactCatalog, go, openRune)
                    Page.Messages -> conversationRows(scroll.list)
                    Page.Type -> typographyRows()
                    else -> null
                }
                LazyColumn(
                    state = scroll.list, flingBehavior = rememberGlassFlingBehavior(),
                    contentPadding = glassHorizontalContentPadding(body),
                    verticalArrangement = Arrangement.spacedBy(when (target) {
                        Page.Messages -> 8.dp
                        Page.Catalog -> 12.dp
                        Page.Timer, Page.Countdown, Page.Wheels, Page.Date, Page.Time, Page.DateTime,
                        Page.MonthYear, Page.Calendar, Page.Pickers, Page.Color -> 8.dp
                        else -> IosCardGroupSpacing
                    }),
                    horizontalAlignment = if (target == Page.Glass) Alignment.Start else Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize().then(
                        when (target) {
                            Page.Catalog -> Modifier.testTag("Component directory")
                            Page.Settings -> Modifier.testTag("Settings groups")
                            else -> Modifier
                        },
                    ).glassHorizontalEdgeToEdge()
                        .consumeWindowInsets(body).imePadding(),
                ) {
                    item("title") {
                        Text(
                            target.label, style = IosTypography.largeTitle, fontWeight = FontWeight.Bold,
                            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().graphicsLayer {
                                val p = collapse.value.coerceIn(0f, 1f)
                                alpha = 1f - p
                                scaleX = 1f - .04f * p
                                scaleY = scaleX
                                transformOrigin = TransformOrigin(0f, .5f)
                                val blur = 6.dp.toPx() * p
                                clip = blur >= .5f
                                renderEffect = if (clip) {
                                    createAnimatedBlurComposeRenderEffect(blur, Shader.TileMode.CLAMP, size)
                                } else null
                            }.then(
                                if (target == Page.Catalog) Modifier.offset(y = (-4).dp).padding(horizontal = 4.dp)
                                else Modifier.offset(y = (-10).dp).padding(horizontal = 4.dp, vertical = 6.dp),
                            ),
                        )
                    }
                    if (exampleRows != null) {
                        exampleRows()
                    } else if (target == Page.Glass) {
                        materialExamples(photo, setPhoto, go)
                    } else if (target == Page.Search) {
                        searchLanding(go, openRune)
                    } else if (target == Page.Settings) {
                        settingsRows(options, updateSettings, openRune) { go(Page.About) }
                    } else item("examples") {
                        Column(
                            Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(IosCardGroupSpacing),
                        ) { content() }
                    }
                }
                if (target == Page.Search) {
                    GlassSectionIndex(
                        searchSections.keys.toList(), { scroll.list.requestScrollToItem(it + 1) },
                        Modifier.align(Alignment.CenterEnd).imePadding().padding(
                            top = body.calculateTopPadding(), bottom = body.calculateBottomPadding(),
                        ),
                    )
                }
            }
        }
    }
    if (target == Page.Glass) {
        LiquidWallpaperLayer(
            modifier = Modifier.fillMaxSize(),
            wallpaper = { Wallpaper(photo, dark) },
            overlay = { page(it) },
        )
    } else {
        GlassBackdropHost(
            sampledColor = LocalGlassColors.current.groupedBackground,
            modifier = Modifier.fillMaxSize(), overlayContent = {
                if (target == Page.Lists) CollectionRefresh(inset.calculateTopPadding()) { page(null) }
                else page(null)
            },
        )
    }
}
