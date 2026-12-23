package dev.liquiddroid.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.IosTypography

internal const val PickerGutter = 5
internal const val PickerRowInset = 3

@Composable
internal fun wheelNumberStyle(): TextStyle = IosTypography.title3.copy(
    fontSize = 23.sp, lineHeight = 27.sp, fontWeight = FontWeight.Normal,
    letterSpacing = 0.sp, fontFeatureSettings = "'tnum' 1",
)

/**
 * Give the projection all nine rows to draw, then clip to the visible cylinder.
 * Only the rendering bounds change. The engine retains scrolling, keyboard,
 * accessibility, snapping and detents for each column.
 */
@Composable
internal fun PickerWheelFrame(
    components: List<GlassWheelColumn>,
    onSelect: (Int, Int) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable (Int, String) -> Unit,
) {
    val pitch = with(LocalDensity.current) { maxOf(32.dp, 27.sp.toDp() + 5.dp) }
    Box(modifier.width(320.dp).height(pitch * 6.75f).clipToBounds(), contentAlignment = Alignment.Center) {
        LiquidWheelPicker(
            components = components, onSelectedRowChange = onSelect,
            modifier = Modifier.fillMaxWidth().requiredHeight(pitch * 9).capsuleHighlight(pitch),
            enabled = enabled, rowHeight = pitch, visibleRowCount = 9,
        ) { column, _, label -> content(column, label) }
        overlay()
    }
}

// Keep the original selection fill. Mask just its four corners once per layout.
private fun Modifier.capsuleHighlight(pitch: Dp): Modifier = drawWithCache {
    val side = 9.dp.roundToPx().toFloat()
    val band = (pitch + 2.dp).roundToPx().toFloat()
    val top = (size.height - band) / 2
    val bottom = top + band
    val mask = Path().apply {
        addRect(Rect(0f, 0f, size.width, top))
        addRect(Rect(0f, bottom, size.width, size.height))
        addRoundRect(RoundRect(Rect(side, top, (size.width - side).coerceAtLeast(side), bottom), CornerRadius(band / 2)))
    }
    onDrawWithContent { clipPath(mask) { this@onDrawWithContent.drawContent() } }
}
