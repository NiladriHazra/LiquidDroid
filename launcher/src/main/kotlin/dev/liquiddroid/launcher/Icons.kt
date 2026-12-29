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

internal data class AppLaunch(val id: String, val x: Float, val y: Float, val returning: Boolean = false)
internal data class LaunchLift(val id: String, val progress: State<Float>)
internal val LocalLaunch = compositionLocalOf<LaunchLift?> { null }

@Composable
internal fun AppIcon(
    app: App, size: Dp, cache: IconCache, style: Preferences = LocalStyle.current,
    preview: Boolean = false, inDock: Boolean = false
) {
    val treatment = style.styling.icon(app.installation, style.finish)
    val native = treatment == IconTreatment.Android
    val color = treatment == IconTreatment.ColorGlass
    // A package change can replace art without changing the activity id.
    // Recheck the cache when Android refreshes LauncherActivityInfo.
    val pack = LocalIconPack.current?.takeIf { !native && it.maps(app.id) }
    val art = key(app.info, app.installation, native, color, cache, pack) {
        cache[app, native, color, pack] ?: produceState<Artwork?>(null) {
            value = cache.load(app, native, color, pack)
        }.value
    }
    val glass = !native && treatment != IconTreatment.Original
    val shape = RoundedCornerShape(26)
    val surface = when (treatment) {
        IconTreatment.Android -> Modifier
        IconTreatment.Clear, IconTreatment.ColorGlass, IconTreatment.Tinted ->
            Modifier.crystal(.265f, if (inDock) .38f else .10f, preview, icon = true)
        IconTreatment.Original -> Modifier.shadow(2.dp, shape).clip(shape)
    }
    val opening = LocalLaunch.current
    val lift = if (opening?.id == app.id && !preview && !native && !style.quiet) Modifier.graphicsLayer {
        scaleX = 1f + opening.progress.value * .19f
        scaleY = scaleX
    } else Modifier
    Box(Modifier.size(size).then(lift).then(surface), Alignment.Center) {
        if (art == null) {
            Text(app.name.take(1), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Medium)
        } else if (glass) {
            Box(Modifier.fillMaxSize().clip(shape)) { GlyphLayer(art, treatment, Color(style.theme.accent)) }
        } else {
            Canvas(Modifier.fillMaxSize()) {
                val side = this.size.width.roundToInt()
                drawImage(art.full, dstSize = IntSize(side, side), filterQuality = FilterQuality.Medium)
            }
        }
    }
}

@Composable
private fun GlyphLayer(art: Artwork, treatment: IconTreatment, accent: Color) {
    val light = LocalLight.current
    val color = treatment == IconTreatment.ColorGlass
    val tinted = treatment == IconTreatment.Tinted
    val symbol = art.symbol ?: art.full
    // Preserve interior detail in adaptive foregrounds without a dedicated monochrome resource.
    val shade = remember(art, treatment, accent) {
        if (color) null
        else if (art.monochrome) ColorFilter.tint(if (tinted) accent else Color.White)
        else ColorFilter.colorMatrix(ColorMatrix().apply {
            setToSaturation(0f)
            for (row in 0..2) {
                for (col in 0..2) this[row, col] = this[row, col] * .59f
                val hue = if (!tinted) 1f else when (row) {
                    0 -> accent.red
                    1 -> accent.green
                    else -> accent.blue
                }
                this[row, 4] = 104f * hue
                if (tinted) for (col in 0..2) this[row, col] = this[row, col] * hue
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
        // Non-adaptive icons may already be opaque squares. Leave clear
        // material around their edges instead of obscuring the whole lens.
        val opaqueTile = art.symbol == null
        val side = (size.width * if (opaqueTile) .72f else 1f).roundToInt()
        val target = IntSize(side, side)
        val tilt = light.tilt
        val step = .82.dp.toPx()
        val inset = (size.width - side) / 2f
        translate(inset, inset) {
            translate(tilt.x * step, step * (1.6f + tilt.y)) {
                drawImage(symbol, dstSize = target, colorFilter = shadow, alpha = .28f)
            }
            if (!opaqueTile) {
                translate(-step * (.32f - tilt.x), -step) {
                    drawImage(symbol, dstSize = target, colorFilter = highlight, alpha = if (color) .3f else .75f)
                }
            }
            drawImage(symbol, dstSize = target, colorFilter = shade, filterQuality = FilterQuality.Medium)
        }
        // The mask also modulates the composited shadow, never the wallpaper under the icon.
        drawRect(shine, blendMode = BlendMode.DstIn)
    }
}
