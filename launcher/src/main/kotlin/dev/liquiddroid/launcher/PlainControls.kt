package dev.liquiddroid.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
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
