package dev.liquiddroid.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

@Composable
internal fun usesGlass(): Boolean {
    val style = LocalStyle.current
    return LocalSurface.current?.let(style::glassFor) ?: style.styling.full
}

// Selected-app mode uses platform controls on surfaces that the user left plain.
@Composable
internal fun PlainPane(
    modifier: Modifier, shape: Shape?, onClick: (() -> Unit)?, onLongClick: (() -> Unit)?,
    content: @Composable BoxScope.() -> Unit
) {
    val surface = shape ?: RoundedCornerShape(28.dp)
    val fill = if (usesGlass()) Modifier.glass(surface, dark = true)
        else Modifier.background(Color(0xff314159), surface)
    val action = if (onClick != null) Modifier.combinedClickable(
        role = Role.Button, onClick = onClick, onLongClick = onLongClick
    ) else Modifier
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(modifier.then(fill).then(action), contentAlignment = Alignment.Center, content = content)
    }
}

@Composable
internal fun PlainAction(label: String, icon: Glyph, action: () -> Unit) {
    FilledTonalIconButton(action, Modifier.size(48.dp).semantics { contentDescription = label }) {
        Symbol(icon, 22.dp, LocalContentColor.current)
    }
}

@Composable
internal fun PlainButton(title: String, primary: Boolean, action: () -> Unit) {
    if (primary) Button(action) { Text(title) } else FilledTonalButton(action) { Text(title) }
}

@Composable
internal fun PlainLevel(
    value: Float, change: (Float) -> Unit, modifier: Modifier, range: ClosedFloatingPointRange<Float>,
    finished: (() -> Unit)?
) = Slider(value, change, modifier, valueRange = range, onValueChangeFinished = finished)

@Composable
internal fun PlainTransport(label: String, enabled: Boolean, action: () -> Unit, content: @Composable () -> Unit) {
    IconButton(action, Modifier.size(52.dp).semantics { contentDescription = label }, enabled, content = content)
}

@Composable
internal fun PlainSearch(
    query: String, change: (String) -> Unit, title: String, modifier: Modifier,
    enabled: Boolean, requester: FocusRequester, submit: () -> Unit
) {
    OutlinedTextField(query, change, modifier.focusRequester(requester).semantics { contentDescription = title },
        enabled = enabled, singleLine = true, label = { Text(title) }, shape = RoundedCornerShape(22.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { submit() }),
        leadingIcon = { Symbol(Glyph.Search, 20.dp) },
        trailingIcon = { if (query.isNotEmpty()) GlassButton("Clear search", Glyph.Close) { change("") } })
}

// Leave a full line for a large accessibility title instead of clipping it
// between the two action groups or making it scroll continuously.
@Composable
internal fun HomeHeader(
    title: String, modifier: Modifier,
    navigation: (@Composable () -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}
) {
    BoxWithConstraints(modifier) {
        val stacked = maxWidth < 288.dp || LocalDensity.current.fontScale > 1.22f
        if (!stacked && usesGlass()) {
            GalleryToolbar(title, navigation, actions)
        } else {
            PlainHeader(title, navigation, actions, stacked)
        }
    }
}

@Composable
internal fun PlainHeader(
    title: String, navigation: (@Composable () -> Unit)?, actions: @Composable RowScope.() -> Unit,
    stacked: Boolean = false
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
            navigation?.invoke()
            if (stacked) Spacer(Modifier.weight(1f)) else Text(title,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
                color = Color.White, fontSize = 20.sp)
            actions()
        }
        if (stacked) Text(title, color = Color.White, fontSize = 20.sp,
            modifier = Modifier.padding(top = 4.dp).semantics { heading() })
    }
}

// Material's draggable sends DragInteraction.Cancel before invoking the same
// finish callback as a release. Clear the draft synchronously on that signal.
private class SliderInteractions(
    private val discard: () -> Unit,
    private val delegate: MutableInteractionSource = MutableInteractionSource()
) : MutableInteractionSource by delegate {
    override suspend fun emit(interaction: Interaction) {
        if (interaction is DragInteraction.Cancel) discard()
        delegate.emit(interaction)
    }

    override fun tryEmit(interaction: Interaction): Boolean {
        if (interaction is DragInteraction.Cancel) discard()
        return delegate.tryEmit(interaction)
    }
}

@Composable
internal fun PlainPlayhead(value: Float, modifier: Modifier, seek: (Float) -> Unit, preview: (Float?) -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val currentPreview by rememberUpdatedState(preview)
    val source = remember {
        SliderInteractions(discard = {
            drag = null
            currentPreview(null)
        })
    }
    Slider(drag ?: value, { preview(it); drag = it }, modifier, interactionSource = source,
        onValueChangeFinished = {
            drag?.let(seek)
            drag = null
            preview(null)
        })
}

@Composable
internal fun PlainProgress(ratio: Float) =
    LinearProgressIndicator(progress = { ratio }, modifier = Modifier.fillMaxWidth(), color = Color.White, trackColor = Frost)

@Composable
internal fun PlainPageIndex(home: Home, modifier: Modifier) {
    val count = home.layout.pageCount
    val page = home.pager.currentPage.coerceIn(0, count - 1)
    Box(modifier.widthIn(min = 68.dp).semantics {
        stateDescription = "Page ${page + 1} of $count"
        progressBarRangeInfo = ProgressBarRangeInfo(page.toFloat(), 0f..(count - 1f), count - 2)
        setProgress { value ->
            if (!value.isFinite()) false else {
                home.go(kotlin.math.round(value).toInt().coerceIn(0, count - 1), instant = true)
                true
            }
        }
    }.combinedClickable(role = Role.Button, onClick = { home.go((page + 1) % count) },
        onLongClick = { home.go((page + count - 1) % count) }),
        contentAlignment = Alignment.Center) {
        Text("${page + 1} / $count", color = Color.White)
    }
}

@Composable
internal fun <T> PlainChoiceStrip(
    items: List<Pair<T, String>>, current: T, select: (T) -> Unit, modifier: Modifier
) {
    Row(modifier.selectableGroup()) {
        items.forEach { (item, label) ->
            val active = item == current
            Surface(Modifier.weight(1f).selectable(active, role = Role.RadioButton) { select(item) },
                color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) { Text(label) }
            }
        }
    }
}

@Composable
internal fun <T> PlainChoiceMenu(
    title: String, items: List<Pair<T, String>>, current: T, select: (T) -> Unit
) {
    Column(Modifier.fillMaxWidth().selectableGroup().semantics { contentDescription = title }) {
        items.forEach { (value, name) ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .selectable(value == current, role = Role.RadioButton) { select(value) },
                verticalAlignment = Alignment.CenterVertically) {
                RadioButton(value == current, null)
                Text(name, Modifier.padding(start = 12.dp), color = Color.White)
            }
        }
    }
}
