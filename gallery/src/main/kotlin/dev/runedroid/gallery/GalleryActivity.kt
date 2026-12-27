package dev.runedroid.gallery

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.liquiddroid.compose.rememberLiquidTouchFeedback
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.runedroid.gallery.components.Example
import dev.liquiddroid.liquid.ButtonStyle
import dev.liquiddroid.liquid.GalleryExample
import dev.liquiddroid.liquid.GlassAppearance
import dev.liquiddroid.liquid.GlassBackdrop
import dev.liquiddroid.liquid.GlassIcon
import dev.liquiddroid.liquid.GlassQuality
import dev.liquiddroid.liquid.MenuEntry
import dev.liquiddroid.liquid.ReorderItem
import dev.liquiddroid.liquid.LiquidDroid
import dev.liquiddroid.liquid.SliderStyle
import dev.liquiddroid.liquid.SwipeAction
import dev.liquiddroid.liquid.Tab
import dev.liquiddroid.liquid.TextRole
import dev.liquiddroid.liquid.ToolbarAction
import dev.liquiddroid.liquid.liquidScene
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class GalleryActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState != null && android.os.Build.VERSION.SDK_INT == 35) {
            // Android 15 can keep a decor's original inset listener across
            // Activity.recreate(). On an enforced edge-to-edge window a second
            // setDecorFitsSystemWindows(false) is ignored. Keep layout under
            // both bars without changing their visibility or icon appearance.
            @Suppress("DEPRECATION")
            with(window.decorView) {
                systemUiVisibility = systemUiVisibility or android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            }
        }
        val fromKotlin = intent.getBooleanExtra("kotlin", false) || intent.action == "dev.runedroid.gallery.MIXER"
        // Both renderers need a live surface to produce their first frame.
        // Release the system launch view when the initial content is ready.
        var cover: android.window.SplashScreenView? = null
        var visible = false
        fun reveal() {
            visible = true
            cover?.remove()
            cover = null
        }
        splashScreen.setOnExitAnimationListener { view ->
            if (visible) view.remove() else {
                cover = view
                view.postDelayed({ if (cover === view) reveal() }, 3000)
            }
        }
        val entry = when {
            fromKotlin -> Example.Mixer
            !intent.getBooleanExtra("rune", false) -> null
            else -> {
                val demo = GalleryExample.entries.find { it.name == intent.getStringExtra("example") }
                    ?: GalleryExample.Materials
                Example.entries.single { it.demo == demo }
            }
        }
        setContent {
            val preferences by produceState<GalleryPreferences?>(null) {
                value = withContext(Dispatchers.IO) { GalleryPreferences(applicationContext) }
            }
            preferences?.let { loaded ->
                val strong by remember(loaded) { derivedStateOf { loaded.current.strongHaptics } }
                val feedback = rememberLiquidTouchFeedback(strong)
                CompositionLocalProvider(LocalHapticFeedback provides feedback) {
                    GalleryRoot(entry, intent.getStringExtra("page"), loaded, ::finish) {
                        reveal()
                        reportFullyDrawn()
                    }
                }
            }
        }
    }
}

private val rooms = listOf("录音棚", "大厅", "现场")
private val formats = listOf("单声道", "立体声", "环绕声")
private val sources = listOf("麦克风", "线路输入", "USB")
private val factoryPresets = listOf("蓝调时刻", "极光", "地平线")

// The system picker grants access to one user-selected photo. Resize and
// normalize its orientation off the UI thread before handing it to Rune.
private fun preparePhoto(resolver: ContentResolver, uri: Uri): GlassBackdrop? {
    return try {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val side = maxOf(info.size.width, info.size.height)
            if (side > 2048) {
                val scale = 2048.0 / side
                decoder.setTargetSize(
                    (info.size.width * scale).roundToInt().coerceAtLeast(1),
                    (info.size.height * scale).roundToInt().coerceAtLeast(1),
                )
            }
        }
        try {
            val buffer = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, buffer)) return null
            GlassBackdrop.jpeg(buffer.toByteArray())
        } finally {
            bitmap.recycle()
        }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

/** A fully controlled Kotlin screen. The active control keeps its motion state while Kotlin updates labels. */
@Composable
internal fun Mixer(presented: () -> Unit, error: (String) -> Unit, appearance: GlassAppearance, opaque: Boolean) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var spatial by rememberSaveable { mutableStateOf(true) }
    var level by rememberSaveable { mutableFloatStateOf(0.65f) }
    var room by rememberSaveable { mutableIntStateOf(0) }
    var source by rememberSaveable { mutableIntStateOf(0) }
    var format by rememberSaveable { mutableIntStateOf(1) }
    var preset by rememberSaveable { mutableStateOf("蓝调时刻") }
    var balance by rememberSaveable { mutableIntStateOf(1) }
    var separation by rememberSaveable { mutableFloatStateOf(0.5f) }
    var order by rememberSaveable { mutableStateOf(intArrayOf(0, 1, 2)) }
    var favorites by rememberSaveable { mutableIntStateOf(1) }
    var query by rememberSaveable { mutableStateOf("") }
    var uri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var backdrop by remember { mutableStateOf<GlassBackdrop?>(null) }
    var failed by remember { mutableStateOf(false) }
    var reloadPhoto by remember { mutableIntStateOf(0) }
    var loadingPhoto by remember { mutableStateOf(false) }
    val resolver = LocalContext.current.contentResolver
    val choosePhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) {
        if (it != null) uri = it
    }
    LaunchedEffect(uri, reloadPhoto) {
        failed = false
        val selected = uri
        loadingPhoto = selected != null
        backdrop = if (selected == null) null else withContext(Dispatchers.IO) {
            preparePhoto(resolver, selected)
        }
        failed = selected != null && backdrop == null
        loadingPhoto = false
    }
    val tabs = remember(favorites) {
        listOf(
            Tab("调音台", GlassIcon.Controls),
            Tab("预设", GlassIcon.List),
            Tab("资料库", GlassIcon.Heart, favorites.countOneBits().takeIf { it > 0 }?.toString()),
        )
    }
    val formatOptions = remember(format, room) {
        formats.mapIndexed { index, title -> MenuEntry(index + 1, title, checked = format == index) } +
            MenuEntry(4, "声学环境", GlassIcon.Layers, separated = true,
                children = rooms.mapIndexed { index, title -> MenuEntry(index + 10, title, checked = index == room) })
    }
    fun applyPreset(index: Int) {
        preset = factoryPresets[index]
        room = index
        tab = 0
        query = ""
    }
    val scene = liquidScene(tabs[tab].title, quality = GlassQuality.Automatic,
        appearance = appearance, reduceTransparency = opaque) {
        if (uri != null) {
            pullToRefresh(45, "重新加载照片", loadingPhoto) { reloadPhoto++ }
        }
        if (tab == 0) {
            section(1, preset.ifBlank { "未命名" })
            toggle(2, "空间音频", spatial) { spatial = it }
            segments(3, "房间", rooms, room) { room = it }
            slider(4, "音量  ${(level * 100).roundToInt()}%", level, SliderStyle.Volume) { level = it }
            actionMenu(
                5, "格式 · ${formats[format]}",
                formatOptions,
            ) { key ->
                if (key >= 10) room = key - 10 else format = key - 1
            }
            actionSheet(6, "输入 · ${sources[source]}", sources) { if (it != null) source = it }
            button(7, "编辑预设", ButtonStyle.Prominent) { tab = 1 }
            adaptiveSlider(14, "人声隔离", separation, listOf("环境", "自动", "人声"), true) {
                separation = it
            }
        } else if (tab == 1) {
            editor(8, "预设名称", preset) { preset = it }
            picker(9, "左右平衡", listOf("左", "居中", "右"), balance) { balance = it }
            row(10, "房间", rooms[room]) { tab = 0 }
            alert(11, "重置这个预设？", "恢复原来的名称、声音和输入。", "重置", "取消") {
                if (it) {
                    preset = "蓝调时刻"
                    level = 0.65f
                    room = 0
                    source = 0
                    format = 1
                    balance = 1
                    separation = 0.5f
                    spatial = true
                }
            }
            button(12, "完成", ButtonStyle.Prominent) { tab = 0 }
            section(40, "背景")
            button(41, if (uri == null) "选择照片" else "更换照片") { choosePhoto.launch("image/*") }
            if (failed) text(42, "打不开这张照片，换一张试试。", TextRole.Footnote)
            if (uri != null) button(43, "移除照片") { uri = null }
            val mask = 1 shl room
            val saved = favorites and mask != 0
            navigationAccessory(
                44, factoryPresets[room], GlassIcon.Volume,
                if (saved) ToolbarAction("取消收藏", GlassIcon.Check)
                else ToolbarAction("收藏", GlassIcon.Heart),
            ) { favorites = favorites xor mask }
        } else {
            val visible = order.filter { factoryPresets[it].contains(query.trim(), ignoreCase = true) }
            if (visible.isEmpty()) {
                unavailable(20, "没有匹配的预设", "换个名字试试。", "清除搜索") { query = "" }
            } else {
                group(21, "预设") {
                    visible.forEach { index ->
                        val mask = 1 shl index
                        val saved = favorites and mask != 0
                        swipeRow(
                            30 + index, factoryPresets[index], rooms[index] + if (saved) " · 已收藏" else "",
                            leading = SwipeAction("应用") { applyPreset(index) },
                            trailing = SwipeAction(if (saved) "取消保存" else "保存") { favorites = favorites xor mask },
                        ) { applyPreset(index) }
                    }
                }
                text(22, "滑动可应用或保存预设。", TextRole.Footnote)
                if (query.isBlank()) {
                    reorderableList(23, "预设顺序", order.map { ReorderItem(it + 1, factoryPresets[it]) }) { from, to ->
                        val changed = order.toMutableList()
                        changed.add(to, changed.removeAt(from))
                        order = changed.toIntArray()
                    }
                }
            }
            floatingSearch(24, "搜索预设", query) { query = it }
        }
        navigationBar(13, tabs, tab) { tab = it }
    }
    LiquidDroid(scene.withBackdrop(backdrop), Modifier.fillMaxSize(), presented, error)
}
