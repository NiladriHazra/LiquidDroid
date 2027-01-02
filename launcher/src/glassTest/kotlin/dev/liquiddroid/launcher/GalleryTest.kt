package dev.liquiddroid.launcher

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.PixelCopy
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.liquiddroid.compose.*
import dev.liquiddroid.liquid.ButtonStyle
import dev.liquiddroid.liquid.GlassAppearance
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioTextField
import io.github.neoruaa.glasmio.ui.GlasmioProgressView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Render the public components and Home bindings at the same physical position,
 * on the same HWUI device. Only synthetic content is measured, never System UI. */
@RunWith(AndroidJUnit4::class)
class GalleryTest {
    private val areas = linkedMapOf<String, Rect>()
    private val presented = java.util.concurrent.atomic.AtomicReference<Pair<Boolean, Boolean>?>()
    private val direct = mutableStateOf(true)
    private val presses = java.util.concurrent.atomic.AtomicInteger()
    private val light = mutableStateOf(false)
    private val settings = GlassSettings(
        appearance = GlassAppearance.Dark, adaptiveColor = true, diffusion = .55f
    )

    @Composable
    private fun Region(name: String, body: @Composable () -> Unit) {
        Box(Modifier.fillMaxWidth().height(63.dp).onGloballyPositioned {
            val r = it.boundsInWindow()
            areas[name] = Rect(r.left.roundToInt(), r.top.roundToInt(), r.right.roundToInt(), r.bottom.roundToInt())
        }, contentAlignment = Alignment.Center) { body() }
    }

    @Composable
    private fun Controls(reference: Boolean, high: Boolean) {
        val value = if (high) .78f else .24f
        val track = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        val choices = listOf(0 to "Studio", 1 to "Hall", 2 to "Live")
        Column(Modifier.widthIn(max = 296.dp).fillMaxWidth()) {
            Region("toolbar") {
                if (reference) LiquidToolbar("Audio", Modifier.fillMaxWidth())
                else HomeHeader("Audio", Modifier.fillMaxWidth())
            }
            Region("command") {
                val command = if (high) "Vivid, Pearl" else "Minimal, Midnight"
                if (reference) GlasmioGroupedList {
                    GlasmioTextField(command, {}, placeholder = "What should change?")
                } else PlanField(command, {}) {}
            }
            Region("preset") {
                val title = if (high) "Vivid" else "Minimal"
                val detail = if (high) "Pearl" else "Midnight"
                Box(Modifier.fillMaxWidth(.78f)) {
                    GlasmioGroupedList {
                        if (reference) GlasmioListRow(title, subtitle = detail, showTopSeparator = false,
                            leading = { LiquidIcon(GlassSymbol.Home, null, size = 22.dp, tint = Accent) }, onClick = {})
                        else PlanRow(title, detail, Glyph.Home, false) {}
                    }
                }
            }
            Region("level") {
                if (reference) LiquidSlider(value, {}, track, valueRange = .08f..1f)
                else HomeLevel(value, {}, track, .08f..1f)
            }
            Region("volume") {
                if (reference) LiquidVolumeSlider(value, {}, track)
                else HomeLevel(value, {}, track, 0f..1f, volume = true)
            }
            Region("switch") {
                if (reference) LiquidSwitch(high, {}) else HomeSwitch(high) {}
            }
            Region("segments") {
                val selected = if (high) 2 else 0
                if (reference) LiquidSegments(choices, selected, {}, Modifier.fillMaxWidth(), height = 44.dp)
                else ChoiceStrip(choices, selected, {}, Modifier.fillMaxWidth())
            }
            Region("media") {
                if (reference) LiquidIconButton(if (high) GlassSymbol.Pause else GlassSymbol.Play,
                    "Transport", prominent = true, size = 52.dp, onClick = {})
                else TransportButton("Transport", true, pause = high) { presses.incrementAndGet() }
            }
            Region("transport") {
                Row(Modifier.fillMaxWidth(.8f)) {
                    val label = if (high) "Pause" else "Play"
                    if (reference) LiquidButton(onClick = {}, modifier = Modifier.weight(1f), style = ButtonStyle.Prominent) {
                        LiquidIcon(if (high) GlassSymbol.Pause else GlassSymbol.Play, null, size = 16.dp)
                        androidx.compose.material3.Text(label, maxLines = 1)
                    } else PrimaryTransport(label, true, high, false) {}
                }
            }
            Region("button") {
                if (reference) LiquidButton("Done", {}, Modifier.heightIn(min = 48.dp),
                    style = ButtonStyle.Prominent, size = GlassButtonSize.Medium)
                else Pill("Done", true) {}
            }
            Region("progress") {
                if (reference) GlasmioProgressView(value, Modifier.fillMaxWidth(),
                    animated = false, progressTintColor = Color.White, trackTintColor = Frost)
                else PlaybackProgress(value, quiet = true)
            }
            Region("pane") {
                val shape = iconShape(60.dp)
                if (reference) LiquidPane(Modifier.size(60.dp), GlassRecipe.Clear, shape) {}
                else HomePane(Modifier.size(60.dp), shape, clear = true) {}
            }
        }
    }

    @Composable
    private fun Sample() {
        val high = light.value
        val reference = direct.value
        // A pair of frame-clock ticks can precede a slow HWUI submission or
        // stall on a static scene. Wait for the actual committed window buffer.
        val view = androidx.compose.ui.platform.LocalView.current
        DisposableEffect(view, reference, high) {
            val observer = view.viewTreeObserver
            val active = java.util.concurrent.atomic.AtomicBoolean(true)
            val callback = Runnable { if (active.get()) presented.set(reference to high) }
            observer.registerFrameCommitCallback(callback)
            view.invalidate()
            onDispose {
                active.set(false)
                if (observer.isAlive) observer.unregisterFrameCommitCallback(callback)
            }
        }
        val paint = if (high) listOf(Color(0xffb4cddd), Color(0xff9a7460), Color(0xffdfdae1))
            else listOf(Color(0xff182337), Color(0xff583726), Color(0xff221d32))
        val wall: @Composable BoxScope.() -> Unit = {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(paint)))
        }
        if (reference) {
            LiquidDroidApp(settings, preserveMaterialTheme = false) {
                LiquidWallpaperLayer(modifier = Modifier.fillMaxSize(), wallpaper = wall) {
                    Box(Modifier.align(Alignment.Center)) { Controls(true, high) }
                }
            }
        } else {
            LauncherContainer(Modifier.fillMaxSize(), wall) {
                Box(Modifier.align(Alignment.Center)) { Controls(false, high) }
            }
        }
    }

    private fun readWindow(scenario: ActivityScenario<HomeActivity>, reference: Boolean, high: Boolean): Map<String, IntArray> {
        scenario.onActivity {
            direct.value = reference
            light.value = high
        }
        val deadline = SystemClock.elapsedRealtime() + if (presented.get() == null) 45_000L else 15_000L
        while (presented.get() != (reference to high)) {
            check(SystemClock.elapsedRealtime() < deadline) { "Synthetic frame never reached HWUI" }
            SystemClock.sleep(50)
        }
        // First commit can precede the icon and the first rendered backdrop on
        // a cold software GPU. Compare settled images from each path independently.
        // Never use the difference between reference and Home to select a frame.
        SystemClock.sleep(1200)
        val until = SystemClock.elapsedRealtime() + 15_000
        var previous = copyWindow(scenario)
        var stable = 0
        var samples = 1
        do {
            SystemClock.sleep(250)
            val committed = CountDownLatch(1)
            scenario.onActivity { host ->
                val view = host.window.decorView
                view.viewTreeObserver.registerFrameCommitCallback { committed.countDown() }
                view.invalidate()
            }
            assertTrue("Uncommitted sample", committed.await(5, TimeUnit.SECONDS))
            val current = copyWindow(scenario)
            samples++
            val change = previous.maxOf { (key, pixels) -> difference(pixels, current.getValue(key)) }
            stable = if (change < .01) stable + 1 else 0
            if (stable == 2) {
                report("settled sample direct=$reference high=$high frames=$samples change=$change")
                return current
            }
            previous = current
        } while (SystemClock.elapsedRealtime() < until)
        error("Gallery controls did not settle, direct=$reference high=$high")
    }

    private fun copyWindow(scenario: ActivityScenario<HomeActivity>): Map<String, IntArray> {
        val ready = CountDownLatch(1)
        val rects = mutableMapOf<String, Rect>()
        lateinit var frame: Bitmap
        var result = PixelCopy.ERROR_UNKNOWN
        scenario.onActivity { host ->
            check(host.hasWindowFocus())
            val root = host.window.decorView
            rects.putAll(areas)
            check(rects.size == 12 && rects.values.none { it.isEmpty })
            frame = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            PixelCopy.request(host.window, frame, { code -> result = code; ready.countDown() }, Handler(Looper.getMainLooper()))
        }
        assertTrue(ready.await(5, TimeUnit.SECONDS))
        assertEquals(PixelCopy.SUCCESS, result)
        return try {
            rects.mapValues { (_, r) ->
                IntArray(r.width() * r.height()).also {
                    frame.getPixels(it, 0, r.width(), r.left, r.top, r.width(), r.height())
                    check(it.any { p -> p != it[0] })
                }
            }
        } finally {
            frame.recycle()
        }
    }

    private fun difference(a: IntArray, b: IntArray): Double {
        assertEquals(a.size, b.size)
        var total = 0L
        for (i in a.indices) for (shift in 0..16 step 8) {
            total += abs((a[i] ushr shift and 255) - (b[i] ushr shift and 255))
        }
        return total.toDouble() / (3 * a.size)
    }

    // Compare the same held and released action on one device. Use the
    // Activity's own dispatch so a system window never gets synthetic input.
    private fun touch(
        scenario: ActivityScenario<HomeActivity>, before: Map<String, IntArray>
    ) {
        val down = SystemClock.uptimeMillis()
        fun send(action: Int) {
            scenario.onActivity { host ->
                check(host.hasWindowFocus())
                val r = areas.getValue("media")
                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                    r.exactCenterX(), r.exactCenterY(), 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                try { host.dispatchTouchEvent(event) } finally { event.recycle() }
            }
        }
        send(MotionEvent.ACTION_DOWN)
        val pressed = try { readWindow(scenario, false, true) }
            finally { send(MotionEvent.ACTION_CANCEL) }
        val restored = readWindow(scenario, false, true)
        val local = difference(before.getValue("media"), pressed.getValue("media"))
        val distant = difference(before.getValue("level"), pressed.getValue("level"))
        val reset = difference(before.getValue("media"), restored.getValue("media"))
        report("held media action delta=$local distantLevel=$distant released=$reset")
        assertTrue("Control showed no feedback", local > .15)
        assertTrue("Feedback leaked onto unrelated control", distant < .2)
        assertTrue("Cancellation left a held button", reset < .5)
        assertEquals("Cancellation triggered playback", 0, presses.get())
    }

    private fun originalPearl() {
        val assets = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.assets
        for (sky in listOf(Sky.Pearl, Sky.Midnight)) {
            val source = requireNotNull(assets.open(sky.file).use { android.graphics.BitmapFactory.decodeStream(it) })
            val phone = androidx.compose.ui.unit.IntSize(1080, 2340)
            val frame = wallpaperFrame(sky, phone, source)
            assertSame("A full-size copy was made for glass", source, frame.bitmap)
            assertTrue(frame.size.width >= phone.width && frame.size.height >= phone.height)
            assertTrue(abs(frame.offset.x * 2 + frame.size.width - phone.width) <= 1)
            assertTrue(abs(frame.offset.y * 2 + frame.size.height - phone.height) <= 1)
            val rendered = backdrop(source, sky, source.width, source.height)
            try {
                assertTrue("Global filter on ${sky.name}", source.sameAs(rendered))
                report("original ${sky.name} preserved at ${source.width}x${source.height}")
            } finally {
                rendered.recycle()
                source.recycle()
            }
        }
    }

    // A switched or newly opened scene needs the right wallpaper before
    // background decoding finishes. Check packaged art against its source.
    private fun lockThumbnails() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        for (sky in LockStyle.wallpapers) {
            val thumbnail = checkNotNull(android.graphics.BitmapFactory.decodeResource(context.resources, lockThumbnail(sky)))
            val source = checkNotNull(context.assets.open(sky.file).use { android.graphics.BitmapFactory.decodeStream(it) })
            try {
                assertTrue(thumbnail.width in 120..200)
                assertTrue(abs(thumbnail.height - source.height * thumbnail.width.toFloat() / source.width) < 2)
                fun sample(bitmap: Bitmap): IntArray {
                    val small = Bitmap.createScaledBitmap(bitmap, 30, 65, true)
                    return IntArray(small.width * small.height).also {
                        small.getPixels(it, 0, small.width, 0, 0, small.width, small.height)
                        small.recycle()
                    }
                }
                val error = difference(sample(source), sample(thumbnail))
                report("lock ${sky.name} thumbnail mean channel delta=$error")
                assertTrue("Wrong lock preview for ${sky.name}", error < 14.0)
            } finally {
                source.recycle()
                thumbnail.recycle()
            }
        }
    }

    @Test fun controls() {
        originalPearl()
        lockThumbnails()
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            // Use a real window, but do not show any installed apps while reading pixels.
            scenario.onActivity { host -> host.setContent { Sample() } }
            // Load the same glyphs on each path before measuring the steady state.
            // Retain the cold readings as a diagnostic for first-frame regressions.
            val cold = readWindow(scenario, true, false)
            val warm = readWindow(scenario, false, false)
            val baseline = readWindow(scenario, true, false)
            report("preset cold to warm direct=" + difference(cold.getValue("preset"), baseline.getValue("preset")) +
                " first Home=" + difference(cold.getValue("preset"), warm.getValue("preset")))
            for (high in listOf(false, true)) {
                val reference = if (high) readWindow(scenario, true, true) else baseline
                val bound = readWindow(scenario, false, high)
                if (!high) {
                    // An initial mismatch that only appears in Home is still a failure.
                    for ((name, pixels) in warm) {
                        val shift = difference(pixels, bound.getValue(name))
                        assertTrue("Home changed after warm-up at $name by $shift", shift < 1.0)
                    }
                }
                for ((name, pixels) in reference) {
                    val delta = difference(pixels, bound.getValue(name))
                    report("gallery $name high=$high meanChannelDelta=$delta pixels=${pixels.size}")
                    assertTrue("Home $name drifted from the gallery by $delta", delta < 1.0)
                    if (high && name != "command") assertTrue("Unchanged $name after changing the sample",
                        difference(baseline.getValue(name), pixels) > 10)
                }
                if (high) touch(scenario, bound)
            }
        }
    }
}
