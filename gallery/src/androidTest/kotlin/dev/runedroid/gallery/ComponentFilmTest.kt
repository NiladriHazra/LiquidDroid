package dev.runedroid.gallery

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.runtime.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.test.core.app.ActivityScenario
import android.view.WindowInsets
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.liquiddroid.liquid.GlassBackdrop
import org.junit.Test
import org.junit.runner.RunWith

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
        check(ids.all { it in componentIds })
        val context = instrumentation.targetContext
        val metrics = context.resources.displayMetrics
        val wide = args.getString("liquidWide") == "true"
        if (wide) {
            check(metrics.widthPixels == 1620 && metrics.heightPixels in 1000..1200)
        } else check(metrics.widthPixels == 1080 && metrics.heightPixels in 2090..2340)
        val pkg = context.packageName
        check(pkg == "dev.runedroid.gallery.uitest")
        val art = args.getString("liquidArt")?.split(",") ?: List(ids.size) { "default" }
        require(art.size == ids.size) { "Supply one background name per component" }
        val resources = art.distinct().associateWith { name ->
            if (name == "default") return@associateWith 0
            require(name.matches(Regex("[a-z][a-z0-9_]{0,40}")))
            val resource = context.resources.getIdentifier("film_$name", "drawable", pkg)
            require(resource != 0) { "Missing film_$name" }
            resource
        }
        val format = if (wide) {
            "--size 1620x1200 --bit-rate 14000000"
        } else if (args.getString("liquidFullSize") == "true") {
            "--size 1080x2340 --bit-rate 14000000"
        } else "--size 720x1560 --bit-rate 6500000"
        // The Rune header sits at a different inset on a cutout-free display.
        // Only gestures inside that scene move. A bottom sheet stays screen-relative.
        val sceneOffset = (args.getString("liquidSceneOffsetPx")?.toInt() ?: 0)
            .also { require(it in -240..240) } / 2340f
        fun checkFocus() {
            check(automation.rootInActiveWindow?.packageName?.toString() == pkg) {
                "Capture target lost focus"
            }
        }
        var selected by mutableStateOf("")
        var image by mutableIntStateOf(0)
        var nativePhoto by mutableStateOf<GlassBackdrop?>(null)
        // Use the device frame clock. A virtual Compose test clock stops when the
        // test thread waits on the recorder, leaving only the activity background.
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                activity.enableEdgeToEdge()
                activity.window.insetsController?.hide(WindowInsets.Type.systemBars())
                activity.setContent {
                    if (selected in nativeIds) FilmNative(selected, nativePhoto)
                    else if (selected.isNotEmpty()) ComponentStage(selected, image.takeIf { it != 0 } ?: R.drawable.lagoon)
                }
            }
            fun swipe(x0: Float, y0: Float, x1: Float, y1: Float, duration: Long) {
                checkFocus()
                // The wide filming window keeps compact controls at the same dp width.
                val center = wide && selected !in nativeIds && selected != "color" && selected != "color-well"
                fun x(value: Float) = when {
                    center -> 810f + (value - .5f) * 412f * metrics.density
                    wide -> 1620f * value
                    else -> 1080f * value
                }
                fun y(value: Float) = when {
                    center -> 600f + (value - .5f) * 891f * metrics.density
                    wide -> 1200f * value
                    else -> 2340f * value
                }
                val start = SystemClock.uptimeMillis()
                fun send(action: Int, progress: Float) {
                    val event = MotionEvent.obtain(
                        start, SystemClock.uptimeMillis(), action,
                        x(x0 + (x1 - x0) * progress),
                        y(y0 + (y1 - y0) * progress), 0,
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
            for ((index, id) in ids.withIndex()) {
                if (selected in nativeIds && id in nativeIds) {
                    // Let AndroidView release the previous exclusive Rune surface.
                    scenario.onActivity { selected = "" }
                    instrumentation.waitForIdleSync()
                    SystemClock.sleep(180)
                }
                val drawable = resources.getValue(art[index])
                val backdrop = if (id in nativeIds && drawable != 0) {
                    context.resources.openRawResource(drawable).use { GlassBackdrop.jpeg(it.readBytes()) }
                } else null
                scenario.onActivity {
                    it.currentFocus?.clearFocus()
                    it.window.insetsController?.hide(WindowInsets.Type.ime() or WindowInsets.Type.systemBars())
                    image = drawable
                    nativePhoto = backdrop
                    selected = id
                }
                SystemClock.sleep(if (id == ids.first()) 1400L else 740L)
                if (index == 0) {
                    // A freshly booted device can show Android's immersive-mode prompt.
                    // Wait before starting the first capture. Never capture another window.
                    val until = SystemClock.uptimeMillis() + 6000L
                    while (automation.rootInActiveWindow?.packageName?.toString() != pkg &&
                        SystemClock.uptimeMillis() < until
                    ) SystemClock.sleep(100)
                }
                checkFocus()
                val path = "/data/local/tmp/liquiddroid-$batch-$id.mp4"
                Log.i("LiquidFilm", "Recording $id")
                val startCapture = SystemClock.uptimeMillis()
                val capture = automation.executeShellCommand(
                    "screenrecord $format --time-limit 4 $path"
                )
                ParcelFileDescriptor.AutoCloseInputStream(capture).bufferedReader().use { status ->
                    SystemClock.sleep(740)
                    when (id) {
                        in nativeIds -> if (wide) wideSceneGesture(id, ::tap, ::swipe)
                            else nativeFilmGesture(id, ::tap, ::swipe, sceneOffset)
                        "color", "color-well" -> if (wide) wideSceneGesture(id, ::tap, ::swipe)
                            else pickerFilmGesture(id, ::tap, ::swipe)
                        in pickerIds -> pickerFilmGesture(id, ::tap, ::swipe)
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
