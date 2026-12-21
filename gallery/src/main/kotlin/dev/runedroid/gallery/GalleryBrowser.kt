package dev.runedroid.gallery

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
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
import dev.runedroid.gallery.components.Destinations
import dev.runedroid.gallery.components.directory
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
    content: @Composable (
        GlasmioAdaptiveNavigationState, State<Float>, (Rect) -> Unit, (Page) -> GlasmioHeaderAction,
    ) -> Unit,
) {
    var input by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var origin by remember(layout) { mutableStateOf<Rect?>(null) }
    val transition = rememberGlasmioSearchTransition(active)
    val panel = rememberGlasmioAdaptiveNavigationState()
    val go: (Page) -> Unit = { destination ->
        input = TextFieldValue()
        open(destination)
    }
    GlasmioAdaptiveNavigationScaffold(
        state = panel, layout = layout, contentBackdrop = source,
        sidebar = {
            if (layout == GlasmioNavigationLayout.TopTabs) {
                BrowserSidebar(tabs, page, { panel.sidebarExpanded = false }, select, go)
            }
        },
    ) {
        GlasmioFloatingSearch(
            active = active, query = input, onQueryChange = { input = it },
            onSearch = {}, onDismiss = back, placeholder = "Search components", cancelLabel = "Cancel",
            backdrop = source, sourceBoundsInWindow = origin, transition = transition,
            results = { padding -> Results(input.text, padding, go) },
        ) {
            GlasmioNavigationBackMenu(
                backStack = path, pageTitle = { it.label }, backdrop = source,
                // The gallery has one detail level per tab.
                onBackStackChange = { if (it.size < path.size) back() },
            ) { action ->
                content(panel, transition.progressState, { origin = it }, action)
            }
        }
    }
}

internal val searchSections = directory.groupBy { it.label.take(1) }.toSortedMap()

internal fun LazyListScope.searchLanding(open: (Page) -> Unit) {
    for ((letter, entries) in searchSections) {
        item(key = "group-$letter") {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                GlasmioCardTitle(letter)
                Destinations(entries, open)
            }
        }
    }
}

private fun Page.matches(words: List<String>, titlesOnly: Boolean): Boolean {
    val title = if (titlesOnly) label else "$label $detail"
    return words.all { title.contains(it, ignoreCase = true) }
}

@Composable
private fun Results(query: String, padding: PaddingValues, open: (Page) -> Unit) {
    var titlesOnly by rememberSaveable { mutableStateOf(false) }
    val matches = remember(query, titlesOnly) {
        val words = query.trim().split(Regex("\\s+"))
        directory.filter { it.matches(words, titlesOnly) }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().glasmioHorizontalEdgeToEdge().consumeWindowInsets(padding),
        contentPadding = glasmioHorizontalContentPadding(padding),
        flingBehavior = rememberGlasmioFlingBehavior(),
        verticalArrangement = Arrangement.spacedBy(IosCardGroupSpacing),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlasmioSearchScopeBar(
                    items = listOf(false to "All", true to "Titles"), selected = titlesOnly,
                    onSelected = { titlesOnly = it }, modifier = Modifier.fillMaxWidth(),
                )
                if (titlesOnly) GlasmioSearchToken("Titles", { titlesOnly = false })
            }
        }
        item {
            if (matches.isEmpty()) GlasmioContentUnavailableView(
                GlasmioContentUnavailableConfiguration.search("No results", "Try a control name, like slider."),
                modifier = Modifier.heightIn(min = 240.dp),
            ) else Destinations(matches, open)
        }
    }
}

@Composable
private fun BrowserSidebar(
    tabs: List<GlasmioTabItem<Page>>, page: Page, close: () -> Unit,
    choose: (Page) -> Unit, open: (Page) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(true) }
    val visible = remember(query, tabs) {
        directory.filter { option ->
            tabs.none { it.key == option } && option.matches(query.trim().split(Regex("\\s+")), false)
        }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 10.dp)) {
        GlasmioSidebarToolbar(
            leading = { Text("RuneDroid", style = IosTypography.headline, modifier = Modifier.padding(start = 12.dp)) },
            trailing = {
                GlasmioIconButton(onClick = close, modifier = Modifier.semantics { contentDescription = "Hide sidebar" }) {
                    GlasmioSidebarToggleIcon()
                }
            },
        )
        GlasmioSidebarSearchField(query, { query = it }, placeholder = "Filter components")
        LazyColumn(Modifier.weight(1f)) {
            items(tabs.filter { it.label.contains(query.trim(), ignoreCase = true) }, key = { it.key }) { item ->
                GlasmioSidebarRow(item.label, item.symbol, selected = item.key == page, onClick = { choose(item.key) })
            }
            item { GlasmioSidebarSectionHeader("Components", expanded, { expanded = it }) }
            if (expanded) items(visible, key = { it }) { entry ->
                GlasmioSidebarRow(entry.label, SfSymbol.Layers, selected = page == entry, onClick = { open(entry) })
            }
        }
    }
}
