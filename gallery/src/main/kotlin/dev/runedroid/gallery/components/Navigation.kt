package dev.runedroid.gallery.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.runedroid.compose.GlassButtonSize
import dev.runedroid.compose.LiquidButton
import dev.runedroid.compose.LiquidSlider
import dev.runedroid.liquid.ButtonStyle
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.GlasmioContentUnavailableConfiguration
import io.github.neoruaa.glasmio.scaffold.GlasmioContentUnavailableView
import io.github.neoruaa.glasmio.ui.GlasmioBarButtonItemBadge
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBar
import io.github.neoruaa.glasmio.ui.GlasmioPageControl
import io.github.neoruaa.glasmio.ui.GlasmioProgressView
import io.github.neoruaa.glasmio.ui.GlasmioScrollableTabRow
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.GlasmioTabItem
import kotlin.math.roundToInt

private val folders = listOf("Library", "Favorites", "Recent", "Artists", "Playlists", "Downloads")

@Composable
internal fun NavigationExamples() {
    var section by rememberSaveable { mutableIntStateOf(0) }
    var folder by rememberSaveable { mutableIntStateOf(0) }
    var unread by rememberSaveable { mutableIntStateOf(3) }
    val size = remember { mutableFloatStateOf(0f) }
    val buttons = listOf(
        GlasmioTabItem(0, "Music", SfSymbol.MusicNote),
        GlasmioTabItem(1, "Radio", SfSymbol.RadioWaves),
        GlasmioTabItem(2, "Saved", SfSymbol.Star,
            badge = if (unread > 0) GlasmioBarButtonItemBadge.badgeWithCount(unread, "$unread new tracks") else null),
    )
    GlasmioNavigationBar(
        items = buttons, selectedKey = section,
        onSelected = { section = it; if (it == 2) unread = 0 },
        onExpand = { size.floatValue = 0f }, compactProgress = size, compactSize = 44.dp,
        modifier = Modifier.fillMaxWidth(),
    )
    GlasmioGroupedList {
        GlasmioListRow(
            buttons[section].label, detail = if (size.floatValue > .5f) "Compact" else "Expanded",
            showTopSeparator = false,
        )
        LiquidSlider(
            size.floatValue, { size.floatValue = it },
            Modifier.padding(horizontal = 18.dp).padding(bottom = 16.dp).fillMaxWidth()
                .semantics { contentDescription = "Tab size" },
        )
    }
    GlasmioScrollableTabRow(folders.mapIndexed { i, name -> i to name }, folder, { folder = it })
    Text(folders[folder], style = IosTypography.title2)
    GlassButtonSize.entries.forEach { shape ->
        LiquidButton(
            onClick = { unread++ },
            modifier = Modifier.fillMaxWidth(),
            size = shape,
            style = if (shape == GlassButtonSize.Large) ButtonStyle.Prominent else ButtonStyle.Regular,
        ) { Text("Save track · ${shape.name}") }
    }
    LiquidButton("Remove saved tracks", { unread = 0 }, Modifier.fillMaxWidth(), ButtonStyle.Destructive, unread != 0)
}

private val modes = listOf(0 to "Empty", 1 to "Loading", 2 to "No results")

@Composable
internal fun IndicatorExamples() {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var page by rememberSaveable { mutableIntStateOf(3) }
    var progress by rememberSaveable { mutableFloatStateOf(.42f) }
    GlasmioGroupedList {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Download", style = IosTypography.headline)
                Text("${(progress * 100).roundToInt()}%", style = IosTypography.body,
                    color = LocalGlassColors.current.secondaryContent)
            }
            GlasmioProgressView(progress, modifier = Modifier.fillMaxWidth())
            LiquidSlider(
                progress, { progress = it },
                Modifier.fillMaxWidth().semantics { contentDescription = "Download progress" },
            )
        }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        GlasmioPageControl(16, page, { page = it })
        Text("Page ${page + 1} of 16", style = IosTypography.footnote)
    }
    GlasmioSegmentedControl(modes, mode, { mode = it }, Modifier.fillMaxWidth(), LocalGlassBackdrop.current)
    val state = when (mode) {
        0 -> GlasmioContentUnavailableConfiguration.empty("No downloads", "Save a track to listen offline.", "arrow.down.circle")
        1 -> GlasmioContentUnavailableConfiguration.loading("Loading tracks")
        else -> GlasmioContentUnavailableConfiguration.search("No matching tracks")
    }
    GlasmioContentUnavailableView(state, Modifier.heightIn(min = 210.dp))
}
