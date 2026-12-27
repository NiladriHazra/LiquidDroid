package dev.liquiddroid.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.MultiContentMeasurePolicy
import androidx.compose.ui.unit.Constraints
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider as GlassBackdropProvider
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop

/**
 * Draws a pane exactly behind [content]. The content alone decides the size, including intrinsic
 * sizes, so this fits inside menus and bars that query them. Empty content draws no glass.
 */
@Composable
internal fun GlassBehind(
    shape: Shape,
    recipe: GlassRecipe,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(
        contents = listOf(
            { LiquidPane(recipe = recipe, shape = shape) {} },
            { Box(propagateMinConstraints = true) { content() } },
        ),
        modifier = modifier,
        measurePolicy = ContentSizedGlass,
    )
}

private object ContentSizedGlass : MultiContentMeasurePolicy {
    override fun MeasureScope.measure(
        measurables: List<List<Measurable>>,
        constraints: Constraints,
    ): MeasureResult {
        val content = measurables[1].first().measure(constraints)
        val glass = if (content.width == 0 || content.height == 0) null
        else measurables[0].first().measure(Constraints.fixed(content.width, content.height))
        return layout(content.width, content.height) {
            glass?.place(0, 0)
            content.place(0, 0)
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<List<IntrinsicMeasurable>>, height: Int): Int =
        measurables[1].first().minIntrinsicWidth(height)

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<List<IntrinsicMeasurable>>, height: Int): Int =
        measurables[1].first().maxIntrinsicWidth(height)

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<List<IntrinsicMeasurable>>, width: Int): Int =
        measurables[1].first().minIntrinsicHeight(width)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<List<IntrinsicMeasurable>>, width: Int): Int =
        measurables[1].first().maxIntrinsicHeight(width)
}

/**
 * The page on screen, for a sheet, dialog or menu that opens above it, wherever the app composes
 * that window. The [owner] records itself only while a window asks, so scrolling a page with
 * nothing open pays nothing for it. During a screen change the arriving page becomes the owner, and
 * when it leaves, the latest page still on screen takes over again.
 */
@Stable
internal class PageCapture(val backdrop: LayerBackdrop) {
    private var users by mutableIntStateOf(0)

    private val pages = mutableStateListOf<Any>()

    val owner: Any? get() = pages.lastOrNull()

    fun records(page: Any): Boolean = users > 0 && owner === page

    fun claim(page: Any) { pages += page }

    fun leave(page: Any) { pages -= page }

    fun acquire() { users++ }

    fun release() { users-- }
}

internal val LocalPageCapture = staticCompositionLocalOf<PageCapture?> { null }

/** Only the outermost page of a screen is recorded. Layouts nested in it or in a window above it are not. */
internal val LocalInPage = staticCompositionLocalOf { false }

/**
 * Lets [content] sample the page beneath it, or the inherited source while no page is on screen.
 * Pass [active] false while the content is out of sight, so the page stops recording for it.
 */
@Composable
internal fun OverPage(active: Boolean = true, content: @Composable () -> Unit) {
    val page = LocalPageCapture.current
    if (page != null && active) DisposableEffect(page) {
        page.acquire()
        onDispose { page.release() }
    }
    GlassBackdropProvider(if (page?.owner == null) LocalGlassBackdrop.current else page.backdrop) {
        CompositionLocalProvider(LocalInPage provides true, content = content)
    }
}
