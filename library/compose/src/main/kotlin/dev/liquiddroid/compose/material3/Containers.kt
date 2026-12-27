package dev.liquiddroid.compose.material3

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.IconButton as MaterialIconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRailDefaults
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton as MaterialTextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.isUnspecified
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.capsule.ContinuousRoundedRectangle
import dev.liquiddroid.compose.GlassBehind
import dev.liquiddroid.compose.GlassControl
import dev.liquiddroid.compose.GlassRecipe
import dev.liquiddroid.compose.OverPage

private val PanelShape = ContinuousRoundedRectangle(32.dp)

/**
 * Import-compatible with Material's BottomAppBar. The actions float in one glass capsule. A
 * [contentColor] chosen for a custom [containerColor] is dropped with it, since the glass replaces that color.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun BottomAppBar(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    tonalElevation: Dp = 0.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 8.dp),
    windowInsets: WindowInsets = BottomAppBarDefaults.windowInsets,
    content: @Composable RowScope.() -> Unit,
): Unit = GlassControl {
    Box(modifier.fillMaxWidth().windowInsetsPadding(windowInsets).padding(horizontal = 16.dp, vertical = 8.dp)) {
        GlassBehind(CircleShape, GlassRecipe.RegularMedium) {
            BarContent(containerColor, contentColor) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(contentPadding),
                    horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.CenterVertically,
                    content = content,
                )
            }
        }
    }
}

/** Import-compatible with Material's BottomAppBar with separate actions. The floating button keeps its own glass. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun BottomAppBar(
    actions: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
    floatingActionButton: (@Composable () -> Unit)? = null,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    tonalElevation: Dp = 0.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 8.dp),
    windowInsets: WindowInsets = BottomAppBarDefaults.windowInsets,
): Unit = GlassControl {
    Row(
        modifier.fillMaxWidth().windowInsetsPadding(windowInsets).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassBehind(CircleShape, GlassRecipe.RegularMedium, Modifier.weight(1f, fill = false)) {
            BarContent(containerColor, contentColor) {
                Row(Modifier.heightIn(min = 56.dp).padding(contentPadding), verticalAlignment = Alignment.CenterVertically, content = actions)
            }
        }
        floatingActionButton?.invoke()
    }
}

@Composable
private fun BarContent(containerColor: Color, contentColor: Color, content: @Composable () -> Unit) {
    val color = if (containerColor.isUnspecified && contentColor.isSpecified) contentColor else LocalContentColor.current
    CompositionLocalProvider(LocalSharedPane provides true, LocalContentColor provides color, content = content)
}

/** Import-compatible with Material's NavigationRail. Material's own rail items work inside unchanged. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun NavigationRail(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    header: (@Composable ColumnScope.() -> Unit)? = null,
    windowInsets: WindowInsets = NavigationRailDefaults.windowInsets,
    content: @Composable ColumnScope.() -> Unit,
): Unit = GlassControl {
    GlassBehind(PanelShape, GlassRecipe.RegularLarge, modifier.windowInsetsPadding(windowInsets).padding(8.dp)) {
        androidx.compose.material3.NavigationRail(
            containerColor = Color.Transparent, contentColor = contentColor, header = header,
            windowInsets = WindowInsets(0), content = content,
        )
    }
}

/** Import-compatible with Material's ModalDrawerSheet. Material's own drawer items work inside unchanged. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun ModalDrawerSheet(
    modifier: Modifier = Modifier,
    drawerShape: Shape = PanelShape,
    drawerContainerColor: Color = Color.Unspecified,
    drawerContentColor: Color = MaterialTheme.colorScheme.onSurface,
    drawerTonalElevation: Dp = 0.dp,
    windowInsets: WindowInsets = DrawerDefaults.windowInsets,
    content: @Composable ColumnScope.() -> Unit,
): Unit = GlassControl {
    // A drawer stays composed while it is closed, just outside the window.
    var showing by remember { mutableStateOf(false) }
    androidx.compose.material3.ModalDrawerSheet(
        modifier = modifier.onGloballyPositioned { showing = !it.boundsInWindow().isEmpty }, drawerShape = RectangleShape, drawerContainerColor = Color.Transparent,
        drawerContentColor = drawerContentColor, drawerTonalElevation = 0.dp, windowInsets = windowInsets,
    ) {
        OverPage(showing) {
            GlassBehind(PanelShape, GlassRecipe.RegularLarge, Modifier.padding(8.dp)) {
                Column(Modifier.fillMaxWidth().fillMaxHeight().padding(vertical = 12.dp), content = content)
            }
        }
    }
}

/** Import-compatible with Material's SnackbarHost. Its message appears in glass. */
@Composable
public fun SnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    snackbar: @Composable (SnackbarData) -> Unit = { Snackbar(it) },
) {
    androidx.compose.material3.SnackbarHost(hostState, modifier, snackbar)
}

/**
 * Import-compatible with Material's Snackbar for a [SnackbarData]. Drawn here because Material's own
 * always casts a shadow, which shows through glass. The tint keeps a message readable over text.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun Snackbar(
    snackbarData: SnackbarData,
    modifier: Modifier = Modifier,
    actionOnNewLine: Boolean = false,
    shape: Shape = PanelShape,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    actionColor: Color = Color.Unspecified,
    actionContentColor: Color = Color.Unspecified,
    dismissActionContentColor: Color = Color.Unspecified,
): Unit = GlassControl {
    val visuals = snackbarData.visuals
    val action = visuals.actionLabel
    val message: @Composable (Modifier) -> Unit = {
        Text(visuals.message, it, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
    }
    val buttons: @Composable () -> Unit = {
        if (action != null) MaterialTextButton(onClick = snackbarData::performAction) { Text(action) }
        if (visuals.withDismissAction) {
            val close = stringResource(android.R.string.cancel)
            MaterialIconButton(onClick = snackbarData::dismiss, Modifier.semantics { contentDescription = close }) {
                Text("\u2715", Modifier.clearAndSetSemantics {}, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    val tint = Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = .6f), PanelShape)
    GlassBehind(PanelShape, GlassRecipe.RegularLarge, modifier.padding(horizontal = 16.dp, vertical = 12.dp).widthIn(max = 600.dp)) {
        if (actionOnNewLine) Column(tint.fillMaxWidth().padding(start = 20.dp, top = 14.dp, end = 8.dp, bottom = 4.dp)) {
            message(Modifier)
            Row(Modifier.align(Alignment.End)) { buttons() }
        } else Row(
            tint.fillMaxWidth().heightIn(min = 56.dp).padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            message(Modifier.weight(1f).padding(vertical = 12.dp))
            buttons()
        }
    }
}
