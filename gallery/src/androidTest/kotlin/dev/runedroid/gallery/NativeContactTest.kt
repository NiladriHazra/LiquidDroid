package dev.runedroid.gallery

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.view.descendants
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.liquiddroid.liquid.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** Exercise stationary touches. A drag or a late snapshot can hide a missing backdrop during lift. */
@RunWith(AndroidJUnit4::class)
class NativeContactTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val handler = Handler(Looper.getMainLooper())

    @Test fun liftedThumbReadsAndBendsTheLiveRailBeforeAnyMovement() = checkThumbs(false)
    @Test fun reducedTransparencyKeepsRaisedThumbsOpaque() = checkThumbs(true)

    private fun checkThumbs(opaque: Boolean) {
        val config = ui.activity.resources.configuration
        assumeTrue("Requires motion and room for both controls", ValueAnimator.areAnimatorsEnabled() &&
            config.screenWidthDp >= 320 && config.screenHeightDp >= 480 && config.fontScale < 1.4f)
        val presented = CountDownLatch(1)
        var commits = 0
        val scene = liquidScene(
            "Mixer", appearance = GlassAppearance.Light, quality = GlassQuality.Balanced,
            reduceTransparency = opaque,
        ) {
            toggle(1, "Spatial audio", true) { commits++ }
            slider(2, "Volume", .5f) { commits++ }
        }
        ui.runOnUiThread { ui.activity.enableEdgeToEdge() }
        ui.setContent { LiquidDroid(scene, Modifier.fillMaxSize(), onFirstFrame = { presented.countDown() }) }
        ui.waitForIdle()
        assertTrue("No Rune frame", presented.await(15, TimeUnit.SECONDS))
        val view = ui.runOnUiThread {
            (ui.activity.window.decorView as ViewGroup).descendants.filterIsInstance<LiquidView>().single()
        }
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        fun read() {
            val latch = CountDownLatch(1)
            var result = PixelCopy.ERROR_UNKNOWN
            PixelCopy.request(view, bitmap, { result = it; latch.countDown() }, handler)
            assertTrue(latch.await(2, TimeUnit.SECONDS))
            assertEquals(PixelCopy.SUCCESS, result)
        }
        read()
        // Locate the tracks from their actual painted pixels across densities and insets.
        val green = Rect()
        val blue = Rect()
        val row = IntArray(bitmap.width)
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, row.size, 0, y, row.size, 1)
            for ((x, pixel) in row.withIndex()) {
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)
                if (g - r > 100 && g - b > 78) green.union(x, y, x + 1, y + 1)
                if (b - r > 160 && b - g > 60) blue.union(x, y, x + 1, y + 1)
            }
        }
        assertTrue("Missing green switch or blue slider", !green.isEmpty && !blue.isEmpty)
        val rtl = view.layoutDirection == View.LAYOUT_DIRECTION_RTL
        fun hold(x: Int, y: Int, sample: () -> Unit) {
            val start = SystemClock.uptimeMillis()
            // The short MotionEvent factory creates TOOL_TYPE_UNKNOWN. The native
            // input bridge receives the tool type independently of the source.
            val pointer = MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
            val location = MotionEvent.PointerCoords().apply {
                this.x = x.toFloat()
                this.y = y.toFloat()
                pressure = 1f
                size = .08f
            }
            val initialFrame = LiquidView.drawnFrameCount()
            fun send(action: Int) = ui.runOnUiThread {
                val event = MotionEvent.obtain(
                    start, SystemClock.uptimeMillis(), action, 1, arrayOf(pointer), arrayOf(location),
                    0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
                )
                try { assertTrue(view.dispatchTouchEvent(event)) } finally { event.recycle() }
            }
            send(MotionEvent.ACTION_DOWN)
            try {
                // Sample during the fade. A separate opacity layer reveals the raw
                // track for the first ~750 ms, then silently starts working.
                SystemClock.sleep(450)
                read()
                Log.i("RuneParity", "hold ($x,$y) green=$green blue=$blue frames=${LiquidView.drawnFrameCount() - initialFrame}")
                sample()
            } catch (failure: AssertionError) {
                view.context.cacheDir.resolve("failed-contact.png").outputStream().use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                throw failure
            } finally {
                send(MotionEvent.ACTION_CANCEL)
            }
            ui.waitUntil(timeoutMillis = 5_000) {
                read()
                Color.red(bitmap.getPixel(x, y)) > 246
            }
        }
        val sx = green.left + (green.width() * if (rtl) .36f else .64f).roundToInt()
        hold(sx, green.centerY()) {
            val color = bitmap.getPixel(sx, green.centerY())
            val rows = (green.top until green.bottom).count { y ->
                val pixel = bitmap.getPixel(sx, y)
                Color.green(pixel) - Color.red(pixel) > 60
            }
            Log.i("RuneParity", "switch #${Integer.toHexString(color)} band=$rows/${green.height()}")
            if (opaque) {
                assertTrue("Switch leaked green with reduced transparency", rows == 0 && Color.red(color) > 246)
                return@hold
            }
            assertTrue("Unrefracted switch rail", rows.toDouble() / green.height() in 0.65..0.93)
            assertTrue("Missing green lift", Color.green(color) >= 205 && Color.red(color) in 55..95)
        }
        val vx = bitmap.width / 2 + (if (rtl) 1 else -1) * blue.height()
        hold(vx, blue.centerY()) {
            val color = bitmap.getPixel(vx, blue.centerY())
            Log.i("RuneParity", "slider #${Integer.toHexString(color)}")
            if (opaque) {
                assertTrue("Slider leaked blue with reduced transparency", Color.red(color) > 246)
                return@hold
            }
            assertTrue("Missing blue lift", Color.red(color) in 9..55 && Color.green(color) in 144..177 &&
                Color.blue(color) > 240)
        }
        ui.runOnIdle { assertEquals("Cancellation committed a value", 0, commits) }
    }
}
