package dev.liquiddroid.compose

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.delay

/**
 * Keeps the roots of a small, bounded tab bar measured. The arriving tab fades over
 * the previous one. Inactive pages are unplaced after the transition. Keeping them
 * at zero alpha would still submit their live glass filters on some renderers.
 * Use the active flag in the content callback to suspend work such as playback or Back handlers.
 *
 * [prepare] runs in order during quiet time. Include only cheap, side-effect-free screens
 * that benefit from first-tap preparation. Keys must be stable and unique.
 */
@Composable
public fun <K : Any> LiquidTabHost(
    selected: K,
    modifier: Modifier = Modifier,
    prepare: List<K> = emptyList(),
    content: @Composable (key: K, active: Boolean) -> Unit,
) {
    val mounted = remember { mutableStateListOf(selected) }
    // Enter unprepared destinations immediately, including a tap during warmup.
    val visibleKeys = if (selected in mounted) mounted.toList() else mounted + selected
    SideEffect { if (selected !in mounted) mounted.add(selected) }
    LaunchedEffect(selected, prepare) {
        if (prepare.isEmpty()) return@LaunchedEffect
        delay(420)
        for (item in prepare) {
            if (item in mounted) continue
            withFrameNanos { }
            if (item !in mounted) mounted.add(item)
            // Separate the preparation costs. Any new selection cancels this effect.
            delay(220)
        }
    }
    val transition = updateTransition(selected, label = "Tab selection")
    val base = transition.currentState
    // Keep interrupted fades alive until they actually reach zero. In A → B → C
    // the previous settled tab can still be A while B is already on screen.
    val opacity = visibleKeys.map { item ->
        key(item) {
            transition.animateFloat(
                transitionSpec = { spring(stiffness = Spring.StiffnessMediumLow) },
                label = "Tab opacity",
            ) { destination -> if (destination == item) 1f else 0f }
        }
    }
    val drawing = opacity.map { value -> remember(value) { derivedStateOf { value.value > 0f } } }
    Layout(
        modifier = modifier.fillMaxSize(),
        content = {
            for (item in visibleKeys) key(item) {
                val active = item == selected
                Box(
                    Modifier.fillMaxSize()
                        .then(if (active) InputShield else InactivePage),
                ) { content(item, active) }
            }
        },
    ) { measurables, constraints ->
        val children = measurables.map { it.measure(constraints) }
        val current = visibleKeys.indexOf(selected)
        val previous = visibleKeys.indexOf(base)
        layout(children[current].width, children[current].height) {
            for (i in children.indices) {
                if (i == current || i == previous || drawing[i].value) {
                    // Keep a single opaque base under the spring, including when the
                    // gesture reverses. Two partially transparent pages darken the
                    // background and require a second full-size HDR render target.
                    val z = if (i == current) 2f else if (i == previous) 0f else 1f
                    children[i].placeWithLayer(0, 0, zIndex = z) {
                        alpha = if (i == previous) 1f else opacity[i].value.coerceIn(0f, 1f)
                    }
                }
            }
        }
    }
}

// Hit-test the incoming page over the entire container, including empty space,
// without consuming input meant for its own controls or an ancestor back gesture.
private val InputShield = Modifier.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }

private val InactivePage = Modifier.clearAndSetSemantics { }
    .focusProperties { canFocus = false }
    .pointerInput(Unit) {
        // A gesture may have started just before a second tab won selection.
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
