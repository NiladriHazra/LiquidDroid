package dev.liquiddroid.launcher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
internal fun AppIcon(
    app: App, size: Dp, cache: IconCache, style: Preferences = LocalStyle.current,
    preview: Boolean = false, inDock: Boolean = false
) {
    val treatment = style.styling.icon(app.installation, style.finish)
    val native = treatment == IconTreatment.Android
    val art = key(app.installation, app.id, native) {
        produceState(cache[app, native], app.info, cache) { value = cache.load(app, native) }
    }.value
    val clear = treatment == IconTreatment.Clear
    val shape = RoundedCornerShape(25)
    val surface = when (treatment) {
        IconTreatment.Android -> Modifier
        IconTreatment.Clear -> Modifier.crystal(.25f, if (inDock) .36f else .04f, preview, icon = true)
        IconTreatment.Original -> Modifier.shadow(2.dp, shape).clip(shape)
    }
    Box(Modifier.size(size).then(surface), Alignment.Center) {
        if (art == null) {
            Text(app.name.take(1), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Medium)
        } else if (clear) {
            Box(Modifier.fillMaxSize().clip(shape)) { GlyphLayer(art) }
        } else {
            Canvas(Modifier.fillMaxSize()) {
                val side = this.size.width.roundToInt()
                drawImage(art.full, dstSize = IntSize(side, side), filterQuality = FilterQuality.Medium)
            }
        }
    }
}

@Composable
private fun GlyphLayer(art: Artwork) {
    val light = LocalLight.current
    val symbol = art.symbol ?: art.full
    // Preserve interior detail in adaptive foregrounds without a dedicated monochrome resource.
    val shade = remember(art) {
        if (art.monochrome) ColorFilter.tint(Color.White)
        else ColorFilter.colorMatrix(ColorMatrix().apply {
            setToSaturation(0f)
            for (row in 0..2) {
                for (col in 0..2) this[row, col] = this[row, col] * .59f
                this[row, 4] = 104f
            }
        })
    }
    val shadow = remember { ColorFilter.tint(Color(0xFF092340)) }
    val highlight = remember { ColorFilter.tint(Color.White) }
    val shine = remember { Brush.verticalGradient(
        0f to Color.White.copy(.98f), .25f to Color.White.copy(.98f),
        .66f to Color.White.copy(.62f), 1f to Color.White.copy(.86f)
    ) }
    Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val side = size.width.roundToInt()
        val target = IntSize(side, side)
        val tilt = light.tilt
        val step = .82.dp.toPx()
        translate(tilt.x * step, step * (1.6f + tilt.y)) {
            drawImage(symbol, dstSize = target, colorFilter = shadow, alpha = .22f)
        }
        if (art.symbol != null) {
            translate(-step * (.32f - tilt.x), -step) {
                drawImage(symbol, dstSize = target, colorFilter = highlight, alpha = .75f)
            }
        }
        drawImage(symbol, dstSize = target, colorFilter = shade, filterQuality = FilterQuality.Medium)
        // The mask also modulates the composited shadow, never the wallpaper under the icon.
        drawRect(shine, blendMode = BlendMode.DstIn)
    }
}
