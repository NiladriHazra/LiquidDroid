package dev.liquiddroid.launcher

import androidx.compose.foundation.Canvas
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.layout.*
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
internal fun WarmIcons(home: Home, apps: Map<String, App>, hidden: Boolean) {
    val owner = LocalLifecycleOwner.current
    val pack = LocalIconPack.current.artwork
    val style = home.style
    val layout = home.layout
    LaunchedEffect(owner, apps, layout, style.styling, style.finish, style.minimal, pack, hidden) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow {
                val page = home.pager.settledPage
                when {
                    home.pager.isScrollInProgress || home.controlsVisible || home.menu != null -> null
                    hidden -> page.takeIf { it != home.library }
                    home.settings || home.editing || style.minimal -> null
                    else -> page
                }
            }.collectLatest { page ->
                if (page == null) return@collectLatest
                delay(100)
                // While the desktop is detached, warm only the icons it will
                // reveal. Rapid changes cancel stale work before decoding.
                val ids = if (hidden) layout.pageIcons(page, !style.minimal || !style.styling.full || home.editing)
                    else layout.neighborIcons(page)
                for (id in ids) {
                    val app = apps[id] ?: continue
                    val treatment = style.styling.icon(app.installation, style.finish)
                    val native = treatment == IconTreatment.Android
                    val color = treatment == IconTreatment.ColorGlass
                    val source = pack?.takeIf { !native && it.maps(id) }
                    val cache = home.host.icons
                    if (cache[app, native, color, source] == null) cache.load(app, native, color, source)
                }
            }
        }
    }
}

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
    val pack = LocalIconPack.current.artwork?.takeIf { !native && it.maps(app.id) }
    // Pin the result while this cell is composed, even if paging evicts its
    // cache entry. An initial is a last resort for a broken Android drawable.
    val result = key(app.info, app.installation, native, color, cache, pack) {
        val loaded = remember { cache[app, native, color, pack] }
        produceState<Pair<Artwork?, Boolean>>(loaded to (loaded != null)) {
            if (loaded == null) value = cache.load(app, native, color, pack) to true
        }.value
    }
    val art = result.first
    val glass = !native && treatment != IconTreatment.Original
    val ink = style.styling.looks[app.installation]?.tint?.accent ?: style.symbolInk
    val shape = remember(size) { iconShape(size) }
    val opening = LocalLaunch.current
    val lift = if (opening?.id == app.id && !preview && !native && !style.quiet) Modifier.graphicsLayer {
        scaleX = 1f + opening.progress.value * .19f
        scaleY = scaleX
    } else Modifier
    val frame = Modifier.size(size).then(lift)
    val content: @Composable BoxScope.() -> Unit = {
        when {
            art == null && result.second -> Text(app.name.take(1), color = Color.White,
                fontSize = 22.sp, fontWeight = FontWeight.Medium)
            art == null -> Unit
            glass -> IconFace(shape, art, treatment) { GlyphLayer(art, treatment, Color(ink), it) }
            else -> Canvas(Modifier.fillMaxSize()) {
                val side = this.size.width.roundToInt()
                drawImage(art.full, dstSize = IntSize(side, side), filterQuality = FilterQuality.Medium)
            }
        }
    }
    when {
        glass -> IconPane(frame, shape, inDock, preview, content)
        native -> Box(frame, Alignment.Center, content = content)
        else -> Box(frame.shadow(2.dp, shape).clip(shape), Alignment.Center, content = content)
    }
}

@Composable
private fun GlyphLayer(art: Artwork, treatment: IconTreatment, accent: Color, dark: Boolean) {
    val light = LocalLight.current
    val color = treatment == IconTreatment.ColorGlass
    val tinted = treatment == IconTreatment.Tinted
    val symbol = art.symbol ?: art.full
    // Preserve interior detail in adaptive foregrounds without a dedicated monochrome resource.
    val boost = art.symbol != null && !LocalStyle.current.solid && LocalWallpaperFrame.current != null
    val shade = remember(art, treatment, accent, dark, boost) {
        val ink = when {
            !tinted -> Color.White
            dark || !boost -> accent
            else -> lerp(accent, Color.White, .30f)
        }
        if (color) null
        else if (art.monochrome || art.levels.high - art.levels.low < 17) ColorFilter.tint(when {
            !dark -> ink
            !tinted -> Color(0xff10203b)
            else -> Color(ink.red * .27f, ink.green * .22f, ink.blue * .31f)
        })
        else ColorFilter.colorMatrix(ColorMatrix().apply {
            setToSaturation(0f)
            for (row in 0..2) {
                val hue = when (row) {
                    0 -> ink.red
                    1 -> ink.green
                    else -> ink.blue
                }
                // Keep the original features of a layered icon when it
                // lacks a monochrome drawable, including low-contrast rules
                // in a memo or the hands of a clock. Reverse only the ink
                // ramp on a light backing. Preserve the legacy tile path.
                val levels = art.levels
                val gain = (207f / (levels.high - levels.low)).coerceAtMost(3.8f)
                val mid = (levels.high + levels.low) * .5f
                // Put the dominant part of the mark on the contrasting
                // end of the ramp, even for a dark logo with light detail.
                val invert = dark == (levels.median >= mid)
                val range = if (!boost) .59f else if (invert) -gain else gain
                val base = if (!boost) 104f else (if (dark) 117f else 146f) - mid * range
                for (col in 0..2) this[row, col] *= hue * range
                this[row, 4] = base * hue
            }
        })
    }
    val shadow = remember { ColorFilter.tint(Color(0xFF092340)) }
    val highlight = remember { ColorFilter.tint(Color.White) }
    val shine = remember { Brush.verticalGradient(
        0f to Color.White.copy(.98f), .25f to Color.White.copy(.98f),
        .66f to Color.White.copy(.86f), 1f to Color.White.copy(.95f)
    ) }
    Canvas(Modifier.fillMaxSize().then(if (color) Modifier else Modifier.graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
    })) {
        // Non-adaptive icons may already be opaque squares. Leave clear
        // material around their edges instead of obscuring the whole lens.
        val opaqueTile = art.symbol == null
        val side = (size.width * if (opaqueTile) .86f else 1f).roundToInt()
        val target = IntSize(side, side)
        val tilt = light.tilt
        val step = .82.dp.toPx()
        val inset = ((size.width - side) / 2f).roundToInt().toFloat()
        translate(inset, inset) {
            // Preserve the color layer's edges and any shadows drawn by the
            // app. Only monochrome symbols need our raised, double edge.
            if (!color) translate(tilt.x * step, step * (1.6f + tilt.y)) {
                drawImage(symbol, dstSize = target, colorFilter = shadow, alpha = .28f)
            }
            if (!opaqueTile && !color) {
                translate(-step * (.32f - tilt.x), -step) {
                    drawImage(symbol, dstSize = target, colorFilter = highlight, alpha = if (dark) .33f else .75f)
                }
            }
            if (color && boost && art.foreground != Foreground.Unknown) {
                // A contact edge follows the artwork. It does not add a second
                // tile or shade the inside of an opaque adaptive foreground.
                val edge = if (art.foreground == Foreground.Bright) shadow else highlight
                val over = .55.dp.toPx()
                translate(-over, -over) {
                    drawImage(symbol, dstSize = target, colorFilter = edge, alpha = .26f)
                }
                translate(over, over) {
                    drawImage(symbol, dstSize = target, colorFilter = edge, alpha = .38f)
                }
            }
            drawImage(symbol, dstSize = target, colorFilter = shade, filterQuality = FilterQuality.Medium)
        }
        // The mask also modulates the composited shadow, never the wallpaper under the icon.
        if (!color) drawRect(shine, blendMode = BlendMode.DstIn)
    }
}
