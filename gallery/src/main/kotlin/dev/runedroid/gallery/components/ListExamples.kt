package dev.runedroid.gallery.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.preference.GlasmioEditTextPreference
import io.github.neoruaa.glasmio.preference.GlasmioListPreference
import io.github.neoruaa.glasmio.preference.GlasmioPreferenceGroupTitle
import io.github.neoruaa.glasmio.preference.GlasmioSwitchPreference
import io.github.neoruaa.glasmio.ui.GlasmioContextualAction
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioGroupedTableFooter
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioListRowText
import io.github.neoruaa.glasmio.ui.GlasmioListSwipeActions
import io.github.neoruaa.glasmio.ui.GlasmioReorderableGroup
import io.github.neoruaa.glasmio.ui.GlasmioSectionTitle
import io.github.neoruaa.glasmio.ui.GlasmioSwipeActionsConfiguration
import io.github.neoruaa.glasmio.ui.rememberGlasmioSwipeActionsState

private val shots = listOf(
    "North pier" to "Sunrise · 35 mm",
    "Fishing boats" to "Morning · 50 mm",
    "Tide pools" to "Low tide · 85 mm",
    "Lighthouse" to "Blue hour · 24 mm",
)
private val views = listOf("All shots", "Favorites", "Archive")

/** A reversible shot list. A shot keeps its identity when rows move or disappear. */
@Composable
fun ListExamples() {
    var name by rememberSaveable { mutableStateOf("Coast walk") }
    var view by rememberSaveable { mutableIntStateOf(0) }
    var arranging by rememberSaveable { mutableStateOf(false) }
    var order by rememberSaveable { mutableStateOf(IntArray(shots.size) { it }) }
    var favorites by rememberSaveable { mutableIntStateOf(1) }
    var archived by rememberSaveable { mutableIntStateOf(0) }
    var previous by rememberSaveable { mutableStateOf<IntArray?>(null) }
    var change by rememberSaveable { mutableStateOf("") }
    val swipe = rememberGlasmioSwipeActionsState()
    val visible = order.filter { id ->
        val bit = 1 shl id
        if (view == 2) archived and bit != 0
        else archived and bit == 0 && (view == 0 || favorites and bit != 0)
    }
    fun checkpoint(message: String) {
        swipe.close()
        previous = intArrayOf(favorites, archived, *order)
        change = message
    }

    Column(Modifier.fillMaxWidth()) {
        GlasmioSectionTitle(name)
        if (visible.isEmpty()) {
            GlasmioGroupedList {
                GlasmioListRow(
                    title = when (view) {
                        1 -> "No favorites yet"
                        2 -> "Archive is empty"
                        else -> "All shots archived"
                    },
                    showTopSeparator = false,
                )
            }
        } else if (arranging) {
            GlasmioReorderableGroup(
                items = visible,
                dragHandleContentDescription = "Reorder shot",
                moveUpLabel = "Move earlier",
                moveDownLabel = "Move later",
                onReorder = { moved ->
                    checkpoint("Reordered shots")
                    // Keep hidden photos in their original slots.
                    val next = moved.iterator()
                    order = order.map { if (it in visible) next.next() else it }.toIntArray()
                },
            ) { id -> GlasmioListRowText(shots[id].first, Modifier.weight(1f)) }
        } else {
            GlasmioGroupedList {
                visible.forEachIndexed { index, id ->
                    key(id) {
                        val (title, note) = shots[id]
                        val bit = 1 shl id
                        val saved = favorites and bit != 0
                        val restore = archived and bit != 0
                        fun favorite() {
                            checkpoint(if (saved) "Removed from favorites" else "Added to favorites")
                            favorites = favorites xor bit
                        }
                        GlasmioListSwipeActions(
                            state = swipe,
                            leadingSwipeActions = GlasmioSwipeActionsConfiguration(
                                actions = listOf(GlasmioContextualAction(if (saved) "Unfavorite" else "Favorite") { favorite() }),
                            ),
                            trailingSwipeActions = GlasmioSwipeActionsConfiguration(
                                actions = listOf(GlasmioContextualAction(if (restore) "Restore" else "Archive") {
                                    checkpoint(if (restore) "Restored $title" else "Archived $title")
                                    archived = archived xor bit
                                }),
                            ),
                        ) {
                            GlasmioListRow(
                                title = title, subtitle = note,
                                detail = if (saved) "Favorite" else null,
                                showTopSeparator = index > 0, showDisclosure = false,
                                onClick = ::favorite,
                            )
                        }
                    }
                }
            }
        }
        previous?.let { snapshot ->
            GlasmioGroupedList(Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                GlasmioListRow(
                    title = "Undo", subtitle = change, titleColor = LocalGlassColors.current.accent,
                    showTopSeparator = false, showDisclosure = false,
                    onClick = {
                        swipe.close()
                        favorites = snapshot[0]
                        archived = snapshot[1]
                        order = snapshot.copyOfRange(2, snapshot.size)
                        previous = null
                    },
                )
            }
        }
        if (visible.isNotEmpty() && !arranging) {
            GlasmioGroupedTableFooter(
                if (view == 2) "Swipe a shot to restore it." else "Tap to mark a favorite. Swipe to archive.",
            )
        }

        GlasmioPreferenceGroupTitle("Collection", Modifier.padding(top = 20.dp))
        GlasmioGroupedList {
            GlasmioEditTextPreference(
                title = { GlasmioListRowText("Name") }, value = name,
                onValueChange = { name = it.trim() }, isInputValid = { it.trim().length in 1..32 },
                showTopSeparator = false,
            )
            GlasmioListPreference(
                title = { GlasmioListRowText("Show") },
                selectedValue = view, values = views.indices.toList(), valueText = { views[it] },
                onValueSelected = {
                    swipe.close()
                    view = it
                    arranging = false
                },
            )
            GlasmioSwitchPreference(
                title = { GlasmioListRowText("Reorder shots") },
                checked = arranging,
                onCheckedChange = {
                    swipe.close()
                    arranging = it
                },
                rowClickable = true, isEnabled = visible.size > 1 || arranging,
                switchContentDescription = "Reorder shots",
            )
        }
    }
}
