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

private val folders = listOf("资料库", "收藏", "最近", "歌手", "歌单", "已下载")

@Composable
internal fun NavigationExamples() {
    val feedback = LocalHapticFeedback.current
    var section by rememberSaveable { mutableIntStateOf(0) }
    var folder by rememberSaveable { mutableIntStateOf(0) }
    var unread by rememberSaveable { mutableIntStateOf(3) }
    val size = remember { mutableFloatStateOf(0f) }
    val buttons = listOf(
        GlassTabItem(0, "音乐", SfSymbol.MusicNote),
        GlassTabItem(1, "电台", SfSymbol.RadioWaves),
        GlassTabItem(2, "已保存", SfSymbol.Star,
            badge = if (unread > 0) GlassBarButtonItemBadge.badgeWithCount(unread, "$unread 首新歌") else null),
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
            buttons[section].label, detail = if (size.floatValue > .5f) "紧凑" else "已展开",
            showTopSeparator = false,
        )
        LiquidSlider(
            size.floatValue, { size.floatValue = it },
            Modifier.padding(horizontal = 18.dp).padding(bottom = 16.dp).fillMaxWidth()
                .semantics { contentDescription = "标签大小" },
        )
    }
    GlassScrollableTabRow(folders.mapIndexed { i, name -> i to name }, folder, {
        if (it != folder) feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
        folder = it
    })
    var toolbar by rememberSaveable { mutableStateOf(GlassToolbarStyle.Default) }
    GlassGroupedList {
        GlassListRow("工具栏", showTopSeparator = false, trailing = {
            LiquidSelect(toolbar, GlassToolbarStyle.entries, { toolbar = it }, { style ->
                when (style) {
                    GlassToolbarStyle.Default -> "默认"
                    GlassToolbarStyle.LargeTitle -> "大标题"
                    GlassToolbarStyle.CompactLargeTitle -> "紧凑标题"
                    GlassToolbarStyle.TwoLine -> "双行"
                    GlassToolbarStyle.TwoLineLeading -> "靠前"
                }
            })
        })
    }
    LiquidToolbar(folders[folder], style = toolbar, subtitle = buttons[section].label) {
        LiquidIconButton(onClick = { unread++ }) {
            LiquidBadgedIcon(
                GlassSymbol.Named("bell"), "添加一首收藏歌曲",
                if (unread > 0) GlassBadge.indicatorBadge("$unread 首新歌") else null,
            )
        }
    }
    GlassButtonSize.entries.forEach { shape ->
        LiquidButton(
            onClick = { unread++ },
            modifier = Modifier.fillMaxWidth(),
            size = shape,
            style = if (shape == GlassButtonSize.Large) ButtonStyle.Prominent else ButtonStyle.Regular,
        ) {
            val sizeName = when (shape.name) {
                "Small" -> "小"; "Medium" -> "中"; "Large" -> "大"; else -> shape.name
            }
            Text("保存歌曲 · $sizeName")
        }
    }
    LiquidButton("移除收藏歌曲", { unread = 0 }, Modifier.fillMaxWidth(), ButtonStyle.Destructive, unread != 0)
}

private val modes = listOf(0 to "空状态", 1 to "加载中", 2 to "无结果")
private val playlist = listOf(
    "退潮" to "3:17", "摩天轮" to "2:58", "海玻璃" to "4:29", "北码头" to "3:34",
    "黄金时刻" to "3:56", "六频道" to "2:40", "漂流" to "4:08", "开阔水域" to "3:41",
    "试音" to "2:56", "在码头" to "3:50", "港湾电台" to "3:18", "半光" to "4:05",
    "末班渡轮" to "3:48", "夜泳" to "2:52", "月升" to "3:24", "演出之后" to "4:20",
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
                        "第 ${index + 1} 首，共 ${playlist.size} 首 · $duration", style = IosTypography.subheadline,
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
        pageDescription = { number, total -> "第 $number 首，共 $total 首，${playlist[number - 1].first}" },
        modifier = Modifier.semantics { contentDescription = "专辑曲目" },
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
        running -> "暂停"
        complete -> "重新下载"
        progress == 0f -> "开始下载"
        else -> "继续下载"
    }
    val colors = LocalGlassColors.current
    Column(Modifier.fillMaxWidth()) {
        GlassSectionTitle("下载预览")
        GlassGroupedList {
            GlassListRow(
                title = "海岸漫步", detail = "$percent%",
                subtitle = "已下载 ${(progress * playlist.size).toInt()} / ${playlist.size} 首",
                showTopSeparator = false,
                adjustment = {
                    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        GlassProgressView(
                            progress, animated = (running && progress > 0f) || complete,
                            modifier = Modifier.semantics { contentDescription = "下载专辑" },
                        )
                        LiquidSlider(
                            progress, {
                                running = false
                                progress = it.coerceIn(0f, 1f)
                            },
                            Modifier.fillMaxWidth().semantics { contentDescription = "下载进度" },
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
            "没有保存的歌单",
            if (checked) "刚刚检查过。" else "保存一个歌单，就能在这里找到。",
            "music.note.list",
        ).copy(button = action("刷新", 1))
        1 -> GlassContentUnavailableConfiguration.loading("正在检查歌单")
            .copy(button = action("取消", 0))
        else -> GlassContentUnavailableConfiguration.search("没有匹配的歌单", "换个名字试试。")
            .copy(button = action("清除搜索", 0))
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
