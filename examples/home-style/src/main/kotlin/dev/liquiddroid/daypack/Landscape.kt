package dev.liquiddroid.daypack

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path

/** Same artwork in both modes. Glass controls sample the scene beneath them. */
@Composable
internal fun Landscape(dusk: Boolean) {
    Box(Modifier.fillMaxSize().drawWithCache {
        val w = size.width
        val h = size.height
        val sky = Brush.verticalGradient(
            if (dusk) listOf(Color(0xFF40486F), Color(0xFFF7A28A), Color(0xFFFFDC9F))
            else listOf(Color(0xFF9ACAD0), Color(0xFFEBE6B8), Color(0xFFFFE7BD)),
        )
        fun ridge(vararg heights: Float) = Path().apply {
            moveTo(0f, h)
            heights.forEachIndexed { i, height -> lineTo(w * i / heights.lastIndex, h * height) }
            lineTo(w, h)
            close()
        }
        val peaks = ridge(.45f, .32f, .48f, .22f, .39f, .56f, .44f, .52f, .34f, .42f)
        val near = ridge(.31f, .48f, .52f, .68f, .56f, .61f, .48f, .44f)
        val shore = ridge(.52f, .62f, .79f, .86f, .93f, .98f, .99f)
        val lake = Brush.verticalGradient(
            listOf(Color(0xFF8EC8AC), Color(0xFF367B71)), startY = .64f * h, endY = h,
        )
        onDrawBehind {
            drawRect(sky)
            drawCircle(Color(0xFFFFF2CB), h * .15f, Offset(.7f * w, .33f * h))
            drawPath(peaks, if (dusk) Color(0xFF8A7384) else Color(0xFF729B92))
            drawPath(near, if (dusk) Color(0xFF504F6A) else Color(0xFF43766A))
            drawRect(lake, topLeft = Offset(0f, h * .64f))
            drawPath(shore, if (dusk) Color(0xFF27354A) else Color(0xFF1A5146))
        }
    })
}
