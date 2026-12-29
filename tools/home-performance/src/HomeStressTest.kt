package dev.liquiddroid.launcher

import android.graphics.Bitmap
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.KeyEvent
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

    private fun uiThreadCpu(): Long {
        var nanos = -1L
        sync(main) { nanos = Debug.threadCpuTimeNanos() }
        return nanos
    }

    private fun sample(name: String, work: () -> Unit) {
        sync(metrics) { frames.clear(); lost = 0 }
        val uiStart = uiThreadCpu()
        val start = SystemClock.elapsedRealtime()
        val cpu = Process.getElapsedCpuTime()
        work()
        val used = Process.getElapsedCpuTime() - cpu
        val elapsed = SystemClock.elapsedRealtime() - start
        val uiNanos = uiThreadCpu() - uiStart
        sync(metrics) {
            check(frames.all { (total, _) -> total >= 0 }) { "Invalid frame duration" }
            val total = frames.map { it.first }.sorted()
            val deadlines = frames.filter { it.second > 0 }
            val misses = deadlines.count { it.first > it.second }
            fun rank(percent: Int) = if (total.isEmpty()) -1L else total[(percent * total.size - 1) / 100]
            report.appendLine("sample $name $elapsed $used ${total.size} $lost $misses ${deadlines.size} " +
                "${rank(95)} $uiNanos ${rank(50)}")
        }
    }

    private fun mockFocused(mock: String): Boolean {
        ui.clearCache()
        return ui.rootInActiveWindow?.packageName == mock &&
            host.lifecycle.currentState == Lifecycle.State.CREATED
    }

    private fun openFromDock(apps: List<App>, layout: Layout, original: Preferences) {
        val mock = "dev.liquiddroid.probe.first"
        val probe = apps.single { it.packageName == mock && it.info.componentName.className == "android.app.Activity" }
        val slot = dockSlots.first
        val label = "${probe.name}, Dock, position 1"
        val store = host.store
        val pinned = layout.move(probe.id, slot)
        try {
            sync(main) { store.arrange(pinned) }
            for (quiet in listOf(false, true, true, false)) {
                val suffix = if (quiet) "_quiet" else ""
                val mode = original.copy(quiet = quiet)
                sync(main) { if (store.style != mode) store.customize(mode) }
                await("pinned probe") { node(label) != null && store.layout == pinned && store.style == mode }
                SystemClock.sleep(1200)
                sample("open$suffix") {
                    press(label)
                    await("stopped Home and focused probe") { mockFocused(mock) }
                }
                SystemClock.sleep(1500)
                check(mockFocused(mock))
                sample("background$suffix") { SystemClock.sleep(6000) }
                check(mockFocused(mock))
                sample("return$suffix") {
                    check(mockFocused(mock))
                    val down = SystemClock.uptimeMillis()
                    for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                        val key = KeyEvent(down, SystemClock.uptimeMillis(), action, KeyEvent.KEYCODE_BACK, 0)
                        check(ui.injectInputEvent(key, true))
                    }
                    await("return from probe") {
                        host.lifecycle.currentState == Lifecycle.State.RESUMED && node(label) != null
                    }
                    // Keep return frames in this sample even after focus has already changed.
                    SystemClock.sleep(1200)
                }
                check(node("Search App Library") != null)
            }
        } finally {
            sync(main) { store.arrange(layout) }
        }
        check(Store(host).layout == layout)
    }

    private fun settingsRound() {
        press("Search App Library", "Home settings")
        repeat(2) {
            press(StyleScope.Selected.title)
            await("selected scope") { node("Choose apps") != null && !host.store.style.styling.full }
            press(StyleScope.Full.title)
            await("full scope") {
                node("Home settings") != null && host.store.style.styling.full && node("Choose apps") == null
            }
        }
        press("Done")
        await("return to Home") { node("Search App Library") != null }
    }

    private fun pixels(dockColumn: Int): Pair<IntArray, IntArray> {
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
        // This fixture has four dock columns. Inset the cell to omit its neighbours and system UI.
        val w = bitmap.width * 15 / 100
        val height = bitmap.height * 9 / 100
        val dock = IntArray(w * height)
        val x = bitmap.width * (10 + 22 * dockColumn) / 100
        bitmap.getPixels(dock, 0, w, x, bitmap.height * 83 / 100, w, height)
        bitmap.recycle()
        check(out.any { it != out[0] }) { "Flat Home image" }
        return out to dock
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
                val original = store.style
                val layout = requireNotNull(store.layout)
                check(original.styling == Styling() && !original.quiet && !original.solid)
                try {
                    val apps = requireNotNull(host.apps)
                    val target = apps.first { (layout.slotOf(it.id) ?: 99) in dockSlots }
                    val column = requireNotNull(layout.slotOf(target.id)) - dockSlots.first
                    val plain = Styling(StyleScope.Selected)
                    val mixed = plain.select(target.installation, true)
                    val modes = listOf(
                        "full" to original,
                        "full_quiet" to original.copy(quiet = true),
                        "plain" to original.copy(styling = plain),
                        "mixed" to original.copy(styling = mixed),
                        "mixed_quiet" to original.copy(styling = mixed, quiet = true),
                        "reduced" to original.copy(quiet = true, solid = true)
                    )
                    var reference: IntArray? = null
                    var androidIcons: IntArray? = null
                    var mixedImage: IntArray? = null
                    for ((name, mode) in modes + modes.reversed()) {
                        sample("settle_$name") {
                            sync(main) { if (store.style != mode) store.customize(mode) }
                            SystemClock.sleep(8000)
                        }
                        check(node("Search App Library") != null && store.style == mode)
                        val (image, dock) = pixels(column)
                        if (reference == null) reference = image
                        val base = requireNotNull(reference)
                        val changed = image.indices.count { image[it] != base[it] }
                        report.appendLine("pixels $name $changed ${image.size}")
                        if (name == "plain") androidIcons = dock
                        if (name == "mixed") mixedImage = image
                        if (name == "mixed_quiet") {
                            val active = requireNotNull(mixedImage)
                            val diff = image.indices.count { image[it] != active[it] }
                            report.appendLine("parity mixed_quiet $diff ${image.size}")
                        }
                        if (name == "mixed" || name == "mixed_quiet") {
                            val prior = requireNotNull(androidIcons)
                            val delta = dock.indices.count { dock[it] != prior[it] }
                            report.appendLine("compared $name $delta ${dock.size}")
                        }
                        SystemClock.sleep(500)
                        sample(name) { SystemClock.sleep(6000) }
                        check(node("Search App Library") != null)
                    }
                    for (quiet in listOf(false, true, true, false)) {
                        val mode = original.copy(quiet = quiet)
                        sync(main) { if (store.style != mode) store.customize(mode) }
                        SystemClock.sleep(1000)
                        sample(if (quiet) "switching_quiet" else "switching") {
                            repeat(2) { settingsRound() }
                            SystemClock.sleep(500)
                        }
                        check(layout == store.layout && Store(host).style == mode)
                    }
                    val batch = apps.take(16)
                    for (pass in 1..2) {
                        host.icons.clear()
                        val loaded = mutableListOf<Artwork>()
                        for (phase in listOf("miss", "hit")) {
                            var hits = 0
                            var index = 0
                            sample(phase) {
                                runBlocking {
                                    for (item in batch) for (native in listOf(false, true)) {
                                        val art = requireNotNull(host.icons.load(item, native))
                                        if (phase == "miss") loaded.add(art)
                                        else if (loaded[index++] === art) hits++
                                        sync(main)
                                    }
                                }
                            }
                            if (phase == "hit") report.appendLine("cache hit $hits ${loaded.size}")
                        }
                    }
                    check(node("Search App Library") != null)
                    openFromDock(apps, layout, original)
                } finally {
                    sync(main) {
                        if (store.style != original) store.customize(original)
                        host.window.removeOnFrameMetricsAvailableListener(listener)
                    }
                }
            }
            app.cacheDir.resolve("home-perf.txt").writeText(report.toString())
        } finally {
            worker.quitSafely()
        }
    }
}
