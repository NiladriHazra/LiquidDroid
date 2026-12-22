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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.runedroid.compose.LiquidIconButton
import dev.runedroid.gallery.components.Destinations
import dev.runedroid.gallery.components.Example
import io.github.neoruaa.glasmio.core.IosCardGroupSpacing
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.*
import io.github.neoruaa.glasmio.ui.*

/** Search has its own overlay. The previous tab and its navigation depth remain intact. */
@Composable
internal fun GalleryBrowser(
    active: Boolean,
    page: Page,
    path: List<Page>,
    source: LayerBackdrop,
    tabs: List<GlasmioTabItem<Page>>,
    layout: GlasmioNavigationLayout,
    open: (Page) -> Unit,
    select: (Page) -> Unit,
    back: () -> Unit,
    openRune: (Example) -> Unit,
    openResult: (Page) -> Unit,
    backTo: (List<Page>) -> Unit,
    content: @Composable (
        GlasmioAdaptiveNavigationState, State<Float>, (Rect) -> Unit, (Page) -> GlasmioHeaderAction,
    ) -> Unit,
) {
    var input by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var titlesOnly by rememberSaveable { mutableStateOf(false) }
    var origin by remember(layout) { mutableStateOf<Rect?>(null) }
    val transition = rememberGlasmioSearchTransition(active)
    val panel = rememberGlasmioAdaptiveNavigationState()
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
    GlasmioAdaptiveNavigationScaffold(
        state = panel, layout = layout, contentBackdrop = source,
        sidebar = {
            if (layout == GlasmioNavigationLayout.TopTabs) {
                BrowserSidebar(tabs, page, { panel.sidebarExpanded = false }, select, open, openRune)
            }
        },
    ) {
        GlasmioFloatingSearch(
            active = active, query = input, onQueryChange = ::edit, autoFocus = showKeyboard,
            onSearch = { query ->
                Example.submitted(query, Example.matching(query, titlesOnly))?.open(openResult, openRune)
            },
            onDismiss = back, placeholder = "Search components", cancelLabel = "Cancel",
            backdrop = source, sourceBoundsInWindow = origin, transition = transition,
            results = { padding ->
                Results(input.text, padding, resultList, openResult, openRune, titlesOnly) {
                    if (titlesOnly != it) resultList.requestScrollToItem(0)
                    titlesOnly = it
                }
            },
        ) {
            GlasmioNavigationBackMenu(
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
                GlasmioCardTitle(letter)
                Destinations(entries, open, openRune)
            }
        }
    }
}

@Composable
private fun Results(
    query: String, padding: PaddingValues, list: LazyListState,
    open: (Page) -> Unit, openRune: (Example) -> Unit,
    titlesOnly: Boolean, setTitlesOnly: (Boolean) -> Unit,
) {
    val matches = remember(query, titlesOnly) { Example.matching(query, titlesOnly) }
    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize().glasmioHorizontalEdgeToEdge().consumeWindowInsets(padding),
        contentPadding = glasmioHorizontalContentPadding(padding),
        flingBehavior = rememberGlasmioFlingBehavior(),
        verticalArrangement = Arrangement.spacedBy(IosCardGroupSpacing),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlasmioSearchScopeBar(
                    items = listOf(false to "All", true to "Titles"), selected = titlesOnly,
                    onSelected = setTitlesOnly, modifier = Modifier.fillMaxWidth(),
                )
                if (titlesOnly) GlasmioSearchToken("Titles", { setTitlesOnly(false) })
            }
        }
        item {
            if (matches.isEmpty()) GlasmioContentUnavailableView(
                GlasmioContentUnavailableConfiguration.search("No results", "Try a control name, like slider."),
                modifier = Modifier.heightIn(min = 240.dp),
            ) else Destinations(matches, open, openRune)
        }
    }
}

internal fun sidebarMatches(
    query: String, tabs: List<GlasmioTabItem<Page>>,
): Pair<List<GlasmioTabItem<Page>>, List<Example>> {
    val matches = Example.matching(query)
    val primary = tabs.filter { tab ->
        tab.label.contains(query.trim(), ignoreCase = true) || matches.any { it.page == tab.key }
    }
    return primary to matches.filter { entry -> tabs.none { it.key == entry.page } }
}

@Composable
private fun BrowserSidebar(
    tabs: List<GlasmioTabItem<Page>>, page: Page, close: () -> Unit,
    choose: (Page) -> Unit, open: (Page) -> Unit,
    openRune: (Example) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(true) }
    val (primary, visible) = remember(query, tabs) { sidebarMatches(query, tabs) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 10.dp)) {
        GlasmioSidebarToolbar(
            leading = { Text("RuneDroid", style = IosTypography.headline, modifier = Modifier.padding(start = 12.dp)) },
            trailing = {
                LiquidIconButton(onClick = close, modifier = Modifier.semantics { contentDescription = "Hide sidebar" }) {
                    GlasmioSidebarToggleIcon()
                }
            },
        )
        GlasmioSidebarSearchField(query, { query = it }, placeholder = "Filter components")
        LazyColumn(Modifier.weight(1f)) {
            items(primary, key = { it.key }) { item ->
                GlasmioSidebarRow(item.label, item.symbol, selected = item.key == page, onClick = { choose(item.key) })
            }
            if (primary.isEmpty() && visible.isEmpty()) item {
                GlasmioContentUnavailableView(
                    GlasmioContentUnavailableConfiguration.search("No results", "Try a control name, like slider."),
                    modifier = Modifier.heightIn(min = 220.dp),
                )
            }
            if (query.isBlank()) item { GlasmioSidebarSectionHeader("Components", expanded, { expanded = it }) }
            if (expanded || query.isNotBlank()) items(visible, key = { it }) { entry ->
                GlasmioSidebarRow(entry.title, SfSymbol.Layers, selected = page == entry.page, onClick = {
                    close()
                    entry.open(open, openRune)
                })
            }
        }
    }
}
