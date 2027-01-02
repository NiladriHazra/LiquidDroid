package dev.liquiddroid.launcher

import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.view.Window
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

// A short in-suite counterpart to the standalone Home performance harness.
// Report process and main-thread CPU separately from delivered frame callbacks.
internal fun checkRest(scenario: ActivityScenario<HomeActivity>, host: HomeActivity, original: Preferences) {
    val app = host.apps.orEmpty().firstOrNull { (host.store.layout?.slotOf(it.id) ?: 0) in dockSlots } ?: return
    val mode = original.copy(styling = Styling(StyleScope.Selected, setOf(app.installation)))
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val thread = HandlerThread("Home test frames").apply { start() }
    val queue = Handler(thread.looper)
    val draws = AtomicInteger()
    val misses = AtomicInteger()
    val listener = Window.OnFrameMetricsAvailableListener { _, _, lost ->
        draws.incrementAndGet()
        misses.addAndGet(lost)
    }
    fun flush() {
        val done = CountDownLatch(1)
        queue.post { done.countDown() }
        check(done.await(5, TimeUnit.SECONDS))
    }
    fun cpu(): Long {
        var used = -1L
        instrumentation.runOnMainSync { used = Debug.threadCpuTimeNanos() }
        return used
    }
    scenario.onActivity { it.window.addOnFrameMetricsAvailableListener(listener, queue) }
    try {
        for (quiet in listOf(false, true, false)) {
            scenario.onActivity { it.store.customize(mode.copy(quiet = quiet)) }
            SystemClock.sleep(8000)
            check(host.hasWindowFocus())
            flush()
            draws.set(0)
            misses.set(0)
            val before = cpu()
            val elapsed = SystemClock.elapsedRealtime()
            val process = Process.getElapsedCpuTime()
            SystemClock.sleep(6000)
            val total = Process.getElapsedCpuTime() - process
            val duration = SystemClock.elapsedRealtime() - elapsed
            val mainMs = (cpu() - before) / 1e6
            flush()
            check(host.hasWindowFocus())
            report("motion mixed quiet=$quiet durationMs=$duration processMs=$total mainMs=$mainMs frames=${draws.get()} dropped=${misses.get()}")
            check(misses.get() == 0)
        }
    } finally {
        scenario.onActivity {
            it.window.removeOnFrameMetricsAvailableListener(listener)
            it.store.customize(original)
        }
        thread.quitSafely()
    }
}
