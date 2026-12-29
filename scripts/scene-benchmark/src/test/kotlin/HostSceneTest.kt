package dev.liquiddroid.benchmark

import com.sun.management.ThreadMXBean
import dev.liquiddroid.benchmark.baseline.mixer as baseline
import dev.liquiddroid.benchmark.current.mixer as current
import java.io.File
import java.lang.management.ManagementFactory
import org.junit.Test

/** Same measured scenes and order as the Android probe, with extra warmup for the JVM JIT. */
class HostSceneTest {
    @Volatile private var sink: Any? = null
    private val counters = ManagementFactory.getThreadMXBean() as ThreadMXBean
    private val rows = StringBuilder("revision,scenes,thread_cpu_ns,thread_bytes\n")

    private inline fun measure(label: String, report: Boolean, make: (Float) -> Any) {
        val count = 257 * 8
        val bytes = counters.currentThreadAllocatedBytes
        val start = counters.currentThreadCpuTime
        for (i in 0 until count) sink = make((i % 257) / 256f)
        val elapsed = counters.currentThreadCpuTime - start
        val delta = counters.currentThreadAllocatedBytes - bytes
        if (report) rows.appendLine("$label,$count,$elapsed,$delta")
    }

    @Test fun compareEncoders() {
        check(counters.isThreadCpuTimeEnabled && counters.isThreadAllocatedMemoryEnabled)
        for (i in 0..256) {
            val before = baseline(i / 256f)
            val after = current(i / 256f)
            check(before.packet.contentEquals(after.packet)) { "Different packet at $i" }
            check(before.listeners.keys == after.listeners.keys) { "Different listeners at $i" }
        }
        repeat(36) { block ->
            val report = block >= 30
            measure("baseline", report, ::baseline)
            measure("current", report, ::current)
            measure("current", report, ::current)
            measure("baseline", report, ::baseline)
        }
        File(checkNotNull(System.getProperty("scene.samples"))).writeText(rows.toString())
    }
}
