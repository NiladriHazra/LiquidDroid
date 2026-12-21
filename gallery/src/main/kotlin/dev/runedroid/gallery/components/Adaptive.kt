package dev.runedroid.gallery.components

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.runedroid.compose.GlassRecipe
import dev.runedroid.compose.LiquidPane
import io.github.neoruaa.glasmio.core.IosPageHorizontalPadding
import io.github.neoruaa.glasmio.glass.render.LocalGlassAdaptiveLuminanceRange
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.core.swipeBackExcluded
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import kotlin.math.roundToInt

@Composable
internal fun AdaptiveExample(
    top: Dp, bottom: Dp, horizontal: MutableFloatState, vertical: MutableFloatState,
    wallpaper: @Composable (Boolean) -> Unit,
) {
    var x by horizontal
    var y by vertical
    val appearance = LocalGlassAppearance.current.copy(adaptiveColorScheme = true)
    CompositionLocalProvider(
        LocalGlassAppearance provides appearance,
        LocalGlassAdaptiveLuminanceRange provides (0.2f..0.5f),
    ) {
        GlasmioBackdropHost(
            sampledContentClipped = true, modifier = Modifier.fillMaxSize(),
            sampledContent = {
                // Both sources cover the window. Clip at the same physical row
                // so crossing the seam never changes the image's crop.
                for (dark in listOf(false, true)) {
                    Box(Modifier.fillMaxSize().drawWithContent {
                        val seam = (size.height * .5f).roundToInt().toFloat()
                        val start = if (dark) seam else 0f
                        val end = if (dark) size.height else seam
                        clipRect(top = start, bottom = end) { this@drawWithContent.drawContent() }
                    }) { wallpaper(dark) }
                }
            },
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(start = IosPageHorizontalPadding, end = IosPageHorizontalPadding,
                    top = top, bottom = bottom + 20.dp)) {
                val w = minOf(180.dp, maxWidth)
                val h = minOf(132.dp, maxHeight)
                val density = LocalDensity.current
                val width = with(density) { (maxWidth - w).toPx() }
                val height = with(density) { (maxHeight - h).toPx() }
                val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
                LiquidPane(
                    modifier = Modifier.offset { IntOffset((width * x).roundToInt(), (height * y).roundToInt()) }
                        .size(w, h).swipeBackExcluded()
                        .semantics {
                            contentDescription = "Adaptive glass surface"
                            customActions = listOf(
                                CustomAccessibilityAction("Move to top") { y = 0f; true },
                                CustomAccessibilityAction("Move to bottom") { y = 1f; true },
                                CustomAccessibilityAction("Center") { x = .5f; y = .5f; true },
                            )
                        }
                        .pointerInput(width, height, direction) {
                            detectDragGestures { input, change ->
                                input.consume()
                                if (width > 0f) x = (x + direction * change.x / width).coerceIn(0f, 1f)
                                if (height > 0f) y = (y + change.y / height).coerceIn(0f, 1f)
                            }
                        },
                    recipe = GlassRecipe.RegularMedium,
                ) {}
            }
        }
    }
}
