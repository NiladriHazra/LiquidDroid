package dev.runedroid.gallery

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.test.core.app.ActivityScenario
import android.view.WindowInsets
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.liquiddroid.compose.GlassSettings
import dev.liquiddroid.compose.LiquidDroidApp
import dev.liquiddroid.compose.LiquidGlassHost
import dev.liquiddroid.liquid.GlassAppearance
import org.junit.Test
import org.junit.runner.RunWith

private val pickers = setOf("calendar","month-year","date","time","date-time","timer","countdown","wheel","color-well","color")
private val scenes = setOf("native","editor","swipe","reorder","progress","refresh","message","page-control","popover","search","actions","unavailable")

/**
 * Opt-in only. Record isolated controls with no personal data on an authorized test device.
 * No storage, input or capture occurs on normal connected test runs.
 */
@RunWith(AndroidJUnit4::class)
class ComponentFilmTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val automation get() = instrumentation.uiAutomation

    @Test
    fun recordSelectedComponents() {
        val args = InstrumentationRegistry.getArguments()
        val ids = args.getString("liquidFilms")?.split(",") ?: return
        val batch = checkNotNull(args.getString("liquidBatch"))
        check(batch.matches(Regex("[a-z0-9]{4,20}")))
        check(ids.all { it.matches(Regex("[a-z-]{1,32}")) })
        val context = instrumentation.targetContext
        val metrics = context.resources.displayMetrics
        check(metrics.widthPixels == 1080 && metrics.heightPixels in 2090..2340)
        val pkg = context.packageName
        check(pkg == "dev.runedroid.gallery.uitest")
        fun checkFocus() {
            check(automation.rootInActiveWindow?.packageName?.toString() == pkg) {
                "Capture target lost focus"
            }
        }
        var selected by mutableStateOf("")
        // Use the device frame clock. A virtual Compose test clock stops when the
        // test thread waits on the recorder, leaving only the activity background.
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                activity.enableEdgeToEdge()
                activity.window.insetsController?.hide(WindowInsets.Type.systemBars())
                activity.setContent {
                    key(selected) {
                        when (selected) {
                            "" -> Unit
                            in scenes -> FilmNative(selected)
                            else -> LiquidDroidApp(GlassSettings(GlassAppearance.Light, haptics = false)) {
                                LiquidGlassHost(Modifier.fillMaxSize(), backdrop = {
                                    Image(
                                        ImageBitmap.imageResource(R.drawable.lagoon), null, Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                    )
                                }) {
                                    if (selected in pickers) {
                                        Box(
                                            Modifier.fillMaxSize().padding(horizontal = 18.dp),
                                            contentAlignment = Alignment.Center,
                                        ) { FilmPickers(selected) }
                                    } else FilmControls(selected)
                                }
                            }
                        }
                    }
                }
            }
            fun swipe(x0: Float, y0: Float, x1: Float, y1: Float, duration: Long) {
                checkFocus()
                val start = SystemClock.uptimeMillis()
                fun send(action: Int, progress: Float) {
                    val event = MotionEvent.obtain(
                        start, SystemClock.uptimeMillis(), action,
                        (x0 + (x1 - x0) * progress) * 1080,
                        (y0 + (y1 - y0) * progress) * 2340, 0,
                    )
                    try {
                        event.source = InputDevice.SOURCE_TOUCHSCREEN
                        check(automation.injectInputEvent(event, false)) { "Injection rejected" }
                    } finally { event.recycle() }
                }
                send(MotionEvent.ACTION_DOWN, 0f)
                while (SystemClock.uptimeMillis() - start < duration) {
                    SystemClock.sleep(10)
                    if (x0 != x1 || y0 != y1) {
                        send(MotionEvent.ACTION_MOVE, ((SystemClock.uptimeMillis() - start) / duration.toFloat()).coerceAtMost(1f))
                    }
                }
                send(MotionEvent.ACTION_UP, 1f)
            }
            fun tap(x: Float, y: Float) = swipe(x, y, x, y, 78L)
            for (id in ids) {
                if (selected in scenes && id in scenes) {
                    // Let AndroidView release the previous exclusive Rune surface.
                    scenario.onActivity { selected = "" }
                    instrumentation.waitForIdleSync()
                    SystemClock.sleep(180)
                }
                scenario.onActivity { selected = id }
                SystemClock.sleep(if (id == ids.first()) 1400L else 740L)
                checkFocus()
                val path = "/data/local/tmp/liquiddroid-$batch-$id.mp4"
                Log.i("LiquidFilm", "Recording $id")
                val startCapture = SystemClock.uptimeMillis()
                val capture = automation.executeShellCommand(
                    "screenrecord --size 720x1560 --time-limit 4 --bit-rate 6500000 $path"
                )
                ParcelFileDescriptor.AutoCloseInputStream(capture).bufferedReader().use { status ->
                    SystemClock.sleep(740)
                    when (id) {
                        in scenes -> nativeFilmGesture(id, ::tap, ::swipe)
                        in pickers -> pickerFilmGesture(id, ::tap, ::swipe)
                        else -> controlsFilmGesture(id, ::tap, ::swipe)
                    }
                    // Wake screenrecord on static final states. Some encoders only
                    // check the time limit while receiving a display frame.
                    while (SystemClock.uptimeMillis() - startCapture < 4320) {
                        scenario.onActivity { it.window.decorView.postInvalidateOnAnimation() }
                        SystemClock.sleep(100)
                    }
                    val result = status.readText()
                    check(result.isBlank()) { result.take(120) }
                    check(SystemClock.uptimeMillis() - startCapture >= 3500L) { "Recorder stopped early" }
                    checkFocus()
                }
            }
        } finally {
            scenario.close()
        }
    }
}
