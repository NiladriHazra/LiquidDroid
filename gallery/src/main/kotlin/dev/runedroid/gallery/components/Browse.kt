package dev.runedroid.gallery.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.runedroid.gallery.LocalPageVisible
import dev.runedroid.gallery.Page
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.scaffold.GlasmioContentUnavailableConfiguration as GlassContentUnavailableConfiguration
import io.github.neoruaa.glasmio.scaffold.GlasmioContentUnavailableView as GlassContentUnavailableView
import io.github.neoruaa.glasmio.ui.GlasmioSearchBar as GlassSearchBar
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList as GlassGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow as GlassListRow

internal fun directoryColumns(screenWidthDp: Int, fontScale: Float): Int = when {
    screenWidthDp < 350 || fontScale > 1.2f -> 1
    screenWidthDp >= 600 -> 3
    else -> 2
}

/** Share the outer list's scroll, collapse and restoration behavior with the other tabs. */
@Composable
internal fun catalogRows(
    scroll: LazyListState,
    compact: Boolean,
    go: (Page) -> Unit,
    openRune: (Example) -> Unit,
): LazyListScope.() -> Unit {
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var editing by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val text = query.text
    // Empty, unfocused search has no Back action or editor to dismiss. Leave the
    // catalog's lazy item provider out of tab changes while it is idle.
    val visible = (editing || text.isNotEmpty()) && LocalPageVisible.current
    val columns = directoryColumns(LocalConfiguration.current.screenWidthDp, LocalDensity.current.fontScale)
    val results = remember(text) { Example.matching(text) }
    val groups = remember(results, columns, text.isBlank()) {
        val sections = if (text.isBlank()) directoryGroups else listOf(DirectoryGroup(null, results))
        sections.map { it.heading to it.examples.chunked(columns) }
    }
    fun finish(clear: Boolean) {
        focus.clearFocus()
        editing = false
        if (clear) {
            query = TextFieldValue()
            scroll.requestScrollToItem(0)
        }
    }
    fun open(entry: Example) {
        // Keep the same grid and scroll offset under the outgoing page.
        // Clearing belongs to Cancel or Back in the directory itself.
        finish(false)
        entry.open(go, openRune)
    }
    LaunchedEffect(visible) {
        if (!visible) editing = false
    }
    BackHandler(visible && (editing || text.isNotEmpty())) { finish(true) }
    val width = Modifier.widthIn(max = 560.dp).fillMaxWidth()
    return {
        item(key = "find") {
            val colors = LocalGlassColors.current
            val hint = colors.content.copy(alpha = if (colors.isDark) .72f else .68f)
            CompositionLocalProvider(LocalGlassColors provides colors.copy(tertiaryContent = hint)) {
                GlassSearchBar(
                    modifier = width.semantics { contentDescription = "Search components" },
                    query = query,
                    onQueryChange = { query = it },
                    active = editing && visible,
                    onActiveChange = { editing = it },
                    onClose = { finish(true) },
                    placeholder = "Search components",
                    closeContentDescription = "Cancel search",
                    onSearch = {
                        val only = Example.submitted(text, results)
                        if (only != null) open(only) else focus.clearFocus()
                    },
                )
            }
        }
        if (results.isEmpty()) {
            item(key = "no-results") {
                GlassContentUnavailableView(
                    GlassContentUnavailableConfiguration.search("No results", "Try a control name, like slider."),
                    modifier = width.heightIn(min = 220.dp),
                )
            }
        } else if (compact) {
            item(key = "list") {
                GlassGroupedList(width) {
                    results.forEachIndexed { index, entry ->
                        GlassListRow(
                            title = entry.title,
                            subtitle = if (text.isBlank()) null else entry.detail,
                            showTopSeparator = index > 0,
                            onClick = { open(entry) },
                        )
                    }
                }
            }
        } else groups.forEach { (section, rows) ->
            if (section != null) {
                item(key = "group-$section", contentType = "heading") {
                    Text(section, style = IosTypography.title2, color = LocalGlassColors.current.content,
                        modifier = width.padding(top = 10.dp).semantics { heading() })
                }
            }
            rows.forEach { row ->
                item(key = row.first(), contentType = "examples") {
                    Row(width, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (entry in row) key(entry) {
                            val describe = text.isNotBlank() || entry == Example.Rune || entry == Example.Mixer
                            ExampleTile(entry, Modifier.weight(1f), describe) { open(entry) }
                        }
                        if (row.size < columns) Spacer(Modifier.weight((columns - row.size).toFloat()))
                    }
                }
            }
        }
    }
}

@Composable
private fun ExampleTile(example: Example, modifier: Modifier, showDetail: Boolean, onClick: () -> Unit) {
    val colors = LocalGlassColors.current
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val focused by interactions.collectIsFocusedAsState()
    val scale = animateFloatAsState(
        if (pressed) .964f else 1f,
        spring(dampingRatio = .82f, stiffness = 640f),
        label = "Example press",
    )
    Column(
        modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .then(if (focused) Modifier.border(2.dp, colors.accent, RoundedCornerShape(20.dp)) else Modifier)
            .clickable(interactionSource = interactions, indication = null, role = Role.Button, onClick = onClick),
    ) {
        ExampleArtwork(example)
        Column(
            Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(example.title, style = IosTypography.headline, color = colors.content)
            if (showDetail) Text(example.detail, style = IosTypography.footnote, color = colors.secondaryContent)
        }
    }
}
