package dev.runedroid.gallery.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassButtonSize
import dev.liquiddroid.compose.GlassBadge
import dev.liquiddroid.compose.GlassSymbol
import dev.liquiddroid.compose.GlassToolbarStyle
import dev.liquiddroid.compose.LiquidBadgedIcon
import dev.liquiddroid.compose.LiquidButton
import dev.liquiddroid.compose.LiquidIconButton
import dev.liquiddroid.compose.LiquidSelect
import dev.liquiddroid.compose.LiquidSegments
import dev.liquiddroid.compose.LiquidSlider
import dev.liquiddroid.compose.LiquidToolbar
import dev.runedroid.gallery.LocalPageVisible
import dev.liquiddroid.liquid.ButtonStyle
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.swipeBackExcluded
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.GlasmioContentUnavailableAction as GlassContentUnavailableAction
import io.github.neoruaa.glasmio.scaffold.GlasmioContentUnavailableConfiguration as GlassContentUnavailableConfiguration
import io.github.neoruaa.glasmio.scaffold.GlasmioContentUnavailableView as GlassContentUnavailableView
import io.github.neoruaa.glasmio.ui.GlasmioBarButtonItemBadge as GlassBarButtonItemBadge
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList as GlassGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow as GlassListRow
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBar as GlassNavigationBar
import io.github.neoruaa.glasmio.ui.GlasmioPageControl as GlassPageControl
import io.github.neoruaa.glasmio.ui.GlasmioPageControlBackgroundStyle as GlassPageControlBackgroundStyle
import io.github.neoruaa.glasmio.ui.GlasmioProgressView as GlassProgressView
import io.github.neoruaa.glasmio.ui.GlasmioScrollableTabRow as GlassScrollableTabRow
import io.github.neoruaa.glasmio.ui.GlasmioSectionTitle as GlassSectionTitle
import io.github.neoruaa.glasmio.ui.GlasmioTabItem as GlassTabItem
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val folders = listOf("Library", "Favorites", "Recent", "Artists", "Playlists", "Downloads")

@Composable
internal fun NavigationExamples() {
    val feedback = LocalHapticFeedback.current
    var section by rememberSaveable { mutableIntStateOf(0) }
    var folder by rememberSaveable { mutableIntStateOf(0) }
    var unread by rememberSaveable { mutableIntStateOf(3) }
    val size = remember { mutableFloatStateOf(0f) }
    val buttons = listOf(
        GlassTabItem(0, "Music", SfSymbol.MusicNote),
        GlassTabItem(1, "Radio", SfSymbol.RadioWaves),
        GlassTabItem(2, "Saved", SfSymbol.Star,
            badge = if (unread > 0) GlassBarButtonItemBadge.badgeWithCount(unread, "$unread new tracks") else null),
    )
    GlassNavigationBar(
        items = buttons, selectedKey = section,
        onSelected = {
            if (it != section) feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
            section = it
            if (it == 2) unread = 0
        },
        onExpand = {
            if (size.floatValue > 0f) feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
            size.floatValue = 0f
        }, compactProgress = size, compactSize = 44.dp,
        modifier = Modifier.fillMaxWidth(),
    )
    GlassGroupedList {
        GlassListRow(
            buttons[section].label, detail = if (size.floatValue > .5f) "Compact" else "Expanded",
            showTopSeparator = false,
        )
        LiquidSlider(
            size.floatValue, { size.floatValue = it },
            Modifier.padding(horizontal = 18.dp).padding(bottom = 16.dp).fillMaxWidth()
                .semantics { contentDescription = "Tab size" },
        )
    }
    GlassScrollableTabRow(folders.mapIndexed { i, name -> i to name }, folder, {
        if (it != folder) feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
        folder = it
    })
    var toolbar by rememberSaveable { mutableStateOf(GlassToolbarStyle.Default) }
    GlassGroupedList {
        GlassListRow("Toolbar", showTopSeparator = false, trailing = {
            LiquidSelect(toolbar, GlassToolbarStyle.entries, { toolbar = it }, { style ->
                when (style) {
                    GlassToolbarStyle.Default -> "Default"
                    GlassToolbarStyle.LargeTitle -> "Large title"
                    GlassToolbarStyle.CompactLargeTitle -> "Compact title"
                    GlassToolbarStyle.TwoLine -> "Two lines"
                    GlassToolbarStyle.TwoLineLeading -> "Leading"
                }
            })
        })
    }
    LiquidToolbar(folders[folder], style = toolbar, subtitle = buttons[section].label) {
        LiquidIconButton(onClick = { unread++ }) {
            LiquidBadgedIcon(
                GlassSymbol.Named("bell"), "Add a saved track",
                if (unread > 0) GlassBadge.indicatorBadge("$unread new tracks") else null,
            )
        }
    }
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
private val playlist = listOf(
    "Low Tide" to "3:17", "Ferris Wheel" to "2:58", "Sea Glass" to "4:29", "North Pier" to "3:34",
    "Golden Hour" to "3:56", "Channel Six" to "2:40", "Drift" to "4:08", "Open Water" to "3:41",
    "Sound Check" to "2:56", "At The Marina" to "3:50", "Harbor Radio" to "3:18", "Half Light" to "4:05",
    "Last Ferry" to "3:48", "Night Swim" to "2:52", "Moonrise" to "3:24", "After The Show" to "4:20",
)

@Composable
internal fun IndicatorExamples() {
    AlbumPager()
    DownloadPreview()
    UnavailablePreview()
}

@Composable
private fun AlbumPager() {
    // PagerState saves both the page and its offset on recreation.
    val pager = rememberPagerState(initialPage = 3) { playlist.size }
    val feedback = LocalHapticFeedback.current
    // The page control and pager converge here, including keyboard or accessibility changes.
    LaunchedEffect(pager, feedback) {
        var previous = pager.settledPage
        snapshotFlow { pager.settledPage }.collect { page ->
            if (page != previous) feedback.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            previous = page
        }
    }
    GlassGroupedList {
        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().swipeBackExcluded()) { index ->
                val (song, duration) = playlist[index]
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 132.dp).padding(horizontal = 16.dp, vertical = 12.dp)
                        .semantics(mergeDescendants = true) {},
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                ) {
                    SfIcon(SfSymbol.MusicNote, null, size = 32.dp, tint = LocalGlassColors.current.accent)
                    Text(song, style = IosTypography.title2, textAlign = TextAlign.Center)
                    Text(
                        "Track ${index + 1} of ${playlist.size} · $duration", style = IosTypography.subheadline,
                        color = LocalGlassColors.current.secondaryContent, textAlign = TextAlign.Center,
                    )
                }
            }
            TrackScrubber(pager)
        }
    }
}

/** Keep per-frame offset reads here. The control owns scrubbing, RTL and keyboard input. */
@Composable
private fun TrackScrubber(pager: PagerState) {
    val scope = rememberCoroutineScope()
    GlassPageControl(
        numberOfPages = pager.pageCount, currentPage = pager.currentPage,
        pageOffset = pager.currentPageOffsetFraction,
        onPageChange = { index -> scope.launch { pager.scrollToPage(index) } },
        backgroundStyle = GlassPageControlBackgroundStyle.Prominent,
        pageDescription = { number, total -> "Track $number of $total, ${playlist[number - 1].first}" },
        modifier = Modifier.semantics { contentDescription = "Album tracks" },
    )
}

@Composable
private fun DownloadPreview() {
    val feedback = LocalHapticFeedback.current
    var progress by rememberSaveable { mutableFloatStateOf(.42f) }
    var running by rememberSaveable { mutableStateOf(false) }
    val visible = LocalPageVisible.current
    // Model an album locally. Manual adjustment pauses the preview and keeps the thumb under the finger.
    LaunchedEffect(running, visible) {
        if (!running || !visible) return@LaunchedEffect
        while (running && progress < 1f) {
            delay(90)
            if (running) progress = (progress + .25f / playlist.size).coerceAtMost(1f)
        }
        running = false
    }
    val complete = progress == 1f
    val percent = if (complete) 100 else (progress * 100).roundToInt().coerceAtMost(99)
    val action = when {
        running -> "Pause"
        complete -> "Download again"
        progress == 0f -> "Start download"
        else -> "Resume download"
    }
    val colors = LocalGlassColors.current
    Column(Modifier.fillMaxWidth()) {
        GlassSectionTitle("Download preview")
        GlassGroupedList {
            GlassListRow(
                title = "Coast Walk", detail = "$percent%",
                subtitle = "${(progress * playlist.size).toInt()} of ${playlist.size} songs",
                showTopSeparator = false,
                adjustment = {
                    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        GlassProgressView(
                            progress, animated = (running && progress > 0f) || complete,
                            modifier = Modifier.semantics { contentDescription = "Album download" },
                        )
                        LiquidSlider(
                            progress, {
                                running = false
                                progress = it.coerceIn(0f, 1f)
                            },
                            Modifier.fillMaxWidth().semantics { contentDescription = "Download progress" },
                        )
                    }
                },
            )
            GlassListRow(
                title = action, titleColor = colors.accent, showDisclosure = false,
                onClick = {
                    feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    if (complete) progress = 0f
                    running = !running
                },
            )
        }
    }
}

@Composable
private fun UnavailablePreview() {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var checked by rememberSaveable { mutableStateOf(false) }
    val feedback = LocalHapticFeedback.current
    fun action(label: String, next: Int) = GlassContentUnavailableAction(label) {
        mode = next
        feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
    }
    val visible = LocalPageVisible.current
    LaunchedEffect(mode, visible) {
        if (visible && mode == 1) {
            delay(1_500)
            checked = true
            mode = 0
        }
    }
    LiquidSegments(modes, mode, { mode = it }, Modifier.fillMaxWidth())
    val state = when (mode) {
        0 -> GlassContentUnavailableConfiguration.empty(
            "No saved playlists",
            if (checked) "Checked just now." else "Save a playlist to find it here.",
            "music.note.list",
        ).copy(button = action("Refresh", 1))
        1 -> GlassContentUnavailableConfiguration.loading("Checking playlists")
            .copy(button = action("Cancel", 0))
        else -> GlassContentUnavailableConfiguration.search("No matching playlists", "Try another name.")
            .copy(button = action("Clear search", 0))
    }
    GlassGroupedList {
        if (visible || mode != 1) {
            GlassContentUnavailableView(
                state, Modifier.heightIn(min = 210.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        } else {
            Spacer(Modifier.height(210.dp))
        }
    }
}
