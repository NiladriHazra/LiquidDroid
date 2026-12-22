package dev.runedroid.gallery

import android.graphics.Shader
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import dev.runedroid.compose.LiquidGlassTheme
import dev.runedroid.compose.LiquidWallpaperLayer
import dev.runedroid.gallery.components.*
import dev.runedroid.liquid.GlassAppearance
import io.github.neoruaa.glasmio.core.IosCardGroupSpacing
import io.github.neoruaa.glasmio.core.IosPageHorizontalPadding
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.*
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.configureGlassDynamicRange
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.*
import io.github.neoruaa.glasmio.scaffold.navigation.GlasmioNavDisplay
import io.github.neoruaa.glasmio.scaffold.navigation.GlasmioNavHeaderMotion
import io.github.neoruaa.glasmio.scaffold.navigation.iosPopTransitionSpec
import io.github.neoruaa.glasmio.scaffold.navigation.iosPredictivePopTransitionSpec
import io.github.neoruaa.glasmio.scaffold.navigation.iosTransitionSpec
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBarStyle
import io.github.neoruaa.glasmio.ui.GlasmioSectionIndex
import io.github.neoruaa.glasmio.ui.GlasmioTabBar
import io.github.neoruaa.glasmio.ui.GlasmioTabBarDefaults
import io.github.neoruaa.glasmio.ui.GlasmioTabItem
import io.github.neoruaa.glasmio.ui.GlasmioTextSelectionHost
import kotlinx.coroutines.launch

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
}

internal val tabs = listOf(
    GlasmioTabItem(Page.Catalog, "Browse", SfSymbol.House),
    GlasmioTabItem(Page.Glass, "Materials", SfSymbol.Layers),
    GlasmioTabItem(Page.Controls, "Controls", SfSymbol.Waveform),
    GlasmioTabItem(Page.Settings, "Settings", SfSymbol.Gearshape),
)
private val shortTabs = tabs.map { item ->
    if (item.key == Page.Glass) item.copy(label = "Glass", badge = item.badge) else item
}
private val search = GlasmioTabItem(Page.Search, "Search", SfSymbol.Search)
private val roots = tabs.mapTo(mutableSetOf(Page.Search)) { it.key }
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
                openRune = openExample,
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
                    Page.Settings -> SettingsExamples(options, preferences::update, openExample)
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
    val header = GlasmioHeaderScrollState(
        collapseProgress = { title.value },
        scrollEdgeProgress = { edge.value },
    )
}

@Composable
private fun GalleryNavigation(
    initial: Page, options: GalleryOptions, photo: Boolean, dark: Boolean, setPhoto: (Boolean) -> Unit, flip: () -> Unit,
    openRune: (Example) -> Unit, changeLayout: () -> Unit,
    content: @Composable (Page, Int, (Page) -> Unit) -> Unit,
) {
    // Page identity is the same in the navigation entry, state holder and header.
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
    val scrolls = Page.entries.associateWith { target ->
        key(target) {
            val list = rememberLazyListState()
            val title = rememberGlasmioHeaderCollapseState(list)
            val edge = rememberGlasmioHeaderScrollEdgeState(list)
            remember(list, title, edge) { PageScroll(list, title, edge) }
        }
    }
    val editorScroll = rememberScrollState()
    val nav = rememberGlasmioNavigationScrollState(
        scrollState = if (current == Page.Editing) editorScroll else scrolls.getValue(current).list,
        enabled = !options.fixedNavigation && current != Page.Adaptive && !searching,
    )
    val scope = rememberCoroutineScope()
    val feedback = LocalHapticFeedback.current
    fun navigate(next: GalleryRoutes, opening: Boolean = false) {
        if (next == routes) return
        if (opening || next.tab != routes.tab || next.path.last() == Page.Search && !searching) {
            feedback.performHapticFeedback(
                if (opening) HapticFeedbackType.VirtualKey else HapticFeedbackType.SegmentTick,
            )
        }
        if (opening && next.path.last() == Page.Color && Page.Color !in routes.path) {
            // A fresh visit reopens the sheet without clearing the user's color or swatches.
            colorVisit++
        }
        nav.expand()
        routes = next
    }
    fun chooseTab(target: Page) {
        // The bar keeps its gesture callback while the outgoing page is retained.
        // A second, fast tap must read the committed stack instead of the old frame.
        val active = routes.path
        if (active.size == 1 && target == active.first() && target != Page.Search) {
            nav.expand()
            val list = scrolls.getValue(target).list
            if (list.canScrollBackward) {
                feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                scope.launch { list.animateScrollToItem(0) }
            }
        } else navigate(routes.select(target))
    }
    fun open(target: Page) = navigate(routes.open(target), opening = true)
    val back: () -> Unit = {
        if (routes.path == path) navigate(routes.back())
    }
    BackHandler(enabled = path.size == 1 && current != Page.Catalog, onBack = back)
    val motion = remember {
        GlasmioNavHeaderMotion(current) { from, to, pop ->
            when {
                changesTab(from as Page, to as Page) -> GlasmioNavigationOperation.Tab
                pop -> GlasmioNavigationOperation.Pop
                else -> GlasmioNavigationOperation.Push
            }
        }
    }
    val layer = rememberLayerBackdrop()
    val bar = rememberSharedGlassBackdrop(layer, layer)
    val dialogs = rememberDetachedSharedGlassBackdrop(bar) { true }
    val bottom = WindowInsets.navigationBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Bottom))
    val margin = glasmioNavigationBarBottomMargin(bottom)
    val style = glasmioNavigationBarStyle()
    val layout = glasmioNavigationLayout()
    val large = layout == GlasmioNavigationLayout.TopTabs
    val direction = LocalLayoutDirection.current
    val rtl = direction == LayoutDirection.Rtl
    val density = LocalDensity.current.density
    val bottomInset = bottom.asPaddingValues().calculateBottomPadding()

    GlasmioTextSelectionHost(backdrop = bar) {
        GalleryBrowser(
            searching, current, path, layer, tabs, layout, ::open, ::chooseTab, back, openRune,
            openResult = { navigate(routes.follow(Page.Search, it), opening = true) },
            backTo = { navigate(routes.backTo(it)) },
        ) { sidebar, progress, anchor, pop ->
            GlasmioNavigationScaffold(
                motion = motion, contentBackdrop = layer,
                header = { token ->
                    val target = token as Page
                    header(target, scrolls.getValue(target), dark, flip, back, options.compactCatalog, changeLayout,
                        if (target !in roots || target == current && path.size > 1) pop(target) else null,
                    ) { open(Page.Catalog) }
                },
                topBarPreferredWidth = if (large) GlasmioTabBarDefaults.preferredWidth(tabs) else null,
                topBar = if (!large) null else { width ->
                    GlasmioTabBar(
                        items = tabs, selectedKey = top, onSelected = ::chooseTab, onReselect = ::chooseTab,
                        searchKey = Page.Search, onSearchClick = { chooseTab(Page.Search) },
                        onSidebarToggle = sidebar::toggleSidebar, onSearchBoundsChanged = anchor,
                            sidebarToggleLabel = if (sidebar.sidebarExpanded) "Hide sidebar" else "Show sidebar",
                            modifier = Modifier.widthIn(max = minOf(560.dp, width))
                                .onGloballyPositioned { sidebar.tabBarBounds.value = it.boundsInWindow() },
                            backdrop = bar,
                    )
                },
                bottomBar = {
                    if (!large && (current != Page.Search || progress.value < 1f)) {
                        val side = if (style == GlasmioNavigationBarStyle.Horizontal)
                            GlasmioAdaptiveNavigationDefaults.HorizontalLayoutSideMargin
                        else GlasmioAdaptiveNavigationDefaults.PortraitLayoutSideMargin
                        GlasmioNavigationBarWithTrailingItem(
                            detachTrailingItem = !options.joinedSearch,
                            items = if (LocalDensity.current.fontScale > 1.2f ||
                                LocalConfiguration.current.screenWidthDp < 350) shortTabs else tabs,
                            trailingItem = search, selectedKey = top, style = style, backdrop = bar,
                            equalHorizontalTabs = true,
                            onSelected = ::chooseTab, onReselect = ::chooseTab, onExpand = {
                                nav.expand()
                                feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            },
                            compactProgress = nav.compactProgress,
                            onItemBoundsChanged = { key, bounds -> if (key == Page.Search) anchor(bounds) },
                            modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = 620.dp)
                                .graphicsLayer {
                                    val p = progress.value.coerceIn(0f, 1f)
                                    alpha = 1f - p
                                    scaleX = 1f - .08f * p
                                    scaleY = scaleX
                                    transformOrigin = TransformOrigin(if (rtl) 0f else 1f, 1f)
                                }
                                .fillMaxWidth().padding(horizontal = side).padding(bottom = margin)
                                .glasmioNavigationScrollHint(nav.scrollHintProgress).windowInsetsPadding(bottom),
                        )
                    }
                },
            ) { padding ->
                // Retained entries keep their original content lambda. Dereference
                // the latest page state, insets and callbacks when an entry draws.
                val drawPage = rememberUpdatedState<@Composable (Page) -> Unit> { page ->
                    val bottomPadding = bottomInset +
                        if (large || page == Page.Search) 0.dp else margin + style.surfaceHeight
                    val follow: (Page) -> Unit = { navigate(routes.follow(page, it), opening = true) }
                    val body = Modifier.fillMaxSize().then(
                        if (page == current) Modifier.nestedScroll(nav.nestedScrollConnection) else Modifier,
                    )
                    pages.SaveableStateProvider(page.name) {
                        CompositionLocalProvider(LocalPageVisible provides (current == page)) {
                            Box(body) {
                                if (page == Page.Adaptive) {
                                    AdaptiveExample(padding.calculateTopPadding(), bottomPadding, paneX, paneY) { tone ->
                                        Wallpaper(false, tone)
                                    }
                                } else if (page == Page.Editing) {
                                    EditingPage(padding.calculateTopPadding(), bottomPadding, editorScroll)
                                } else {
                                    ScrollPage(
                                        page, scrolls.getValue(page), padding, bottomPadding, dialogs,
                                        photo, dark, setPhoto, follow, openRune, options.compactCatalog,
                                    ) {
                                        content(page, if (page == Page.Color) colorVisit else 0, follow)
                                    }
                                }
                                GlasmioPageTitle(page)
                            }
                        }
                    }
                }
                GlasmioNavDisplay(
                    backStack = path, motion = motion, onBack = back, retainedTabKeys = roots,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        if (switchingTabs()) fadeIn() togetherWith fadeOut()
                        else iosTransitionSpec<Page>(direction, density).invoke(this)
                    },
                    popTransitionSpec = {
                        if (switchingTabs()) fadeIn() togetherWith fadeOut()
                        else iosPopTransitionSpec<Page>(direction, density).invoke(this)
                    },
                    predictivePopTransitionSpec = { edge ->
                        if (switchingTabs()) fadeIn() togetherWith fadeOut()
                        else iosPredictivePopTransitionSpec<Page>(direction, density).invoke(this, edge)
                    },
                ) { page ->
                    NavEntry(key = page, contentKey = page) { drawPage.value(page) }
                }
            }
        }
    }
}

private fun AnimatedContentTransitionScope<Scene<Page>>.switchingTabs() = changesTab(
    initialState.entries.last().contentKey as Page,
    targetState.entries.last().contentKey as Page,
)

private fun header(
    page: Page, state: PageScroll, dark: Boolean,
    flip: () -> Unit, back: () -> Unit, compact: Boolean, changeLayout: () -> Unit,
    pop: GlasmioHeaderAction?, browse: () -> Unit,
): GlasmioHeaderSpec {
    val directory = page == Page.Glass
    val first = if (directory) "All components" else "Back"
    val leading = if (page == Page.Catalog) {
        GlasmioHeaderAction("layout", compact, if (compact) "Show grid" else "Show list", {
            state.list.requestScrollToItem(0)
            changeLayout()
        }) {
            SfIcon(if (compact) "square.grid.2x2" else "list.bullet", null, size = 19.dp)
        }
    } else pop ?: GlasmioHeaderAction(first, first, first, if (directory) browse else back) {
        if (directory) SfIcon("square.grid.2x2", null, size = 18.dp)
        else SfIcon(SfSymbol.ChevronBack, null, mirrored = true)
    }
    val toggle = GlasmioHeaderAction("scheme", dark, if (dark) "Light mode" else "Dark mode", flip) {
        SfIcon(if (dark) "sun.max" else "moon", null)
    }
    return GlasmioHeaderSpec(
        title = page.label, scrollState = state.header.takeUnless { page == Page.Adaptive || page == Page.Editing },
        leading = listOf(GlasmioHeaderGroup("start", listOf(leading))),
        trailing = listOf(GlasmioHeaderGroup("end", listOf(toggle))),
    )
}

@Composable
private fun ScrollPage(
    target: Page, scroll: PageScroll, inset: PaddingValues, bottom: Dp, dialogs: Backdrop,
    photo: Boolean, dark: Boolean, setPhoto: (Boolean) -> Unit, go: (Page) -> Unit, openRune: (Example) -> Unit,
    compactCatalog: Boolean,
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
            GlasmioPageBody(
                contentPadding = padding, scrollBarState = scroll.list.takeUnless { target == Page.Search },
                topBarBlurProgress = { edge.value },
                background = artwork?.let { backdrop ->
                    { Box(Modifier.fillMaxSize().drawWithContent { drawLayer(backdrop.graphicsLayer) }) }
                },
            ) { body ->
                val exampleRows = when (target) {
                    Page.Catalog -> catalogRows(scroll.list, compactCatalog, go, openRune)
                    Page.Messages -> conversationRows(scroll.list)
                    Page.Type -> typographyRows()
                    else -> null
                }
                LazyColumn(
                    state = scroll.list, flingBehavior = rememberGlasmioFlingBehavior(),
                    contentPadding = glasmioHorizontalContentPadding(body),
                    verticalArrangement = Arrangement.spacedBy(when (target) {
                        Page.Messages -> 8.dp
                        Page.Catalog -> 12.dp
                        Page.Timer, Page.Countdown, Page.Wheels, Page.Date, Page.Time, Page.DateTime,
                        Page.MonthYear, Page.Calendar, Page.Pickers, Page.Color -> 8.dp
                        else -> IosCardGroupSpacing
                    }),
                    horizontalAlignment = if (target == Page.Glass) Alignment.Start else Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize().then(
                        if (target == Page.Catalog) Modifier.testTag("Component directory") else Modifier,
                    ).glasmioHorizontalEdgeToEdge()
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
                    } else item("examples") {
                        Column(
                            Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(IosCardGroupSpacing),
                        ) { content() }
                    }
                }
                if (target == Page.Search) {
                    GlasmioSectionIndex(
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
        GlasmioBackdropHost(
            sampledColor = LocalGlassColors.current.groupedBackground,
            modifier = Modifier.fillMaxSize(), overlayContent = {
                if (target == Page.Lists) CollectionRefresh(inset.calculateTopPadding()) { page(null) }
                else page(null)
            },
        )
    }
}
