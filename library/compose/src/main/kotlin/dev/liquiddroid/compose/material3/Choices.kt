package dev.liquiddroid.compose.material3

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import dev.liquiddroid.compose.LiquidSegments

/** One destination, tab or segment, described by the app's own item call. */
@Stable
internal class Choice(position: Float) {
    var position by mutableFloatStateOf(position)
    var selected by mutableStateOf(false)
    var enabled by mutableStateOf(true)
    var tall by mutableStateOf(false)
    var onClick by mutableStateOf({})
    var content by mutableStateOf<@Composable () -> Unit>({})
}

/** The items of one row, in the order a reader sees them. */
@Stable
internal class Choices {
    private val entries = mutableStateListOf<Choice>()

    val inOrder: List<Choice> by derivedStateOf { entries.sortedBy { it.position } }

    // Items compose in reading order, so the first frame is right before anything is placed.
    fun add(): Choice = Choice(entries.size.toFloat()).also { entries += it }

    fun remove(item: Choice) { entries -= item }
}

internal val LocalChoices = compositionLocalOf<Choices?> { null }

@Composable
internal fun rememberChoice(
    choices: Choices,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    tall: Boolean = false,
    content: @Composable () -> Unit,
): Choice {
    val choice = remember(choices) { choices.add() }
    DisposableEffect(choice) { onDispose { choices.remove(choice) } }
    choice.selected = selected
    choice.enabled = enabled
    choice.tall = tall
    choice.onClick = onClick
    choice.content = content
    return choice
}

/**
 * Carries an item's name, state and action for accessibility and tests. It draws nothing and takes
 * no touches, so the lens above it receives taps and drags.
 */
internal fun Modifier.choiceTarget(choice: Choice, itemRole: Role = Role.Tab): Modifier =
    onPlaced { choice.position = it.positionInParent().x }
        .semantics(mergeDescendants = true) {
            role = itemRole
            selected = choice.selected
            if (!choice.enabled) disabled()
            onClick {
                if (choice.enabled) choice.onClick()
                choice.enabled
            }
        }
        .drawWithContent {}

/** The track and the lens that slides between [choices]. */
@Composable
internal fun ChoiceLens(choices: Choices, height: Dp, modifier: Modifier = Modifier) {
    val items = choices.inOrder
    if (items.isEmpty()) return
    LiquidSegments(
        items = items.map { it to "" },
        selected = items.firstOrNull { it.selected },
        onSelected = { it.onClick() },
        onReselect = { it.onClick() },
        modifier = modifier.fillMaxWidth().clearAndSetSemantics {},
        height = height,
        disabledItems = items.filterNot { it.enabled }.toSet(),
        itemContent = { item, _ -> item.content() },
    )
}

/** Lays out children side by side in equal widths at the full height. */
@Composable
internal fun EqualColumns(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { children, constraints ->
        val width = constraints.maxWidth / children.size.coerceAtLeast(1)
        val placed = children.map { it.measure(Constraints.fixed(width, constraints.maxHeight)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placed.forEachIndexed { index, child -> child.placeRelative(index * width, 0) }
        }
    }
}
