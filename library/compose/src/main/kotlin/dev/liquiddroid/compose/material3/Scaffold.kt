package dev.liquiddroid.compose.material3

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.FabPosition
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.liquiddroid.compose.GlassControl
import dev.liquiddroid.compose.LocalInPage
import dev.liquiddroid.compose.LocalPageCapture
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider as GlassBackdropProvider
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.progressiveBlurBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCombinedBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition

/** True inside a bar whose page scrolls beneath it, where a solid bar color would hide the glass. */
internal val LocalOverContent = staticCompositionLocalOf { false }

/**
 * Import-compatible with Material's Scaffold. Bars and floating buttons sample the live body, and
 * the body fades into a soft blur under each bar. Pass the content padding to a lazy list's
 * contentPadding to let rows scroll beneath the glass.
 */
@Composable
public fun Scaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    floatingActionButtonPosition: FabPosition = FabPosition.End,
    containerColor: Color = MaterialTheme.colorScheme.background,
    contentColor: Color = contentColorFor(containerColor),
    contentWindowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
    content: @Composable (PaddingValues) -> Unit,
): Unit = GlassControl {
    val sampled = LocalGlassAppearance.current.usesBackdrop
    val body = if (sampled) rememberLayerBackdrop() else null
    val shared = LocalPageCapture.current
    val nested = LocalOverContent.current || LocalInPage.current
    val self = remember { Any() }
    if (shared != null && sampled && !nested) DisposableEffect(shared) {
        shared.claim(self)
        onDispose { shared.leave(self) }
    }
    val recording = shared?.takeIf { it.records(self) }?.backdrop
    val behindBars = if (body == null) null else {
        val fill = rememberCanvasBackdrop(containerColor)
        if (containerColor.alpha == 1f) rememberCombinedBackdrop(fill, body)
        else rememberCombinedBackdrop(LocalGlassBackdrop.current, fill, body)
    }

    CompositionLocalProvider(LocalInPage provides true) {
        androidx.compose.material3.Scaffold(
            modifier = modifier
                .then(
                    if (recording == null) Modifier
                    else Modifier.layerBackdrop(recording, reuseContent = true).trackBackdropPosition(recording),
                ),
            topBar = { EdgeBar(behindBars, bottomEdge = false, topBar) },
            bottomBar = { EdgeBar(behindBars, bottomEdge = true, bottomBar) },
            snackbarHost = { OverBody(behindBars, snackbarHost) },
            floatingActionButton = { OverBody(behindBars, floatingActionButton) },
            floatingActionButtonPosition = floatingActionButtonPosition,
            containerColor = containerColor,
            contentColor = contentColor,
            contentWindowInsets = contentWindowInsets,
        ) { padding ->
            val record = if (body != null) Modifier.layerBackdrop(body, reuseContent = true).trackBackdropPosition(body)
                else Modifier
            Box(Modifier.fillMaxSize().then(record)) { content(padding) }
        }
    }
}

@Composable
private fun EdgeBar(behind: Backdrop?, bottomEdge: Boolean, bar: @Composable () -> Unit) {
    Box {
        if (behind != null) Box(
            Modifier.matchParentSize()
                .progressiveBlurBackdrop(behind, active = true, alpha = { 1f }, bottomEdge = bottomEdge),
        )
        OverBody(behind, bar)
    }
}

@Composable
private fun OverBody(behind: Backdrop?, content: @Composable () -> Unit) {
    // Changing transparency must not replace a bar's composition, focus or ongoing gesture.
    // Restore the inherited surface and bar colors while the body is no longer recorded.
    CompositionLocalProvider(LocalOverContent provides (behind != null || LocalOverContent.current)) {
        GlassBackdropProvider(behind ?: LocalGlassBackdrop.current, content)
    }
}
