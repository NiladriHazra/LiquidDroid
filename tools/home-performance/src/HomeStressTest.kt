package dev.liquiddroid.launcher

import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.PixelCopy
import android.view.Window
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Installed only by the disposable API 35 workflow. No polling or captures during idle samples. */
@RunWith(AndroidJUnit4::class)
class HomeStressTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext
    private val ui get() = runner.uiAutomation
    private val report = StringBuilder()
    private val main = Handler(Looper.getMainLooper())
    private val worker = HandlerThread("HomeFrameStats")
    private lateinit var metrics: Handler
    private lateinit var host: HomeActivity
    private val frames = mutableListOf<Pair<Long, Long>>()
    private var lost = 0
    private val listener = Window.OnFrameMetricsAvailableListener { _, frame, dropped ->
        // Copy metrics immediately. Android reuses the FrameMetrics instance.
        frames += frame.getMetric(FrameMetrics.TOTAL_DURATION) to frame.getMetric(FrameMetrics.DEADLINE)
        lost += dropped
    }

    private fun sync(handler: Handler, action: () -> Unit = {}) {
        val done = CountDownLatch(1)
        check(handler.post { action(); done.countDown() })
        check(done.await(5, TimeUnit.SECONDS)) { "5 s queue timeout on ${handler.looper.thread.name}" }
    }

    private fun await(description: String, ready: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (!ready()) {
            check(SystemClock.elapsedRealtime() < deadline) { "Timeout waiting for $description" }
            SystemClock.sleep(40)
        }
    }

    private fun node(label: String): AccessibilityNodeInfo? {
        fun find(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            val desc = n.contentDescription?.toString().orEmpty()
            if (n.text?.toString() == label || desc == label ||
                (label == "Search App Library" && desc.startsWith("Search App Library,"))) return n
            for (i in 0 until n.childCount) find(n.getChild(i) ?: continue)?.let { return it }
            return null
        }
        ui.clearCache()
        return ui.rootInActiveWindow?.takeIf { it.packageName == app.packageName }?.let(::find)
    }

    private fun press(label: String, custom: String? = null) {
        await(label) {
            var n = node(label)
            while (n != null && n.packageName == app.packageName) {
                val id = if (custom == null) AccessibilityNodeInfo.ACTION_CLICK
                    else n.actionList.firstOrNull { it.label?.toString() == custom }?.id
                if (id != null && (custom != null || n.isClickable)) {
                    check(n.performAction(id)) { "Rejected action $label" }
                    return@await true
                }
                n = n.parent
            }
            false
        }
    }

    private fun sample(name: String, work: () -> Unit) {
        sync(metrics) { frames.clear(); lost = 0 }
        val start = SystemClock.elapsedRealtime()
        val cpu = Process.getElapsedCpuTime()
        work()
        val used = Process.getElapsedCpuTime() - cpu
        val elapsed = SystemClock.elapsedRealtime() - start
        sync(metrics) {
            check(frames.all { (total, _) -> total >= 0 }) { "Invalid frame duration" }
            val total = frames.map { it.first }.sorted()
            val deadlines = frames.filter { it.second > 0 }
            val misses = deadlines.count { it.first > it.second }
            val p95 = if (total.isEmpty()) -1 else total[(95 * total.size - 1) / 100]
            report.appendLine("sample $name $elapsed $used ${total.size} $lost $misses ${deadlines.size} $p95")
        }
    }

    private fun pixels(): IntArray {
        val done = CountDownLatch(1)
        val view = host.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        var result = -1
        runner.runOnMainSync {
            PixelCopy.request(host.window, bitmap, { result = it; done.countDown() }, metrics)
        }
        check(done.await(6, TimeUnit.SECONDS) && result == PixelCopy.SUCCESS) { "PixelCopy $result" }
        // Ignore system bars and the clock. No screenshots are written.
        val h = bitmap.height * 42 / 100
        val out = IntArray(bitmap.width * h)
        bitmap.getPixels(out, 0, bitmap.width, 0, bitmap.height / 2, bitmap.width, h)
        bitmap.recycle()
        check(out.any { it != out[0] }) { "Flat Home image" }
        return out
    }

    @Test fun stress() {
        check(InstrumentationRegistry.getArguments().getString("fixture") == "HomePerf35")
        check(Build.VERSION.SDK_INT == 35 && Build.HARDWARE == "ranchu")
        worker.start()
        metrics = Handler(worker.looper)
        try {
            ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
                scenario.onActivity { host = it; it.window.addOnFrameMetricsAvailableListener(listener, metrics) }
                await("Home") { node("Search App Library") != null && host.apps?.isNotEmpty() == true }
                val store = host.store
                val original = store.style.styling
                val layout = requireNotNull(store.layout)
                check(original == Styling() && !store.style.quiet && !store.style.solid)
                try {
                    val apps = requireNotNull(host.apps)
                    val target = apps.first { (layout.slotOf(it.id) ?: 99) < 16 }
                    val plain = Styling(StyleScope.Selected)
                    val mixed = plain.select(target.installation, true)
                    val modes = listOf("full" to original, "plain" to plain, "mixed" to mixed)
                    var reference: IntArray? = null
                    for ((name, mode) in modes + modes.reversed()) {
                        sync(main) { store.styleApps(mode) }
                        SystemClock.sleep(1800)
                        check(node("Search App Library") != null && store.style.styling == mode)
                        val image = pixels()
                        if (reference == null) reference = image
                        val base = requireNotNull(reference)
                        val changed = image.indices.count { image[it] != base[it] }
                        report.appendLine("pixels $name $changed ${image.size}")
                        SystemClock.sleep(500)
                        sample(name) { SystemClock.sleep(6000) }
                        check(node("Search App Library") != null)
                    }
                    sample("switching") {
                        repeat(3) {
                            press("Search App Library", "Home settings")
                            repeat(2) {
                                press(StyleScope.Selected.title)
                                await("selected scope") { node("Choose apps") != null && !store.style.styling.full }
                                press(StyleScope.Full.title)
                                await("full scope") { node("Home settings") != null && store.style.styling.full && node("Choose apps") == null }
                            }
                            press("Done")
                            await("return to Home") { node("Search App Library") != null }
                        }
                        SystemClock.sleep(500)
                    }
                    check(layout == store.layout && Store(host).style.styling == original)
                    val batch = apps.take(16)
                    for (pass in 1..2) {
                        host.icons.clear()
                        for (phase in listOf("miss", "hit")) {
                            var hits = 0
                            sample(phase) {
                                runBlocking {
                                    for (item in batch) for (native in listOf(false, true)) {
                                        val cache = host.icons[item, native]
                                        val art = requireNotNull(host.icons.load(item, native))
                                        if (cache === art) hits++
                                        sync(main)
                                    }
                                }
                            }
                            report.appendLine("cache $phase $hits ${2 * batch.size}")
                        }
                    }
                    check(node("Search App Library") != null)
                    val mock = "dev.liquiddroid.probe.first"
                    sync(main) { host.startActivity(Intent().setClassName(mock, "android.app.Activity")) }
                    await("synthetic app focus") {
                        ui.clearCache()
                        ui.rootInActiveWindow?.packageName == mock &&
                            host.lifecycle.currentState == Lifecycle.State.CREATED
                    }
                    SystemClock.sleep(1500)
                    sample("background") { SystemClock.sleep(6000) }
                    ui.clearCache()
                    check(ui.rootInActiveWindow?.packageName == mock)
                } finally {
                    sync(main) { store.styleApps(original); host.window.removeOnFrameMetricsAvailableListener(listener) }
                }
            }
            app.cacheDir.resolve("home-perf.txt").writeText(report.toString())
        } finally {
            worker.quitSafely()
        }
    }
}
