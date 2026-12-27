package dev.runedroid.gallery

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.liquiddroid.liquid.*
import kotlinx.coroutines.delay

private val stops = listOf("蒙特雷", "卡梅尔", "大苏尔", "莫罗湾")

/** The film uses the same Android host, scene packets and touch handlers as a consumer app. */
@Composable
internal fun FilmNative(id: String, backdrop: GlassBackdrop? = null) = key(id) {
    val title = when (id) {
        "native" -> "声景"
        "editor" -> "专辑名"
        "swipe" -> "保存的地点"
        "reorder" -> "公路旅行"
        "progress" -> "导出"
        "refresh" -> "共享相册"
        "message" -> "消息"
        "page-control" -> "明信片"
        "popover" -> "摄影"
        "search" -> "地点"
        "actions" -> "资料库"
        "unavailable" -> "收藏"
        else -> error("Unknown native film $id")
    }
    val background = when (id) {
        "native", "page-control", "actions" -> GlassBackground.Lagoon
        "swipe", "refresh", "message", "search" -> GlassBackground.Grouped
        "editor", "progress", "reorder" -> GlassBackground.Glacier
        else -> GlassBackground.Pearl
    }
    var ready by remember { mutableStateOf(false) }
    val amount = remember { Animatable(0f) }
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        when (id) {
            "progress" -> {
                delay(1660)
                amount.animateTo(1f, tween(1900))
            }
        }
    }
    var volume by rememberSaveable { mutableFloatStateOf(.25f) }
    var enabled by rememberSaveable { mutableStateOf(true) }
    var name by remember { mutableStateOf("海岸的清晨") }
    var places by rememberSaveable { mutableStateOf(stops) }
    var current by rememberSaveable { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    var updated by rememberSaveable { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var saved by rememberSaveable { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(refreshing) {
        if (refreshing) {
            delay(680)
            updated = true
            refreshing = false
        }
    }

    val scene = liquidScene(title, GlassQuality.Full, GlassAppearance.Light, background = background) {
        when (id) {
            "native" -> {
                surface(1, if (enabled) "海浪声" else "已暂停", SurfaceStyle.ClearLarge) { enabled = !enabled }
                slider(2, "音量", volume, SliderStyle.Volume) { volume = it }
                toggle(3, "播放声音", enabled) { enabled = it }
            }
            "editor" -> editor(1, "名称", name) { name = it }
            "swipe" -> {
                if (places.isEmpty()) unavailable(2, "没有保存的地点", "显示你原来的列表。", "恢复") {
                    places = stops
                } else group(1, "加利福尼亚") {
                    for (place in places) {
                        val pinned = place in saved
                        swipeRow(
                            10 + stops.indexOf(place), place, if (pinned) "已置顶" else "太平洋海岸",
                            leading = SwipeAction(if (pinned) "取消置顶" else "置顶") {
                                saved = if (pinned) saved - place else saved + place
                            },
                            trailing = SwipeAction("移除", destructive = true) { places = places - place },
                        ) { saved = if (pinned) saved - place else saved + place }
                    }
                }
            }
            "reorder" -> {
                val items = places.map { ReorderItem(stops.indexOf(it) + 1, it) }
                reorderableList(1, "停靠点", items) { from, to ->
                    val moved = places.toMutableList()
                    moved.add(to, moved.removeAt(from))
                    places = moved
                }
            }
            "progress" -> {
                val fraction = .08f + .92f * amount.value
                val percent = (fraction * 100).toInt()
                progress(1, "海岸线.mov  ·  $percent%", fraction)
                if (percent < 100) activity(2, "正在保存视频") else text(3, "已存入相册", TextRole.Headline)
            }
            "refresh" -> {
                pullToRefresh(1, "刷新相册", refreshing) { refreshing = true }
                group(2, "太平洋海岸") {
                    if (updated) row(3, "大苏尔的日落", if (current == 3) "4 张照片" else "刚刚") { current = 3 }
                    row(4, "洛博斯角", if (current == 4) "12 张照片" else "昨天") { current = 4 }
                    row(5, "卡梅尔海滩", if (current == 5) "8 张照片" else "星期五") { current = 5 }
                }
            }
            "message" -> {
                message(1, "海边见？", outgoing = false) { current = 1 }
                message(2, "日落之前", outgoing = true) { current = 2 }
                if (current > 0) message(3, "到时见！", outgoing = false) { current = 0 }
            }
            "page-control" -> {
                surface(1, stops[current], SurfaceStyle.ClearLarge) { current = (current + 1) % stops.size }
                pageControl(2, "停靠点", stops.size, current) { current = it }
            }
            "popover" -> popover(1, "黄金时刻", "日落前温暖柔和的光。")
            "search" -> {
                floatingSearch(1, "搜索地点", query) { query = it }
                if (enabled) searchToken(2, "收藏") { enabled = false }
                val results = stops.filter {
                    (!enabled || it == "大苏尔" || it in saved) && it.contains(query, ignoreCase = true)
                }
                if (results.isEmpty()) unavailable(3, "没有匹配结果", "换个地点试试。", "清除搜索") { query = "" }
                else group(4, "加利福尼亚") {
                    for (place in results) {
                        row(10 + stops.indexOf(place), place, if (place in saved) "已保存" else "") {
                            saved = if (place in saved) saved - place else saved + place
                        }
                    }
                }
            }
            "actions" -> {
                val folders = listOf("收藏", "归档")
                actionSheet(1, "移动歌曲", folders) { index ->
                    if (index != null) current = index
                }
                text(2, "文件夹 · " + folders[current])
            }
            "unavailable" -> {
                if (enabled) unavailable(1, "还没有收藏", "保存一个地点，就能在这里找到。", "浏览地点") {
                    enabled = false
                } else group(2, "加利福尼亚") {
                    stops.forEachIndexed { index, place ->
                        row(10 + index, place, if (place in saved) "收藏" else "") {
                            saved = if (place in saved) saved - place else saved + place
                        }
                    }
                }
            }
        }
    }
    LiquidDroid(scene.withBackdrop(backdrop), Modifier.fillMaxSize(), onFirstFrame = { ready = true })
}
