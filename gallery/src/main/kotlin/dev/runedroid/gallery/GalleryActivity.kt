package dev.runedroid.gallery

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.runedroid.liquid.ButtonStyle
import dev.runedroid.liquid.GlassIcon
import dev.runedroid.liquid.GlassQuality
import dev.runedroid.liquid.ReorderItem
import dev.runedroid.liquid.RuneDroid
import dev.runedroid.liquid.SliderStyle
import dev.runedroid.liquid.SwipeAction
import dev.runedroid.liquid.Tab
import dev.runedroid.liquid.TextRole
import dev.runedroid.liquid.liquidScene
import kotlin.math.roundToInt

class GalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val fromKotlin = intent.getBooleanExtra("kotlin", false) || intent.action == "dev.runedroid.gallery.MIXER"
        setContent {
            if (fromKotlin) Mixer() else RuneDroid(null, Modifier.fillMaxSize())
        }
    }
}

private val rooms = listOf("Studio", "Hall", "Live")
private val formats = listOf("Mono", "Stereo", "Surround")
private val sources = listOf("Microphone", "Line in", "USB")
private val factoryPresets = listOf("Blue hour", "Aurora", "Horizon")

/** A fully controlled Kotlin screen. The active control keeps its motion state while Kotlin updates labels. */
@Composable
private fun Mixer() {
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
    val tabs = listOf(
        Tab("Mixer", GlassIcon.Controls),
        Tab("Preset", GlassIcon.List),
        Tab("Library", GlassIcon.Heart, favorites.countOneBits().takeIf { it > 0 }?.toString()),
    )
    fun applyPreset(index: Int) {
        preset = factoryPresets[index]
        room = index
        tab = 0
        query = ""
    }
    val scene = liquidScene(tabs[tab].title, quality = GlassQuality.Automatic) {
        if (tab == 0) {
            section(1, preset.ifBlank { "Untitled" })
            toggle(2, "Spatial audio", spatial) { spatial = it }
            segments(3, "Room", rooms, room) { room = it }
            slider(4, "Volume  ${(level * 100).roundToInt()}%", level, SliderStyle.Volume) { level = it }
            menu(5, "Format · ${formats[format]}", formats) { format = it }
            sheet(6, "Input · ${sources[source]}", sources) { source = it }
            button(7, "Edit preset", ButtonStyle.Prominent) { tab = 1 }
            adaptiveSlider(14, "Voice isolation", separation, listOf("Ambient", "Auto", "Voice"), true) {
                separation = it
            }
        } else if (tab == 1) {
            field(8, "Preset name", preset) { preset = it }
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
    RuneDroid(scene, Modifier.fillMaxSize())
}
