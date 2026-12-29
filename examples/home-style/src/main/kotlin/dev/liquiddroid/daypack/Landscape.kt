package dev.liquiddroid.daypack

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

/** Both modes share the original lake. Only the trip choices drive the reflections. */
@Composable
internal fun Landscape(dusk: Boolean, rain: Boolean) {
    val evening = animateFloatAsState(if (dusk) 1f else 0f, tween(380), label = "Sunset")
    val shower = animateFloatAsState(if (rain) 1f else 0f, tween(240), label = "Rain")
    Box(Modifier.fillMaxSize().drawWithCache {
        val w = size.width
        val h = size.height
        fun sky(top: Long, middle: Long, bottom: Long) =
            Brush.verticalGradient(listOf(Color(top), Color(middle), Color(bottom)))
        val day = sky(0xFF9ACAD0, 0xFFEBE6B8, 0xFFFFE7BD)
        val night = sky(0xFF40486F, 0xFFF7A28A, 0xFFFFDC9F)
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
            listOf(Color(0xFF9EDDC7), Color(0xFF367B71)), startY = .64f * h, endY = h,
        )
        val twilight = Brush.verticalGradient(
            listOf(Color(0xFFFFB387), Color(0xFF995D7D), Color(0xFF393A68)),
            startY = .64f * h, endY = h,
        )
        val horizon = Offset(0f, h * .64f)
        val surface = Size(w, h * .36f)
        val ripple = Stroke(1.dp.toPx())
        val light = Color(0xFFFFF2CB)
        val rayWidth = 1.5.dp.toPx()
        onDrawBehind {
            // Read the clock only during these finite transitions. No idle shimmer.
            val t = evening.value
            val wet = shower.value
            drawRect(day)
            if (t > 0f) drawRect(night, alpha = t)
            drawCircle(light, h * .15f, Offset(.7f * w, (.28f + .105f * t) * h))
            drawPath(peaks, lerp(Color(0xFF729B92), Color(0xFF8A7384), t))
            drawPath(near, lerp(Color(0xFF43766A), Color(0xFF504F6A), t))
            drawRect(lake, horizon, surface)
            if (t > 0f) drawRect(twilight, horizon, surface, alpha = t)
            // Carry the changing color into the actual area sampled by the button.
            repeat(9) { i ->
                val y = h * (.658f + i * .035f)
                val x = w * (.70f + (i * 13 % 7 - 3) * .011f)
                val half = w * (.024f + i * .009f)
                drawLine(light, Offset(x - half, y), Offset(x + half, y),
                    rayWidth, StrokeCap.Round, alpha = (.66f - i * .06f) * (1f - wet * .65f))
            }
            drawPath(shore, lerp(Color(0xFF1A5146), Color(0xFF27354A), t))
            if (wet > 0f) {
                drawRect(Color(0xFF344B6B), alpha = wet * .23f)
                repeat(13) { i ->
                    val radius = w * (.014f + i % 4 * .006f)
                    val x = w * (.43f + (i * 37 % 53) * .01f)
                    val y = h * (.68f + (i * 11 % 21) * .01f)
                    drawOval(Color.White, Offset(x - radius, y), Size(radius * 2, radius * .35f),
                        alpha = wet * .52f, style = ripple)
                }
            }
        }
    })
}
