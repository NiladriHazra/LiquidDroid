package dev.liquiddroid.launcher

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import org.junit.Test
import org.junit.runner.RunWith

/** Diagnostic on a fresh hosted fixture. Only report aggregate comparisons of
 * the lower Home window, never save frames, app artwork or package identities. */
@RunWith(AndroidJUnit4::class)
class StationaryTest {
    private lateinit var host: HomeActivity
    private var width = 0
    private var top = 0

    private fun read(scenario: ActivityScenario<HomeActivity>): IntArray {
        val ready = CountDownLatch(1)
        lateinit var bitmap: Bitmap
        var result = -1
        scenario.onActivity {
            check(it === host && it.hasWindowFocus())
            val root = it.window.decorView
            width = root.width
            top = root.height / 2
            bitmap = Bitmap.createBitmap(width, root.height, Bitmap.Config.ARGB_8888)
            PixelCopy.request(it.window, bitmap, { value -> result = value; ready.countDown() }, Handler(Looper.getMainLooper()))
        }
        try {
            check(ready.await(6, TimeUnit.SECONDS) && result == PixelCopy.SUCCESS)
            val height = bitmap.height * 42 / 100
            return IntArray(width * height).also { bitmap.getPixels(it, 0, width, 0, top, width, height) }
        } finally {
            bitmap.recycle()
        }
    }

    private fun compare(a: IntArray, b: IntArray): String {
        var count = 0
        var total = 0L
        var peak = 0
        var left = width
        var right = 0
        var min = a.size
        var max = 0
        var lighter = 0
        for (i in a.indices) {
            if (a[i] == b[i]) continue
            count++
            val x = i % width
            left = minOf(left, x)
            right = maxOf(right, x)
            val y = i / width + top
            min = minOf(min, y)
            max = maxOf(max, y)
            val green = Color.green(b[i]) - Color.green(a[i])
            if (green > 0) lighter++
            val delta = maxOf(abs(Color.red(b[i]) - Color.red(a[i])), abs(green), abs(Color.blue(b[i]) - Color.blue(a[i])))
            peak = maxOf(peak, delta)
            total += delta
        }
        if (count == 0) return "identical"
        return "$count px at $left,$min..$right,$max mean=${total/count} peak=$peak lighter=$lighter"
    }

    @Test fun changes() {
        check(Build.HARDWARE == "ranchu" && Build.VERSION.SDK_INT == 35)
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            val deadline = SystemClock.elapsedRealtime() + 45_000L
            var ready = false
            while (!ready) {
                scenario.onActivity {
                    host = it
                    ready = it.hasWindowFocus() && !it.apps.isNullOrEmpty() && it.store.layout != null
                }
                check(SystemClock.elapsedRealtime() < deadline)
                SystemClock.sleep(200)
            }
            val store = host.store
            val original = store.style
            val layout = requireNotNull(store.layout)
            val target = requireNotNull(host.apps).first { (layout.slotOf(it.id) ?: 99) in dockSlots }
            val plain = original.copy(styling = Styling(StyleScope.Selected))
            val mixed = original.copy(styling = plain.styling.select(target.installation, true))
            val first = mixed.copy(quiet = true)
            val paths = listOf(
                "plain" to plain, "on" to mixed, "setting" to mixed.copy(showPlayer = !mixed.showPlayer),
                "off" to first, "again" to mixed, "off2" to first
            )
            try {
                SystemClock.sleep(4800)
                val reference = read(scenario)
                var stock: IntArray? = null
                for (test in listOf("stock", "oneLens", "oneSlot", "nativeSlot", "dockOnly", "onlyGlyph",
                    "stableLight", "page", "oneLens", "oneSlot")) {
                    scenario.onActivity { paintProbe = test }
                    var sample = reference
                    var initial: IntArray? = null
                    for ((name, value) in paths) {
                        scenario.onActivity { store.customize(value) }
                        SystemClock.sleep(1850)
                        check(store.style == value)
                        val frame = read(scenario)
                        if (name == "on") {
                            initial = frame
                            if (stock == null) stock = frame
                            report("stationary $test stock=${compare(requireNotNull(stock), frame)}")
                        }
                        if (initial != null) {
                            if (name == "again" && test == "stock") {
                                val height = frame.size / width
                                val delta = IntArray(12 * 4)
                                for (i in frame.indices) if (frame[i] != sample[i]) {
                                    delta[i / width * 12 / height * 4 + i % width * 4 / width]++
                                }
                                report("stationary bands " + delta.toList().chunked(4).joinToString("|") { it.joinToString(",") })
                            }
                            report("stationary $test $name diff=${compare(sample, frame)} fromFirst=${compare(initial, frame)}")
                        }
                        sample = frame
                    }
                }
            } finally {
                scenario.onActivity { paintProbe = "stock"; store.customize(original) }
                check(store.style == original)
            }
        }
    }
}
