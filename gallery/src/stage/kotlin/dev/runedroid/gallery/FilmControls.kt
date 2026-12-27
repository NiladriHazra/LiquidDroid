package dev.runedroid.gallery

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.liquiddroid.compose.*
import dev.liquiddroid.compose.material3.Button as AdaptedButton
import dev.liquiddroid.compose.material3.Switch as AdaptedSwitch
import dev.liquiddroid.liquid.ButtonStyle
import dev.liquiddroid.liquid.GlassAppearance
import dev.liquiddroid.portable.rememberRuneBackdrop
import dev.liquiddroid.portable.runeGlass
import dev.liquiddroid.portable.runeSource

private val ink = Color(0xFF16171C)
private val berry = Color(0xFFDE214F)
private val day = GlassSettings(GlassAppearance.Light)

/** The stage owns the full-window glass host and the photograph. */
@Composable
internal fun FilmControls(id: String, photo: ImageBitmap) {
    key(id) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when (id) {
                "host", "wallpaper", "wallpaper-layer", "portable" -> FilmBackdrop(id, photo)
                "scaffold" -> FilmScaffold()
                else -> Box(Modifier.widthIn(max = 412.dp).fillMaxWidth().padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                    when (id) {
                        "app", "theme" -> FilmAppearance(id)
                        "pane", "button", "icon", "icon-button", "badge" -> FilmButton(id)
                        "slider", "volume-slider", "adaptive-slider" -> FilmSlider(id)
                        "switch", "stepper", "select", "material", "segments" -> FilmSetting(id)
                        "dock", "toolbar", "tab-host", "list" -> FilmNavigation(id)
                        "alert", "sheet" -> FilmPresentation(id)
                        "menu", "menu-item", "menu-separator" -> FilmMenu(id)
                        else -> error("Unknown Compose film $id")
                    }
                }
            }
        }
    }
}

@Composable
private fun Caption(label: String, color: Color = ink) {
    Text(label, color = color, fontSize = 19.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun FilmRow(label: String, color: Color = ink, action: @Composable () -> Unit) {
    LiquidPane(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Caption(label, color)
            action()
        }
    }
}

@Composable
private fun FilmAppearance(id: String) {
    var on by rememberSaveable { mutableStateOf(false) }
    val toggle = @Composable { LiquidSwitch(on, { on = it }) }
    if (id == "app") {
        LiquidDroidApp(if (on) day.copy(appearance = GlassAppearance.Dark) else day) {
            FilmRow("深色模式", if (on) Color.White else ink, toggle)
        }
    } else {
        LiquidGlassTheme(day.copy(reducedTransparency = on)) {
            FilmRow("降低透明度", action = toggle)
        }
    }
}

@Composable
private fun FilmBackdrop(id: String, photo: ImageBitmap) {
    var moved by rememberSaveable { mutableStateOf(false) }
    val offset by animateFloatAsState(if (moved) 1f else -1f, tween(720), label = "玻璃位置")
    val caption = when (id) {
        "host" -> "实时背景"
        "wallpaper" -> "壁纸"
        "wallpaper-layer" -> "悬浮玻璃"
        else -> "磨砂玻璃"
    }
    val full = Modifier.fillMaxSize()
    val pane = @Composable {
        val position = if (id == "host") Modifier else Modifier.offset(x = (42 * offset).dp)
        LiquidPane(position.size(230.dp, 116.dp), onClick = { moved = !moved }) {
            Caption(caption)
        }
    }
    when (id) {
        "host" -> LiquidGlassHost(full, backdrop = {
            Image(photo, null, full.graphicsLayer {
                scaleX = 1.4f
                scaleY = 1.4f
                translationX = size.width * .18f * offset
            }, contentScale = ContentScale.Crop)
        }) { Box(full, contentAlignment = Alignment.Center) { pane() } }
        "wallpaper" -> LiquidWallpaperHost(photo, full) {
            Box(full, contentAlignment = Alignment.Center) { pane() }
        }
        "wallpaper-layer" -> LiquidWallpaperLayer(full, wallpaper = {
            Image(photo, null, full, contentScale = ContentScale.Crop)
        }) { Box(full, contentAlignment = Alignment.Center) { pane() } }
        "portable" -> {
            val source = rememberRuneBackdrop()
            Box(full, contentAlignment = Alignment.Center) {
                Image(photo, null, full.runeSource(source), contentScale = ContentScale.Crop)
                Box(
                    Modifier.offset(x = (42 * offset).dp).size(230.dp, 116.dp)
                        .runeGlass(source, RoundedCornerShape(32.dp), Color.White.copy(alpha = .32f), Color(0xFFE5EAF4))
                        .clickable { moved = !moved },
                    contentAlignment = Alignment.Center,
                ) { Caption(caption) }
            }
        }
    }
}

@Composable
private fun FilmButton(id: String) {
    var on by rememberSaveable { mutableStateOf(false) }
    val change = { on = !on }
    val heart = if (on) GlassSymbol.HeartFilled else GlassSymbol.Heart
    when (id) {
        "pane" -> LiquidPane(Modifier.fillMaxWidth().height(144.dp), onClick = change) {
            Caption(if (on) "已置顶" else "置顶这条笔记")
        }
        "button" -> LiquidButton(
            if (on) "已保存" else "保存草稿", change, Modifier.width(210.dp),
            style = ButtonStyle.Prominent,
        )
        "icon" -> LiquidPane(Modifier.size(220.dp, 88.dp), onClick = change) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LiquidIcon(heart, null, size = 28.dp, tint = if (on) berry else ink)
                Caption("收藏")
            }
        }
        "icon-button" -> LiquidIconButton(heart, "收藏", size = 72.dp, iconSize = 32.dp, onClick = change)
        "badge" -> LiquidIconButton(onClick = change, size = 72.dp) {
            LiquidBadgedIcon(
                GlassSymbol.Named("bell"), "通知",
                if (on) null else GlassBadge.indicatorBadge("新动态"),
            )
        }
    }
}

@Composable
private fun FilmSlider(id: String) {
    var level by rememberSaveable { mutableFloatStateOf(if (id == "adaptive-slider") .5f else .3f) }
    val change: (Float) -> Unit = { level = it }
    LiquidPane(Modifier.fillMaxWidth()) {
        val width = Modifier.fillMaxWidth()
        Column(width.padding(horizontal = 24.dp, vertical = 18.dp)) {
            when (id) {
                "volume-slider" -> LiquidVolumeSlider(level, change, width)
                "adaptive-slider" -> LiquidAdaptiveSlider(
                    level, change, width, discrete = true, showLabels = true, labels = listOf("柔和", "自动", "强"),
                )
                else -> {
                    Caption("亮度 ${(level * 100).toInt()}%")
                    LiquidSlider(level, change, width)
                }
            }
        }
    }
}

@Composable
private fun FilmSetting(id: String) {
    when (id) {
        "switch" -> {
            var enabled by rememberSaveable { mutableStateOf(true) }
            FilmRow("空间音频") { LiquidSwitch(enabled, { enabled = it }) }
        }
        "stepper" -> {
            var count by rememberSaveable { mutableIntStateOf(2) }
            FilmRow("份数   $count") { LiquidStepper(count, { count = it }, range = 1..12) }
        }
        "segments" -> {
            var filter by rememberSaveable { mutableIntStateOf(0) }
            LiquidSegments(listOf(0 to "日", 1 to "周", 2 to "月"), filter, { filter = it }, Modifier.fillMaxWidth())
        }
        "select" -> {
            var size by rememberSaveable { mutableStateOf("中") }
            FilmRow("大小") { LiquidSelect(size, listOf("小", "中", "大"), { size = it }, { it }) }
        }
        "material" -> {
            var checked by rememberSaveable { mutableStateOf(false) }
            LiquidPane(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Caption("通知")
                        AdaptedSwitch(checked, { checked = it })
                    }
                    AdaptedButton({ checked = false }, Modifier.fillMaxWidth(), enabled = checked) { Text("重置") }
                }
            }
        }
    }
}

@Composable
private fun FilmNavigation(id: String) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    when (id) {
        "dock" -> {
            val tabs = remember {
                listOf(
                    LiquidDockItem(0, "主页", LiquidDockSymbol.House, selectedSymbol = LiquidDockSymbol.HouseFilled),
                    LiquidDockItem(1, "已保存", LiquidDockSymbol.Star),
                    LiquidDockItem(2, "音频", LiquidDockSymbol.Waveform),
                    LiquidDockItem(3, "设置", LiquidDockSymbol.Gearshape),
                )
            }
            LiquidDock(tabs, selected, { selected = it }, windowInsets = WindowInsets(0))
        }
        "toolbar" -> LiquidToolbar("正在播放", subtitle = "海岸线") {
            LiquidIconButton(if (selected == 0) GlassSymbol.Heart else GlassSymbol.HeartFilled, "收藏") {
                selected = 1 - selected
            }
        }
        "tab-host" -> {
            val tabs = listOf(0 to "资料库", 1 to "已保存")
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                LiquidSegments(tabs, selected, { selected = it }, Modifier.fillMaxWidth())
                LiquidTabHost(selected, Modifier.fillMaxWidth().height(112.dp), prepare = listOf(1)) { page, active ->
                    var playing by rememberSaveable { mutableStateOf(false) }
                    LiquidPane(Modifier.fillMaxSize()) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Caption(if (page == 0) "海岸线" else "海风")
                            LiquidIconButton(
                                if (playing) GlassSymbol.Pause else GlassSymbol.Play,
                                if (playing) "暂停" else "播放", enabled = active,
                            ) { playing = !playing }
                        }
                    }
                }
            }
        }
        "list" -> LiquidPane(Modifier.fillMaxWidth().height(364.dp)) {
            TrackList(Modifier.fillMaxWidth().height(340.dp), PaddingValues(vertical = 8.dp))
        }
    }
}

@Composable
private fun FilmScaffold() {
    LiquidScaffold(
        modifier = Modifier.fillMaxSize().padding(top = 92.dp),
        topBar = { LiquidToolbar("资料库", Modifier.statusBarsPadding(), subtitle = "现场录音") },
    ) { insets -> TrackList(Modifier.fillMaxSize().padding(horizontal = 18.dp), insets) }
}

@Composable
private fun TrackList(modifier: Modifier, padding: PaddingValues) {
    val tracks = listOf(
        "海岸线", "海风", "太平洋的光", "海角", "浮木", "蓝调时刻",
        "退潮", "蒙塔拉", "云层", "水线", "港湾灯火", "日落",
        "余晖", "离岸", "月升", "第一缕光", "小海湾", "桥上的雾",
    )
    var playing by rememberSaveable { mutableIntStateOf(-1) }
    LiquidListPage(modifier, contentPadding = padding) {
        items(tracks.size, key = { it }) { index ->
            val active = index == playing
            Row(
                Modifier.fillMaxWidth().clickable { playing = if (active) -1 else index }
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                LiquidIcon(if (active) GlassSymbol.Pause else GlassSymbol.Play, null, size = 16.dp, tint = ink)
                Text(tracks[index], Modifier.weight(1f), color = ink, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                Text((index + 1).toString().padStart(2, '0'),
                    color = ink.copy(alpha = .65f), fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun FilmPresentation(id: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    var saved by rememberSaveable { mutableStateOf(false) }
    val dismiss = { open = false }
    if (id == "alert") {
        LiquidButton(if (saved) "已保存" else "保存草稿", { open = true }, Modifier.width(200.dp))
        LiquidAlert(
            visible = open, onDismissRequest = dismiss, title = "保存这份草稿？",
            message = "你可以稍后再写完。",
            buttons = listOf(
                GlassAlertButton("取消", dismiss, GlassAlertRole.Cancel),
                GlassAlertButton("保存", { saved = true; dismiss() }),
            ),
        )
    } else {
        val state = rememberLiquidSheetState(skipPartiallyExpanded = false)
        LiquidButton("详情", { open = true }, Modifier.width(200.dp))
        LiquidSheet(visible = open, onDismissRequest = dismiss, title = "歌曲详情", sheetState = state) {
            Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Caption("海岸线")
                Text("现场录音  ·  3 分钟", color = ink, fontSize = 16.sp)
                LiquidButton("完成", dismiss, Modifier.fillMaxWidth(), style = ButtonStyle.Prominent)
            }
        }
    }
}

@Composable
private fun FilmMenu(id: String) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableIntStateOf(if (id == "menu-item") -1 else 0) }
    val choices = when (id) {
        "menu-item" -> listOf("置顶", "加入收藏")
        "menu-separator" -> listOf("全部歌曲", "收藏", "清除筛选")
        else -> listOf("最新", "最早", "标题")
    }
    val label = if (selected < 0) "选项" else choices[selected]
    LiquidMenu(
        expanded = expanded, onExpandedChange = { expanded = it },
        itemCount = choices.size, separatorCount = if (id == "menu-separator") 1 else 0,
        reserveCheckmarkSpace = true,
        anchor = { show -> LiquidButton(label, show, Modifier.width(176.dp)) },
    ) { layer, close ->
        choices.forEachIndexed { index, choice ->
            val clear = id == "menu-separator" && index == 2
            if (clear) LiquidMenuSeparator()
            LiquidMenuItem(
                title = choice, onClick = {
                    selected = if (clear) 0 else index
                    close()
                },
                backdrop = layer, checked = if (clear) null else selected == index,
            )
        }
    }
}
