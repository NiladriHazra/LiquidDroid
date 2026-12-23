package dev.runedroid.gallery

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.LiquidIconButton
import dev.runedroid.gallery.components.Destinations
import dev.runedroid.gallery.components.Example
import io.github.neoruaa.glasmio.core.IosCardGroupSpacing
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.GlasmioAdaptiveNavigationScaffold as GlassAdaptiveNavigationScaffold
import io.github.neoruaa.glasmio.scaffold.GlasmioAdaptiveNavigationState as GlassAdaptiveNavigationState
import io.github.neoruaa.glasmio.scaffold.GlasmioContentUnavailableConfiguration as GlassContentUnavailableConfiguration
import io.github.neoruaa.glasmio.scaffold.GlasmioContentUnavailableView as GlassContentUnavailableView
import io.github.neoruaa.glasmio.scaffold.GlasmioFloatingSearch as GlassFloatingSearch
import io.github.neoruaa.glasmio.scaffold.GlasmioHeaderAction as GlassHeaderAction
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationBackMenu as GlassNavigationBackMenu
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationLayout as GlassNavigationLayout
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalContentPadding as glassHorizontalContentPadding
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalEdgeToEdge as glassHorizontalEdgeToEdge
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioAdaptiveNavigationState as rememberGlassAdaptiveNavigationState
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioFlingBehavior as rememberGlassFlingBehavior
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioSearchTransition as rememberGlassSearchTransition
import io.github.neoruaa.glasmio.ui.GlasmioCardTitle as GlassCardTitle
import io.github.neoruaa.glasmio.ui.GlasmioSearchScopeBar as GlassSearchScopeBar
import io.github.neoruaa.glasmio.ui.GlasmioSearchToken as GlassSearchToken
import io.github.neoruaa.glasmio.ui.GlasmioSidebarRow as GlassSidebarRow
import io.github.neoruaa.glasmio.ui.GlasmioSidebarSearchField as GlassSidebarSearchField
import io.github.neoruaa.glasmio.ui.GlasmioSidebarSectionHeader as GlassSidebarSectionHeader
import io.github.neoruaa.glasmio.ui.GlasmioSidebarToggleIcon as GlassSidebarToggleIcon
import io.github.neoruaa.glasmio.ui.GlasmioSidebarToolbar as GlassSidebarToolbar
import io.github.neoruaa.glasmio.ui.GlasmioTabItem as GlassTabItem

/** Search has its own overlay. The previous tab and its navigation depth remain intact. */
@Composable
internal fun GalleryBrowser(
    active: Boolean,
    page: Page,
    path: List<Page>,
    source: LayerBackdrop,
    tabs: List<GlassTabItem<Page>>,
    layout: GlassNavigationLayout,
    open: (Page) -> Unit,
    select: (Page) -> Unit,
    back: () -> Unit,
    openRune: (Example) -> Unit,
    showFps: Boolean,
    openResult: (Page) -> Unit,
    backTo: (List<Page>) -> Unit,
    content: @Composable (
        GlassAdaptiveNavigationState, State<Float>, (Rect) -> Unit, (Page) -> GlassHeaderAction,
    ) -> Unit,
) {
    var input by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var titlesOnly by rememberSaveable { mutableStateOf(false) }
    var origin by remember(layout) { mutableStateOf<Rect?>(null) }
    val feedback = LocalHapticFeedback.current
    val transition = rememberGlassSearchTransition(active)
    val panel = rememberGlassAdaptiveNavigationState()
    // Keep the selection and list outside the fading results layer. The floating
    // toolbar clears its editor on disposal, even while drilling into a result.
    val resultList = rememberLazyListState()
    val editorActive by rememberUpdatedState(active)
    val showKeyboard = remember(active) { active && input.text.isEmpty() }
    fun edit(value: TextFieldValue) {
        if (!editorActive) return
        if (value.text != input.text) resultList.requestScrollToItem(0)
        input = value
    }
    GlassAdaptiveNavigationScaffold(
        state = panel, layout = layout, contentBackdrop = source,
        sidebar = {
            if (layout == GlassNavigationLayout.TopTabs) {
                BrowserSidebar(tabs, page, { panel.sidebarExpanded = false }, select, open, openRune)
            }
        },
    ) {
        GlassFloatingSearch(
            active = active, query = input, onQueryChange = ::edit, autoFocus = showKeyboard,
            onSearch = { query ->
                Example.submitted(query, Example.matching(query, titlesOnly))?.open(openResult, openRune)
            },
            onDismiss = {
                if (editorActive) {
                    feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    back()
                }
            }, placeholder = "Search components", cancelLabel = "Cancel",
            backdrop = source, sourceBoundsInWindow = origin, transition = transition,
            results = { padding ->
                Results(input.text, padding, resultList, openResult, openRune, titlesOnly, showFps) {
                    if (titlesOnly != it) {
                        feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        resultList.requestScrollToItem(0)
                        titlesOnly = it
                    }
                }
            },
        ) {
            GlassNavigationBackMenu(
                backStack = path, pageTitle = { it.label }, backdrop = source,
                onBackStackChange = backTo,
            ) { action ->
                content(panel, transition.progressState, { origin = it }, action)
            }
        }
    }
}

internal val searchSections = Example.entries.sortedBy { it.title }.groupBy { it.title.take(1) }

internal fun LazyListScope.searchLanding(open: (Page) -> Unit, openRune: (Example) -> Unit) {
    for ((letter, entries) in searchSections) {
        item(key = "group-$letter") {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                GlassCardTitle(letter)
                Destinations(entries, open, openRune)
            }
        }
    }
}

@Composable
private fun Results(
    query: String, padding: PaddingValues, list: LazyListState,
    open: (Page) -> Unit, openRune: (Example) -> Unit,
    titlesOnly: Boolean, showFps: Boolean, setTitlesOnly: (Boolean) -> Unit,
) {
    val matches = remember(query, titlesOnly) { Example.matching(query, titlesOnly) }
    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize().testTag("Search results")
            .glassHorizontalEdgeToEdge().consumeWindowInsets(padding),
        contentPadding = glassHorizontalContentPadding(padding),
        flingBehavior = rememberGlassFlingBehavior(),
        verticalArrangement = Arrangement.spacedBy(IosCardGroupSpacing),
    ) {
        item {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp).padding(top = if (showFps) 24.dp else 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassSearchScopeBar(
                    items = listOf(false to "All", true to "Titles"), selected = titlesOnly,
                    onSelected = setTitlesOnly, modifier = Modifier.fillMaxWidth(),
                )
                if (titlesOnly) GlassSearchToken("Titles", { setTitlesOnly(false) })
            }
        }
        item {
            if (matches.isEmpty()) GlassContentUnavailableView(
                GlassContentUnavailableConfiguration.search("No results", "Try a control name, like slider."),
                modifier = Modifier.heightIn(min = 240.dp),
            ) else Box(Modifier.padding(horizontal = 16.dp)) { Destinations(matches, open, openRune) }
        }
    }
}

internal fun sidebarMatches(
    query: String, tabs: List<GlassTabItem<Page>>,
): Pair<List<GlassTabItem<Page>>, List<Example>> {
    val matches = Example.matching(query)
    val primary = tabs.filter { tab ->
        tab.label.contains(query.trim(), ignoreCase = true) || matches.any { it.page == tab.key }
    }
    return primary to matches.filter { entry -> tabs.none { it.key == entry.page } }
}

@Composable
private fun BrowserSidebar(
    tabs: List<GlassTabItem<Page>>, page: Page, close: () -> Unit,
    choose: (Page) -> Unit, open: (Page) -> Unit,
    openRune: (Example) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(true) }
    val (primary, visible) = remember(query, tabs) { sidebarMatches(query, tabs) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 10.dp)) {
        GlassSidebarToolbar(
            leading = { Text("LiquidDroid", style = IosTypography.headline, modifier = Modifier.padding(start = 12.dp)) },
            trailing = {
                LiquidIconButton(onClick = close, modifier = Modifier.semantics { contentDescription = "Hide sidebar" }) {
                    GlassSidebarToggleIcon()
                }
            },
        )
        GlassSidebarSearchField(query, { query = it }, placeholder = "Filter components")
        LazyColumn(Modifier.weight(1f)) {
            items(primary, key = { it.key }) { item ->
                GlassSidebarRow(item.label, item.symbol, selected = item.key == page, onClick = { choose(item.key) })
            }
            if (primary.isEmpty() && visible.isEmpty()) item {
                GlassContentUnavailableView(
                    GlassContentUnavailableConfiguration.search("No results", "Try a control name, like slider."),
                    modifier = Modifier.heightIn(min = 220.dp),
                )
            }
            if (query.isBlank()) item { GlassSidebarSectionHeader("Components", expanded, { expanded = it }) }
            if (expanded || query.isNotBlank()) items(visible, key = { it }) { entry ->
                GlassSidebarRow(entry.title, SfSymbol.Layers, selected = page == entry.page, onClick = {
                    close()
                    entry.open(open, openRune)
                })
            }
        }
    }
}
