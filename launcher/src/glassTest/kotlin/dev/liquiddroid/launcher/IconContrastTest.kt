package dev.liquiddroid.launcher

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/** Aggregate samples from the disposable Android image only. Do not export
 * pixels, installed package identifiers, display names or notifications. */
@RunWith(AndroidJUnit4::class)
class IconContrastTest {
    private data class Scene(
        val sky: Sky, val solid: Boolean = false, val quiet: Boolean = false, val glyphs: Boolean = true,
        val reference: Boolean = false
    )
    private val scene = mutableStateOf(Scene(Sky.Pearl))
    private val committed = AtomicReference<Scene?>()
    private val regions = mutableMapOf<Int, Rect>()
    private val finishes = listOf(Finish.ColorGlass, Finish.Clear, Finish.Tinted)
    private val waves = mutableMapOf<Sky, WallpaperFrame>()
    private val art = mutableMapOf<Int, Bitmap>()
    private val sourcesBySlot = mutableMapOf<Int, Artwork>()
    private lateinit var host: HomeActivity
    private lateinit var apps: List<App>
    private val slots get() = apps.size * finishes.size

    @Composable
    private fun Comparison() {
        val state = scene.value
        val plate = waves.getValue(state.sky)
        // The last column on the second row stays on the Android-only path.
        val scope = Styling(StyleScope.Selected, apps.dropLast(1).map { it.installation }.toSet())
        val style = Preferences(styling = scope, sky = state.sky, quiet = state.quiet, solid = state.solid)
        val light = remember(state.quiet) { Illumination(!state.quiet) }
        val view = androidx.compose.ui.platform.LocalView.current
        DisposableEffect(view, state) {
            val observer = view.viewTreeObserver
            val callback = Runnable { committed.set(state) }
            observer.registerFrameCommitCallback(callback)
            view.invalidate()
            onDispose { if (observer.isAlive) observer.unregisterFrameCommitCallback(callback) }
        }
        CompositionLocalProvider(LocalStyle provides style, LocalLight provides light, LocalWallpaperFrame provides plate) {
            LauncherContainer(Modifier.fillMaxSize(), wallpaper = { Box(Modifier.fillMaxSize().wallpaper(plate)) }) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val available = maxWidth
                    val size = homeMetrics(available, maxHeight, style).icon
                    Column(Modifier.fillMaxSize().padding(vertical = 42.dp), Arrangement.SpaceEvenly) {
                        finishes.forEachIndexed { group, finish ->
                            val variant = style.copy(finish = finish, symbolTint = GlassTheme.Iris.accent.toInt())
                            val shape = iconShape(size)
                            for (row in 0..1) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = available * .04f)) {
                                    for (x in 0..3) {
                                        val offset = row * 4 + x
                                        val index = group * apps.size + offset
                                        val app = apps[offset]
                                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                            Box(Modifier.size(size).onGloballyPositioned {
                                                val r = it.boundsInWindow()
                                                regions[index] = Rect(r.left.roundToInt(),r.top.roundToInt(),
                                                    r.right.roundToInt(),r.bottom.roundToInt())
                                            }) {
                                                if (state.reference && app.installation in scope.selected) {
                                                    IconPane(Modifier.size(size), shape, inDock = false, preview = false) {
                                                        if (state.glyphs) Box(Modifier.fillMaxSize().graphicsLayer {
                                                            compositingStrategy = CompositingStrategy.Offscreen
                                                        }.clip(shape)) {
                                                            ReferenceGlyph(sourcesBySlot.getValue(index),
                                                                scope.icon(app.installation, finish), Color(variant.symbolInk))
                                                        }
                                                    }
                                                } else if (state.glyphs) AppIcon(app, size, host.icons, variant)
                                                else if (app.installation in scope.selected) {
                                                    IconPane(Modifier.size(size), shape, inDock = false, preview = false) {
                                                        IconFace(shape, sourcesBySlot.getValue(index),
                                                            scope.icon(app.installation, finish)) {}
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun copy(scenario: ActivityScenario<HomeActivity>): Array<IntArray> {
        val done = CountDownLatch(1)
        lateinit var frame: Bitmap
        val rects = mutableListOf<Rect>()
        var result = PixelCopy.ERROR_UNKNOWN
        scenario.onActivity {
            check(host === it && it.hasWindowFocus())
            val root = it.window.decorView
            frame = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            repeat(slots) { index -> rects += regions.getValue(index) }
            PixelCopy.request(it.window, frame, { value -> result = value; done.countDown() }, Handler(Looper.getMainLooper()))
        }
        try {
            check(done.await(5, TimeUnit.SECONDS) && result == PixelCopy.SUCCESS)
            return Array(slots) { i ->
                val r = rects[i]
                check(r.width() > 0 && r.width() == r.height())
                IntArray(r.width() * r.height()).also {
                    frame.getPixels(it, 0, r.width(), r.left, r.top, r.width(), r.height())
                }
            }
        } finally {
            frame.recycle()
        }
    }

    private fun read(scenario: ActivityScenario<HomeActivity>, value: Scene): Array<IntArray> {
        scenario.onActivity { scene.value = value }
        val start = SystemClock.elapsedRealtime()
        while (committed.get() != value) {
            check(SystemClock.elapsedRealtime() - start < 30_000) { "Uncommitted icon sample" }
            SystemClock.sleep(80)
        }
        SystemClock.sleep(950)
        var last = copy(scenario)
        while (SystemClock.elapsedRealtime() - start < 40_000) {
            SystemClock.sleep(300)
            val next = copy(scenario)
            if (next.indices.all { next[it].contentEquals(last[it]) }) return next
            last = next
        }
        error("Unsettled icon sample")
    }

    private val linear = DoubleArray(256) {
        val value = it / 255.0
        if (value <= .04045) value / 12.92 else ((value + .055) / 1.055).pow(2.4)
    }
    private fun luminance(p: Int) = linear[p ushr 16 and 255] * .2126 +
        linear[p ushr 8 and 255] * .7152 + linear[p and 255] * .0722
    private fun contrast(p: Int, other: Int): Double {
        val a = luminance(p)
        val b = luminance(other)
        return (maxOf(a,b) + .05) / (minOf(a,b) + .05)
    }
    private fun measure(i: Int, pixels: IntArray, plain: IntArray): String {
        val icon = art[i] ?: return "native"
        val width = regions.getValue(i).width()
        val mask = Bitmap.createScaledBitmap(icon,width,width,true)
        val sample = IntArray(width * width)
        mask.getPixels(sample,0,width,0,0,width,width)
        if (mask !== icon) mask.recycle()
        val ratios = pixels.indices.filter { sample[it] ushr 24 >= 238 }
            .map { contrast(pixels[it],plain[it]) }.sorted()
        if (ratios.isEmpty()) return "empty"
        val middle = (ratios[ratios.size/2] * 100).roundToInt()
        val low = (ratios[ratios.size/10] * 100).roundToInt()
        val clear = ((ratios.count { it >= 3 } * 100.0) / ratios.size).roundToInt()
        return "$low/$middle/$clear"
    }

    // Compare the edge to the actual visible material two dp away.
    // Exclude pixels where the mark itself or an opaque shadow covers the backing.
    private fun edge(i: Int, pixels: IntArray): String {
        val width = regions.getValue(i).width()
        val icon = art.getValue(i)
        val mask = Bitmap.createScaledBitmap(icon, width, width, true)
        val sample = IntArray(pixels.size)
        mask.getPixels(sample,0,width,0,0,width,width)
        if (mask !== icon) mask.recycle()
        val step = (host.resources.displayMetrics.density * 2).roundToInt()
        val values = mutableListOf<Double>()
        for (y in step until width-step) {
            for (x in step until width-step) {
                val at = y * width + x
                if (sample[at] ushr 24 < 238) continue
                for (dir in intArrayOf(-width,width,-1,1)) {
                    val near = at + step * dir
                    if (sample[near] ushr 24 < 64)
                        values += contrast(pixels[at],pixels[near])
                }
            }
        }
        if (values.isEmpty()) return "empty"
        values.sort()
        return (values[values.size/2] * 100).roundToInt().toString()
    }

    private fun lightRange(i: Int, pixels: IntArray, plate: IntArray): String {
        val width = regions.getValue(i).width()
        val symbol = art.getValue(i)
        val mask = Bitmap.createScaledBitmap(symbol, width, width, true)
        val inside = pixels.indices.filter { mask.getPixel(it % width, it / width) ushr 24 >= 238 }
        val alpha = if (inside.isEmpty()) pixels.indices.maxOf { mask.getPixel(it % width, it / width) ushr 24 } else 255
        if (mask !== symbol) mask.recycle()
        if (inside.isEmpty()) return "maxAlpha=$alpha"
        fun range(colors: IntArray): String {
            val levels = inside.map { (luminance(colors[it]) * 100).roundToInt() }.sorted()
            return listOf(10,50,90).joinToString("/") { levels[it * levels.size / 100].toString() }
        }
        val tone = sourcesBySlot.getValue(i).foreground
        return "$tone-${range(pixels)}-${range(plate)}"
    }

    private fun delta(a: IntArray,b: IntArray) = a.indices.sumOf { i ->
        (0..2).sumOf { n -> abs((a[i] ushr (8*n) and 255) - (b[i] ushr (8*n) and 255)) }
    } / (3.0 * a.size)

    @Test fun mixed() {
        check(Build.HARDWARE == "ranchu" && Build.VERSION.SDK_INT == 35)
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            val start = SystemClock.elapsedRealtime()
            var ready = false
            var window = IntSize.Zero
            while (!ready) {
                scenario.onActivity {
                    host = it
                    val v = host.window.decorView
                    window = IntSize(v.width, v.height)
                    ready = it.hasWindowFocus() && v.width > 0 && !it.apps.isNullOrEmpty()
                }
                check(SystemClock.elapsedRealtime() - start < 45_000L)
                SystemClock.sleep(200)
            }
            val skies = listOf(Sky.Pearl, Sky.Midnight)
            skies.forEach { sky ->
                val photo = host.assets.open(sky.file).use { BitmapFactory.decodeStream(it, null,
                    BitmapFactory.Options().apply { inSampleSize = 2 }) }!!
                waves[sky] = wallpaperFrame(sky, window, photo)
            }
            val sources = requireNotNull(host.apps).distinctBy { it.installation }.sortedBy { it.packageName }
            runBlocking {
                apps = sources.filter { app ->
                    host.icons.load(app, native = false, color = true)?.symbol != null &&
                        host.icons.load(app, native = false, color = false)?.symbol != null
                }.take(8)
                check(apps.size == 8) { "The hosted image needs eight adaptive activities" }
                finishes.forEachIndexed { group, finish ->
                    apps.forEachIndexed { offset, app ->
                        val native = offset == apps.lastIndex
                        val layer = requireNotNull(host.icons.load(app, native, finish == Finish.ColorGlass))
                        sourcesBySlot[group * apps.size + offset] = layer
                        if (!native) art[group * apps.size + offset] = requireNotNull(layer.symbol).asAndroidBitmap()
                    }
                }
            }
            scenario.onActivity { it.setContent { Comparison() } }
            val surfaces = mutableListOf<Pair<Array<IntArray>, Array<IntArray>>>()
            for (sky in skies) {
                val state = Scene(sky)
                val normal = read(scenario, state)
                val geometry = regions.toMap()
                val reference = read(scenario, state.copy(reference = true))
                val empty = read(scenario, state.copy(reference = true, glyphs = false))
                val quiet = read(scenario, state.copy(quiet = true))
                val glass = read(scenario, state.copy(glyphs = false))
                val flat = read(scenario, state.copy(solid = true, glyphs = false))
                val solid = read(scenario, state.copy(solid = true))
                check(geometry == regions)
                surfaces += glass to flat
                val motion = normal.indices.maxOf { delta(normal[it],quiet[it]) }
                report("icons $sky geometry=${geometry[0]?.width()} quiet mean channel max=$motion")
                for ((group, finish) in finishes.withIndex()) {
                    val startAt = group * apps.size
                    val selected = startAt until startAt + apps.lastIndex
                    for ((name,pair) in listOf("reference" to (reference to empty), "glass" to (normal to glass), "solid" to (solid to flat))) {
                        val values = selected.joinToString(" ") { i -> measure(i,pair.first[i],pair.second[i]) }
                        report("icons $sky $finish $name low/mid x100 and percent at 3:1 = $values")
                    }
                    val visibility = selected.joinToString(" ") { i -> edge(i, reference[i]) + "/" + edge(i, normal[i]) }
                    report("icons $sky $finish visible edge x100 reference/new $visibility")
                    val levels = selected.joinToString(" ") { i -> lightRange(i, normal[i], glass[i]) }
                    report("icons $sky $finish linear x100 p10/50/90 symbol-plate $levels")
                    val native = startAt + apps.lastIndex
                    report("icons $sky $finish native change=${delta(normal[native],solid[native])}")
                }
            }
            val selected = (0 until slots).filter { it in art }
            val optical = selected.map { delta(surfaces[0].first[it], surfaces[1].first[it]) }.average()
            val opaque = selected.map { delta(surfaces[0].second[it], surfaces[1].second[it]) }.average()
            report("icons wallpaper response glass=$optical solid=$opaque")
        }
    }
}

// Unmodified glyph draw from cc96a1f for the reference rows on the same image.
@Composable
private fun ReferenceGlyph(art: Artwork, treatment: IconTreatment, accent: Color) {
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
                    drawImage(symbol, dstSize = target, colorFilter = highlight, alpha = .75f)
                }
            }
            drawImage(symbol, dstSize = target, colorFilter = shade, filterQuality = FilterQuality.Medium)
        }
        // The mask also modulates the composited shadow, never the wallpaper under the icon.
        if (!color) drawRect(shine, blendMode = BlendMode.DstIn)
    }
}
