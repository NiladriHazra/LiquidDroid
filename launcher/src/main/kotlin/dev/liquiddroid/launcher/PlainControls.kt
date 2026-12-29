package dev.liquiddroid.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
    Box(modifier.then(fill).then(action), contentAlignment = Alignment.Center, content = content)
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
