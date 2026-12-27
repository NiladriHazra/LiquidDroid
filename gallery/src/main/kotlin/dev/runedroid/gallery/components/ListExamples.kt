package dev.runedroid.gallery.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.LiquidIconButton
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.preference.GlasmioEditTextPreference as GlassEditTextPreference
import io.github.neoruaa.glasmio.preference.GlasmioListPreference as GlassListPreference
import io.github.neoruaa.glasmio.preference.GlasmioPreferenceGroupTitle as GlassPreferenceGroupTitle
import io.github.neoruaa.glasmio.preference.GlasmioSwitchPreference as GlassSwitchPreference
import io.github.neoruaa.glasmio.scaffold.GlasmioPullToRefreshBox as GlassPullToRefreshBox
import io.github.neoruaa.glasmio.ui.GlasmioCard as GlassCard
import io.github.neoruaa.glasmio.ui.GlasmioContextualAction as GlassContextualAction
import io.github.neoruaa.glasmio.ui.GlasmioContextualActionStyle as GlassContextualActionStyle
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList as GlassGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioGroupedTableFooter as GlassGroupedTableFooter
import io.github.neoruaa.glasmio.ui.GlasmioListRow as GlassListRow
import io.github.neoruaa.glasmio.ui.GlasmioListRowText as GlassListRowText
import io.github.neoruaa.glasmio.ui.GlasmioListSwipeActions as GlassListSwipeActions
import io.github.neoruaa.glasmio.ui.GlasmioReorderableGroup as GlassReorderableGroup
import io.github.neoruaa.glasmio.ui.GlasmioSectionTitle as GlassSectionTitle
import io.github.neoruaa.glasmio.ui.GlasmioSwipeActionsConfiguration as GlassSwipeActionsConfiguration
import io.github.neoruaa.glasmio.ui.rememberGlasmioSwipeActionsState as rememberGlassSwipeActionsState
import kotlinx.coroutines.delay

private val shots = listOf(
    "北码头" to "日出 · 35 mm",
    "渔船" to "清晨 · 50 mm",
    "潮汐池" to "退潮 · 85 mm",
    "灯塔" to "蓝调时刻 · 24 mm",
    "防波堤另一侧的试音" to "排练 · 35 mm",
    "末班渡轮" to "黄昏 · 70 mm",
    "港湾灯火" to "傍晚 · 50 mm",
    "演出之后" to "夜晚 · 28 mm",
)
private val views = listOf("全部照片", "收藏", "归档")
private const val firstBatch = 4
private data class AlbumFeed(
    val count: Int, val refreshing: Boolean, val refresh: () -> Unit,
)
private val LocalAlbum = compositionLocalOf<AlbumFeed> { error("把列表包进 CollectionRefresh") }

/** The pull gesture must observe the page's nested scroll, including a pull on empty space. */
@Composable
internal fun CollectionRefresh(top: Dp, content: @Composable () -> Unit) {
    var count by rememberSaveable { mutableIntStateOf(firstBatch) }
    var refreshing by remember { mutableStateOf(false) }
    val request = { refreshing = true }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(refreshing) {
        if (refreshing) {
            // Reveal a pair from the local sample album. The preview requires no network.
            delay(650)
            count = minOf(shots.size, count + 2)
            refreshing = false
        }
    }
    GlassPullToRefreshBox(
        isRefreshing = refreshing, onRefresh = {
            if (!refreshing) {
                request()
                haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            }
        }, modifier = Modifier.fillMaxSize(),
        indicatorPadding = PaddingValues(top = top),
    ) {
        CompositionLocalProvider(LocalAlbum provides AlbumFeed(count, refreshing, request)) { content() }
    }
}

/** A reversible shot list. A shot keeps its identity when rows move or disappear. */
@Composable
fun ListExamples() {
    val haptics = LocalHapticFeedback.current
    val feed = LocalAlbum.current
    var name by rememberSaveable { mutableStateOf("海岸漫步") }
    var view by rememberSaveable { mutableIntStateOf(0) }
    var grid by rememberSaveable { mutableStateOf(false) }
    var arranging by rememberSaveable { mutableStateOf(false) }
    var order by rememberSaveable { mutableStateOf(IntArray(shots.size) { it }) }
    var favorites by rememberSaveable { mutableIntStateOf(1) }
    var archived by rememberSaveable { mutableIntStateOf(0) }
    var deleted by rememberSaveable { mutableIntStateOf(0) }
    var previous by rememberSaveable { mutableStateOf<IntArray?>(null) }
    var change by rememberSaveable { mutableStateOf("") }
    val swipe = rememberGlassSwipeActionsState()
    val visible = order.filter { id ->
        val bit = 1 shl id
        if (id >= feed.count || deleted and bit != 0) false
        else if (view == 2) archived and bit != 0
        else archived and bit == 0 && (view == 0 || favorites and bit != 0)
    }
    fun checkpoint(message: String) {
        swipe.close()
        previous = intArrayOf(favorites, archived, deleted, *order)
        change = message
    }
    fun favorite(id: Int) {
        val bit = 1 shl id
        checkpoint(if (favorites and bit == 0) "已加入收藏" else "已取消收藏")
        favorites = favorites xor bit
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassSectionTitle(name, Modifier.weight(1f))
            LiquidIconButton(onClick = feed.refresh, enabled = !feed.refreshing) {
                SfIcon("arrow.clockwise", "刷新")
            }
            LiquidIconButton(onClick = {
                swipe.close()
                grid = !grid
                arranging = false
            }) {
                if (grid) SfIcon("list.bullet", "列表视图")
                else SfIcon("square.grid.2x2", "网格视图")
            }
        }
        if (visible.isEmpty()) {
            GlassGroupedList {
                GlassListRow(
                    title = when (view) {
                        1 -> "还没有收藏"
                        2 -> "归档是空的"
                        else -> "这个合集里还没有照片"
                    },
                    showTopSeparator = false,
                )
            }
        } else if (grid) {
            ShotGrid(visible, favorites, ::favorite)
        } else if (arranging) {
            GlassReorderableGroup(
                items = visible,
                dragHandleContentDescription = "调整照片顺序",
                moveUpLabel = "往前移",
                moveDownLabel = "往后移",
                onReorder = { moved ->
                    checkpoint("已调整照片顺序")
                    // Keep hidden photos in their original slots.
                    val next = moved.iterator()
                    order = order.map { if (it in visible) next.next() else it }.toIntArray()
                },
            ) { id -> GlassListRowText(shots[id].first, Modifier.weight(1f)) }
        } else {
            GlassGroupedList {
                visible.forEachIndexed { index, id ->
                    key(id) {
                        val (title, note) = shots[id]
                        val bit = 1 shl id
                        val saved = favorites and bit != 0
                        val restore = archived and bit != 0
                        GlassListSwipeActions(
                            state = swipe,
                            leadingSwipeActions = GlassSwipeActionsConfiguration(
                                actions = listOf(GlassContextualAction(
                                    title = if (saved) "取消收藏" else "收藏",
                                    systemName = if (saved) "heart.slash" else "heart",
                                ) { favorite(id) }),
                                performsFirstActionWithFullSwipe = true,
                            ),
                            trailingSwipeActions = GlassSwipeActionsConfiguration(
                                // Reveal destructive actions without committing on an overshoot.
                                performsFirstActionWithFullSwipe = false,
                                actions = listOf(
                                    GlassContextualAction(
                                        title = "删除", systemName = "trash",
                                        style = GlassContextualActionStyle.Destructive,
                                    ) {
                                        checkpoint("已删除 $title")
                                        deleted = deleted or bit
                                        archived = archived and bit.inv()
                                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    },
                                    GlassContextualAction(
                                        title = if (restore) "恢复" else "归档",
                                        systemName = if (restore) "arrow.uturn.backward" else "archivebox",
                                    ) {
                                        checkpoint(if (restore) "已恢复 $title" else "已归档 $title")
                                        archived = archived xor bit
                                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    },
                                ),
                            ),
                        ) {
                            GlassListRow(
                                title = title, subtitle = note,
                                detail = if (saved) "收藏" else null,
                                showTopSeparator = index > 0, showDisclosure = false,
                                onClick = { favorite(id) },
                            )
                        }
                    }
                }
            }
        }
        previous?.let { snapshot ->
            GlassGroupedList(Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                GlassListRow(
                    title = "撤销", subtitle = change, titleColor = LocalGlassColors.current.accent,
                    showTopSeparator = false, showDisclosure = false,
                    onClick = {
                        swipe.close()
                        favorites = snapshot[0]
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        archived = snapshot[1]
                        deleted = snapshot[2]
                        order = snapshot.copyOfRange(3, snapshot.size)
                        previous = null
                    },
                )
            }
        }
        if (visible.isNotEmpty() && !arranging) {
            GlassGroupedTableFooter(
                when {
                    grid -> "点一张照片即可收藏。"
                    view == 2 -> "滑动可恢复或删除照片。"
                    else -> "点按收藏，滑动归档或删除。"
                },
            )
        }

        GlassPreferenceGroupTitle("合集", Modifier.padding(top = 20.dp))
        GlassGroupedList {
            GlassEditTextPreference(
                title = { GlassListRowText("名称") }, value = name,
                onValueChange = {
                    name = it.trim()
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                },
                isInputValid = { it.trim().length in 1..32 },
                showTopSeparator = false,
            )
            GlassListPreference(
                title = { GlassListRowText("显示") },
                selectedValue = view, values = views.indices.toList(), valueText = { views[it] },
                onValueSelected = {
                    swipe.close()
                    if (view != it) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    view = it
                    arranging = false
                },
            )
            GlassSwitchPreference(
                title = { GlassListRowText("调整照片顺序") },
                checked = arranging,
                onCheckedChange = {
                    swipe.close()
                    if (arranging != it) {
                        haptics.performHapticFeedback(
                            if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff,
                        )
                    }
                    arranging = it
                    if (it) grid = false
                },
                rowClickable = true, isEnabled = visible.size > 1 || arranging,
                switchContentDescription = "调整照片顺序",
            )
            GlassListRow(
                "清空归档", enabled = archived != 0, showDisclosure = false,
                titleColor = LocalGlassColors.current.destructive,
                onClick = {
                    checkpoint("已清空归档")
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    deleted = deleted or archived
                    archived = 0
                },
            )
            if (deleted != 0) {
                GlassListRow(
                    "恢复已删除的照片", showDisclosure = false, titleColor = LocalGlassColors.current.accent,
                    onClick = {
                        checkpoint("已恢复删除的照片")
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        deleted = 0
                        view = 0
                    },
                )
            }
        }
        GlassGroupedTableFooter(
            text = when {
                feed.refreshing -> "正在刷新…"
                feed.count < shots.size -> "下拉加载这个相册的更多照片。"
                else -> "照片已全部加载。"
            },
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/** The album is bounded to eight samples. Keep one vertical scroll owner in both layouts. */
@Composable
private fun ShotGrid(ids: List<Int>, favorites: Int, favorite: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 12.dp
        val columns = ((maxWidth + gap) / (150.dp + gap)).toInt().coerceIn(1, 3)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            for (row in ids.chunked(columns)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (id in row) {
                        val saved = favorites and (1 shl id) != 0
                        GlassCard(
                            Modifier.weight(1f).heightIn(min = 120.dp).semantics {
                                stateDescription = if (saved) "收藏" else "未收藏"
                            },
                            onClick = { favorite(id) },
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SfIcon(if (saved) "heart.fill" else "heart", null, size = 16.dp)
                                Text(shots[id].first, style = IosTypography.headline)
                                Text(shots[id].second, style = IosTypography.footnote,
                                    color = LocalGlassColors.current.secondaryContent)
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
