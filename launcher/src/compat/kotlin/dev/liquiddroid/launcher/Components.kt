package dev.liquiddroid.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal const val PortableLenses = true

// API 29–30 cannot load LiquidDroid Compose. Keep a small standard Android path.
@Composable
internal fun LauncherContainer(
    modifier: Modifier,
    wallpaper: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit
) = Box(modifier) { wallpaper(); content() }

@Composable
internal fun SettingsColumn(
    modifier: Modifier, horizontalAlignment: Alignment.Horizontal, content: @Composable ColumnScope.() -> Unit
) {
    Box(Modifier.fillMaxSize().background(Slate)) {
        Column(modifier, horizontalAlignment = horizontalAlignment, content = content)
    }
}

@Composable
internal fun PreviewBackdrop(modifier: Modifier, content: @Composable BoxScope.() -> Unit) =
    Box(modifier.wallpaperPreview(), contentAlignment = androidx.compose.ui.Alignment.Center, content = content)

@Composable
internal fun HomePane(
    modifier: Modifier, shape: Shape? = null, clear: Boolean = false,
    onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) = PlainPane(modifier, shape, onClick, onLongClick, content)

@Composable
internal fun GlassButton(label: String, icon: Glyph, action: () -> Unit) = PlainAction(label, icon, action)

@Composable
internal fun Pill(title: String, primary: Boolean = false, action: () -> Unit) = PlainButton(title, primary, action)

@Composable
internal fun HomeSwitch(value: Boolean, change: (Boolean) -> Unit) = Switch(value, onCheckedChange = null)

@Composable
internal fun <T> ChoiceStrip(
    items: List<Pair<T, String>>, current: T, select: (T) -> Unit, modifier: Modifier
) {
    Row(modifier) {
        items.forEach { (item, label) ->
            val active = item == current
            Surface(Modifier.weight(1f).selectable(active, role = Role.RadioButton) { select(item) },
                color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = androidx.compose.ui.Alignment.Center) { Text(label) }
            }
        }
    }
}

@Composable
internal fun HomeLevel(
    value: Float, change: (Float) -> Unit, modifier: Modifier, range: ClosedFloatingPointRange<Float>,
    volume: Boolean = false, finished: (() -> Unit)? = null
) = PlainLevel(value, change, modifier, range, finished)

@Composable
internal fun RowScope.PrimaryTransport(
    label: String, enabled: Boolean, pause: Boolean, compact: Boolean, action: () -> Unit
) = TransportButton(label, enabled, pause = pause, action = action)

@Composable
internal fun TransportButton(label: String, enabled: Boolean, skip: Int = 0, pause: Boolean = false, action: () -> Unit) {
    PlainTransport(label, enabled, action) {
        Text(when { skip < 0 -> "⏮"; skip > 0 -> "⏭"; pause -> "Ⅱ"; else -> "▶" })
    }
}

@Composable
internal fun Playhead(value: Float, modifier: Modifier, seek: (Float) -> Unit, scrubbing: (Boolean) -> Unit) =
    PlainPlayhead(value, modifier, seek, scrubbing)

@Composable
internal fun PlaybackProgress(ratio: Float, quiet: Boolean) = PlainProgress(ratio)

@Composable
internal fun Symbol(icon: Glyph, size: Dp = 24.dp, color: Color = Color.White) = VectorGlyph(icon, size, color)

internal fun iconShape(size: Dp): Shape = androidx.compose.foundation.shape.RoundedCornerShape(size * .245f)

@Composable
internal fun IconPane(
    modifier: Modifier, shape: Shape, inDock: Boolean, preview: Boolean,
    content: @Composable BoxScope.() -> Unit
) = Box(modifier.crystal(.245f, if (inDock) .38f else .1f, preview, icon = true),
    contentAlignment = androidx.compose.ui.Alignment.Center, content = content)

@Composable
internal fun CatalogProgress() = CircularProgressIndicator()

@Composable
internal fun <T> ChoiceMenu(
    title: String, items: List<Pair<T, String>>, current: T, select: (T) -> Unit
) {
    Column(Modifier.fillMaxWidth().semantics { contentDescription = title }) {
        items.forEach { (value, name) ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .selectable(value == current, role = Role.RadioButton) { select(value) },
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                RadioButton(value == current, null)
                Text(name, Modifier.padding(start = 12.dp), color = Color.White)
            }
        }
    }
}
