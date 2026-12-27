package dev.liquiddroid.compose.material3

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import dev.liquiddroid.compose.LiquidSegments

/** One destination, tab or segment, described by the app's own item call. */
@Stable
internal class Choice(position: Float) {
    var position by mutableFloatStateOf(position)
    var width by mutableIntStateOf(0)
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

    /** The lens lays its items out in reading order, so physical positions are reversed first. */
    var rtl by mutableStateOf(false)
    var rowWidth by mutableIntStateOf(0)

    val inOrder: List<Choice> by derivedStateOf {
        if (rtl) entries.sortedByDescending { it.position } else entries.sortedBy { it.position }
    }

    /**
     * True when something else shares the row, such as a tab with custom content or a gap for a
     * button. Equal lens segments would then cover it, so every item draws and handles itself.
     */
    val mixed: Boolean by derivedStateOf {
        entries.isNotEmpty() && entries.all { it.width > 0 } &&
            rowWidth - entries.sumOf { it.width } > entries.size
    }

    // Items compose in reading order, so the first frame is right before anything is placed.
    fun add(): Choice = Choice(if (rtl) -entries.size.toFloat() else entries.size.toFloat()).also { entries += it }

    fun remove(item: Choice) { entries -= item }
}

internal val LocalChoices = compositionLocalOf<Choices?> { null }

@Composable
internal fun rememberChoices(): Choices {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return remember { Choices() }.also { it.rtl = rtl }
}

internal fun Modifier.choiceRow(choices: Choices): Modifier = onSizeChanged { choices.rowWidth = it.width }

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
 * no touches, so the lens above it receives taps and drags. In a [Choices.mixed] row there is no
 * lens, so it does both.
 */
internal fun Modifier.choiceTarget(choices: Choices, choice: Choice, itemRole: Role = Role.Tab): Modifier =
    if (choices.mixed) selectable(choice.selected, enabled = choice.enabled, role = itemRole) { choice.onClick() }
    else semantics(mergeDescendants = true) {
            role = itemRole
            selected = choice.selected
            if (!choice.enabled) disabled()
            onClick {
                if (choice.enabled) choice.onClick()
                choice.enabled
            }
        }
        .drawWithContent {}

/** Goes before the app's own modifier, whose padding must not count as a gap in the row. */
internal fun Modifier.choicePlace(choice: Choice): Modifier = onPlaced {
    choice.position = it.positionInParent().x
    choice.width = it.size.width
}

/** The track and the lens that slides between [choices]. */
@Composable
internal fun ChoiceLens(choices: Choices, height: Dp, modifier: Modifier = Modifier) {
    val items = choices.inOrder
    if (items.isEmpty() || choices.mixed) return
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
