package dev.runedroid.gallery

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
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

private val stops = listOf("Monterey", "Carmel", "Big Sur", "Morro Bay")

/** The film uses the same Android host, scene packets and touch handlers as a consumer app. */
@Composable
internal fun FilmNative(id: String) = key(id) {
    val title = when (id) {
        "native" -> "Soundscape"
        "editor" -> "Album name"
        "swipe" -> "Saved places"
        "reorder" -> "Road trip"
        "progress" -> "Export"
        "refresh" -> "Shared album"
        "message" -> "Messages"
        "page-control" -> "Postcards"
        "popover" -> "Photography"
        "search" -> "Places"
        "actions" -> "Library"
        "unavailable" -> "Favorites"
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
    var volume by remember { mutableFloatStateOf(.25f) }
    var enabled by remember { mutableStateOf(true) }
    var name by remember { mutableStateOf("Morning on the coast") }
    var places by remember { mutableStateOf(stops) }
    var current by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    var updated by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(emptySet<String>()) }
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
                surface(1, if (enabled) "Ocean waves" else "Paused", SurfaceStyle.ClearLarge) { enabled = !enabled }
                slider(2, "Volume", volume, SliderStyle.Volume) { volume = it }
                toggle(3, "Play sounds", enabled) { enabled = it }
            }
            "editor" -> editor(1, "Name", name) { name = it }
            "swipe" -> {
                if (places.isEmpty()) unavailable(2, "No saved places", "Show your original list.", "Restore") {
                    places = stops
                } else group(1, "California") {
                    for (place in places) {
                        val pinned = place in saved
                        swipeRow(
                            10 + stops.indexOf(place), place, if (pinned) "Pinned" else "Pacific Coast",
                            leading = SwipeAction(if (pinned) "Unpin" else "Pin") {
                                saved = if (pinned) saved - place else saved + place
                            },
                            trailing = SwipeAction("Remove", destructive = true) { places = places - place },
                        ) { saved = if (pinned) saved - place else saved + place }
                    }
                }
            }
            "reorder" -> {
                val items = places.map { ReorderItem(stops.indexOf(it) + 1, it) }
                reorderableList(1, "Stops", items) { from, to ->
                    val moved = places.toMutableList()
                    moved.add(to, moved.removeAt(from))
                    places = moved
                }
            }
            "progress" -> {
                val fraction = .08f + .92f * amount.value
                val percent = (fraction * 100).toInt()
                progress(1, "Coastline.mov  ·  $percent%", fraction)
                if (percent < 100) activity(2, "Saving video") else text(3, "Saved to Photos", TextRole.Headline)
            }
            "refresh" -> {
                pullToRefresh(1, "Refresh album", refreshing) { refreshing = true }
                group(2, "Pacific Coast") {
                    if (updated) row(3, "Sunset at Big Sur", if (current == 3) "4 photos" else "Just now") { current = 3 }
                    row(4, "Point Lobos", if (current == 4) "12 photos" else "Yesterday") { current = 4 }
                    row(5, "Carmel Beach", if (current == 5) "8 photos" else "Friday") { current = 5 }
                }
            }
            "message" -> {
                message(1, "Meet at the beach?", outgoing = false) { current = 1 }
                message(2, "Just before sunset", outgoing = true) { current = 2 }
                if (current > 0) message(3, "See you there!", outgoing = false) { current = 0 }
            }
            "page-control" -> {
                surface(1, stops[current], SurfaceStyle.ClearLarge) { current = (current + 1) % stops.size }
                pageControl(2, "Stops", stops.size, current) { current = it }
            }
            "popover" -> popover(1, "Golden hour", "Warm, soft light just before sunset.")
            "search" -> {
                floatingSearch(1, "Search places", query) { query = it }
                if (enabled) searchToken(2, "Favorites") { enabled = false }
                val results = stops.filter {
                    (!enabled || it == "Big Sur" || it in saved) && it.contains(query, ignoreCase = true)
                }
                if (results.isEmpty()) unavailable(3, "No matches", "Try another place.", "Clear search") { query = "" }
                else group(4, "California") {
                    for (place in results) {
                        row(10 + stops.indexOf(place), place, if (place in saved) "Saved" else "") {
                            saved = if (place in saved) saved - place else saved + place
                        }
                    }
                }
            }
            "actions" -> {
                val folders = listOf("Favorites", "Archive")
                actionSheet(1, "Move track", folders) { index ->
                    if (index != null) current = index
                }
                text(2, "Folder · " + folders[current])
            }
            "unavailable" -> {
                if (enabled) unavailable(1, "No favorites yet", "Save a place to find it here.", "Browse places") {
                    enabled = false
                } else group(2, "California") {
                    stops.forEachIndexed { index, place ->
                        row(10 + index, place, if (place in saved) "Favorite" else "") {
                            saved = if (place in saved) saved - place else saved + place
                        }
                    }
                }
            }
        }
    }
    LiquidDroid(scene, Modifier.fillMaxSize(), onFirstFrame = { ready = true })
}

/** Fractions of the edge-to-edge 1080 × 2340 capture viewport. No IME or clipboard actions. */
internal fun nativeFilmGesture(
    id: String,
    tap: (Float, Float) -> Unit,
    swipe: (Float, Float, Float, Float, Long) -> Unit,
) {
    when (id) {
        "native" -> {
            swipe(.32f, .42f, .76f, .42f, 720)
            SystemClock.sleep(310)
            tap(.82f, .49f)
        }
        "editor" -> tap(.17f, .28f) // Select All
        "swipe" -> swipe(.77f, .24f, .46f, .24f, 550)
        "reorder" -> swipe(.86f, .245f, .86f, .385f, 880)
        "refresh" -> swipe(.48f, .39f, .48f, .78f, 570)
        "message" -> tap(.24f, .20f)
        "page-control" -> {
            tap(.375f, .39f)
            SystemClock.sleep(500)
            tap(.49f, .39f)
            SystemClock.sleep(500)
            tap(.26f, .39f)
        }
        "popover" -> {
            tap(.50f, .20f)
            SystemClock.sleep(1280)
            tap(.50f, .62f)
        }
        "search" -> tap(.17f, .195f)
        "unavailable" -> tap(.50f, .29f)
        "actions" -> {
            tap(.48f, .20f)
            SystemClock.sleep(950)
            tap(.50f, .883f)
        }
        "progress" -> Unit // Driven by the frame clock after first presentation.
        else -> error("Unknown native gesture $id")
    }
}
