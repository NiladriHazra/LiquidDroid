package dev.runedroid.gallery

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.LiquidButton
import dev.liquiddroid.compose.LiquidGlassHost
import dev.liquiddroid.compose.LiquidGlassTheme
import dev.runedroid.gallery.components.Example
import dev.liquiddroid.liquid.GalleryPicker
import dev.liquiddroid.liquid.LiquidView
import dev.liquiddroid.liquid.LiquidDroid
import dev.liquiddroid.liquid.galleryScene
import io.github.neoruaa.glasmio.core.LocalGlassColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One window owns both renderers. The outgoing page stays above the SurfaceView until
 * Rune presents. Keep the Compose tree alive to preserve navigation and scroll state.
 */
@Composable
internal fun GalleryRoot(
    entry: Example?, initialPage: String?, preferences: GalleryPreferences,
    finish: () -> Unit, onPresented: () -> Unit,
) {
    val showFps by remember(preferences) { derivedStateOf { preferences.current.showFps } }
    val window = LocalActivity.current?.window
    val focus = LocalFocusManager.current
    var active by rememberSaveable { mutableStateOf(entry) }
    var closing by remember { mutableStateOf(false) }
    var presented by remember { mutableStateOf(false) }
    var hidden by remember { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf<GalleryPicker?>(null) }
    val cover = remember { Animatable(1f) }
    val visible = active
    val direct = entry != null
    val open: (Example) -> Unit = { example ->
        if (active == null && !closing) {
            focus.clearFocus(force = true)
            active = example
        }
    }
    val close: () -> Unit = {
        when {
            picker != null -> picker = null
            direct -> finish()
            else -> closing = true
        }
    }
    if (showFps && window != null) {
        FrameRateOverlay(window, rune = visible != null && presented && picker == null)
    }
    LaunchedEffect(presented, closing) {
        if (closing) {
            hidden = false
            cover.animateTo(1f, tween(180))
            active = null
            presented = false
            closing = false
        } else if (presented && !direct) {
            // Wait until the SurfaceView's buffer and the window's hole are both committed.
            withFrameNanos { }
            withFrameNanos { }
            cover.animateTo(0f, tween(185))
            hidden = true
        }
    }
    // Vote for high refresh only as Compose draws. No idle animation or forced display mode.
    Box(Modifier.fillMaxSize().preferredFrameRate(FrameRateCategory.High)) {
        if (!direct) {
            val host = if (visible == null) Modifier else Modifier
                .zIndex(1f)
                .clearAndSetSemantics { }
                .layout { measurable, constraints ->
                    val child = measurable.measure(constraints)
                    layout(child.width, child.height) {
                        if (!hidden) child.place(0, 0)
                    }
                }
                .graphicsLayer { alpha = cover.value }
            Box(Modifier.fillMaxSize().then(host)) {
                Showcase(initialPage, preferences, onPresented, open)
            }
        }
        if (visible != null) {
            // Register first so Rune gets first refusal for its own sheet and detail stack.
            BackHandler(onBack = close)
            NativeExample(
                visible, preferences.current,
                onPresented = {
                    presented = true
                    if (direct) onPresented()
                },
                onPicker = { if (picker == null && !closing) picker = it },
                close = close,
            )
            HostedPickers(picker, preferences.current.glass, onClose = { picker = null })
            if (!direct && (closing || !hidden)) {
                // Absorb a second tap while the new surface is still being attached.
                Box(Modifier.fillMaxSize().zIndex(2f).pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent().changes.forEach { it.consume() }
                    }
                })
            }
        }
    }
}

@Composable
private fun NativeExample(
    example: Example, options: GalleryOptions, onPresented: () -> Unit,
    onPicker: (GalleryPicker) -> Unit, close: () -> Unit,
) {
    var failed by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    val notify by rememberUpdatedState(onPresented)
    val dismiss by rememberUpdatedState(close)
    val request by rememberUpdatedState(onPicker)
    LaunchedEffect(Unit) {
        try {
            withContext(Dispatchers.IO) { LiquidView.preloadRenderer() }
            loaded = true
        } catch (_: UnsatisfiedLinkError) {
            failed = true
            notify()
        }
    }
    val glass = options.glass
    val error: (String) -> Unit = { failed = true; notify() }
    LiquidGlassTheme(glass) {
        when {
            failed -> {
                val colors = LocalGlassColors.current
                LiquidGlassHost(colors.groupedBackground, Modifier.fillMaxSize()) {
                    Column(
                        Modifier.align(Alignment.Center).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(stringResource(R.string.renderer_error), color = colors.content)
                        LiquidButton("Back", close)
                    }
                }
            }
            !loaded -> Unit
            example == Example.Mixer -> Mixer(onPresented, error, glass.appearance, glass.reducedTransparency)
            else -> {
                val scene = remember(example, glass) {
                    galleryScene(
                        requireNotNull(example.demo), glass.appearance, glass.reducedTransparency,
                        onPicker = { request(it) },
                    ) { dismiss() }
                }
                LiquidDroid(scene, Modifier.fillMaxSize(), onPresented, error)
            }
        }
    }
}
