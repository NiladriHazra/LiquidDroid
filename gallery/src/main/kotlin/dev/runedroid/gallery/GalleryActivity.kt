package dev.runedroid.gallery

import android.content.ContentResolver
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.widget.TextView
import android.view.Gravity
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.viewinterop.AndroidView
import dev.runedroid.gallery.components.Example
import dev.runedroid.liquid.ButtonStyle
import dev.runedroid.liquid.GalleryExample
import dev.runedroid.liquid.GlassAppearance
import dev.runedroid.liquid.GlassBackdrop
import dev.runedroid.liquid.GlassIcon
import dev.runedroid.liquid.GlassQuality
import dev.runedroid.liquid.LiquidView
import dev.runedroid.liquid.MenuEntry
import dev.runedroid.liquid.ReorderItem
import dev.runedroid.liquid.RuneDroid
import dev.runedroid.liquid.SliderStyle
import dev.runedroid.liquid.SwipeAction
import dev.runedroid.liquid.Tab
import dev.runedroid.liquid.TextRole
import dev.runedroid.liquid.ToolbarAction
import dev.runedroid.liquid.galleryScene
import dev.runedroid.liquid.liquidScene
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
        if (!fromKotlin && !intent.getBooleanExtra("rune", false)) {
            setContent {
                val preferences by produceState<GalleryPreferences?>(null) {
                    value = withContext(Dispatchers.IO) { GalleryPreferences(applicationContext) }
                }
                val loaded = preferences ?: return@setContent
                Showcase(intent.getStringExtra("page"), loaded, onPresented = { reveal(); reportFullyDrawn() }) { example ->
                    startActivity(Intent(this, GalleryActivity::class.java)
                        .putExtra(if (example == Example.Mixer) "kotlin" else "rune", true)
                        .putExtra("example", example.demo?.name))
                }
            }
            return
        }
        val example = GalleryExample.entries.find { it.name == intent.getStringExtra("example") }
            ?: GalleryExample.Materials
        setContent {
            var failed by remember { mutableStateOf(false) }
            val settings by produceState<GalleryOptions?>(null) {
                try {
                    value = withContext(Dispatchers.IO) {
                        LiquidView.preloadRenderer()
                        GalleryPreferences(applicationContext).current
                    }
                } catch (_: UnsatisfiedLinkError) {
                    failed = true
                    reveal()
                }
            }
            if (failed) {
                AndroidView(
                    factory = { ctx ->
                        TextView(ctx).apply {
                            gravity = Gravity.CENTER
                            text = getString(R.string.renderer_error)
                            textSize = 18f
                            setPadding(48, 0, 48, 0)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                return@setContent
            }
            val glass = settings?.glass ?: return@setContent
            if (settings?.showFps == true) FrameRateOverlay(window, rune = true)
            val presented: () -> Unit = { reveal(); reportFullyDrawn() }
            val error: (String) -> Unit = { failed = true; reveal() }
            if (fromKotlin) Mixer(presented, error, glass.appearance, glass.reducedTransparency)
            else {
                val scene = remember(example, glass) {
                    galleryScene(example, glass.appearance, glass.reducedTransparency) { finish() }
                }
                RuneDroid(scene, Modifier.fillMaxSize(), presented, error)
            }
        }
    }
}

private val rooms = listOf("Studio", "Hall", "Live")
private val formats = listOf("Mono", "Stereo", "Surround")
private val sources = listOf("Microphone", "Line in", "USB")
private val factoryPresets = listOf("Blue hour", "Aurora", "Horizon")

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
private fun Mixer(presented: () -> Unit, error: (String) -> Unit, appearance: GlassAppearance, opaque: Boolean) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var spatial by rememberSaveable { mutableStateOf(true) }
    var level by rememberSaveable { mutableFloatStateOf(0.65f) }
    var room by rememberSaveable { mutableIntStateOf(0) }
    var source by rememberSaveable { mutableIntStateOf(0) }
    var format by rememberSaveable { mutableIntStateOf(1) }
    var preset by rememberSaveable { mutableStateOf("Blue hour") }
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
            Tab("Mixer", GlassIcon.Controls),
            Tab("Preset", GlassIcon.List),
            Tab("Library", GlassIcon.Heart, favorites.countOneBits().takeIf { it > 0 }?.toString()),
        )
    }
    val formatOptions = remember(format, room) {
        formats.mapIndexed { index, title -> MenuEntry(index + 1, title, checked = format == index) } +
            MenuEntry(4, "Acoustics", GlassIcon.Layers, separated = true,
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
            pullToRefresh(45, "Reload photo", loadingPhoto) { reloadPhoto++ }
        }
        if (tab == 0) {
            section(1, preset.ifBlank { "Untitled" })
            toggle(2, "Spatial audio", spatial) { spatial = it }
            segments(3, "Room", rooms, room) { room = it }
            slider(4, "Volume  ${(level * 100).roundToInt()}%", level, SliderStyle.Volume) { level = it }
            actionMenu(
                5, "Format · ${formats[format]}",
                formatOptions,
            ) { key ->
                if (key >= 10) room = key - 10 else format = key - 1
            }
            actionSheet(6, "Input · ${sources[source]}", sources) { if (it != null) source = it }
            button(7, "Edit preset", ButtonStyle.Prominent) { tab = 1 }
            adaptiveSlider(14, "Voice isolation", separation, listOf("Ambient", "Auto", "Voice"), true) {
                separation = it
            }
        } else if (tab == 1) {
            editor(8, "Preset name", preset) { preset = it }
            picker(9, "Balance", listOf("Left", "Center", "Right"), balance) { balance = it }
            row(10, "Room", rooms[room]) { tab = 0 }
            alert(11, "Reset preset?", "Restore the original name, sound and input.", "Reset", "Cancel") {
                if (it) {
                    preset = "Blue hour"
                    level = 0.65f
                    room = 0
                    source = 0
                    format = 1
                    balance = 1
                    separation = 0.5f
                    spatial = true
                }
            }
            button(12, "Done", ButtonStyle.Prominent) { tab = 0 }
            section(40, "Backdrop")
            button(41, if (uri == null) "Choose photo" else "Change photo") { choosePhoto.launch("image/*") }
            if (failed) text(42, "Couldn’t open this photo. Try another image.", TextRole.Footnote)
            if (uri != null) button(43, "Remove photo") { uri = null }
            val mask = 1 shl room
            val saved = favorites and mask != 0
            navigationAccessory(
                44, factoryPresets[room], GlassIcon.Volume,
                if (saved) ToolbarAction("Remove favorite", GlassIcon.Check)
                else ToolbarAction("Favorite", GlassIcon.Heart),
            ) { favorites = favorites xor mask }
        } else {
            val visible = order.filter { factoryPresets[it].contains(query.trim(), ignoreCase = true) }
            if (visible.isEmpty()) {
                unavailable(20, "No matching presets", "Try a different name.", "Clear search") { query = "" }
            } else {
                group(21, "Presets") {
                    visible.forEach { index ->
                        val mask = 1 shl index
                        val saved = favorites and mask != 0
                        swipeRow(
                            30 + index, factoryPresets[index], rooms[index] + if (saved) " · Favorite" else "",
                            leading = SwipeAction("Apply") { applyPreset(index) },
                            trailing = SwipeAction(if (saved) "Unsave" else "Save") { favorites = favorites xor mask },
                        ) { applyPreset(index) }
                    }
                }
                text(22, "Swipe to apply or save a preset.", TextRole.Footnote)
                if (query.isBlank()) {
                    reorderableList(23, "Preset order", order.map { ReorderItem(it + 1, factoryPresets[it]) }) { from, to ->
                        val changed = order.toMutableList()
                        changed.add(to, changed.removeAt(from))
                        order = changed.toIntArray()
                    }
                }
            }
            floatingSearch(24, "Search presets", query) { query = it }
        }
        navigationBar(13, tabs, tab) { tab = it }
    }
    RuneDroid(scene.withBackdrop(backdrop), Modifier.fillMaxSize(), presented, error)
}
