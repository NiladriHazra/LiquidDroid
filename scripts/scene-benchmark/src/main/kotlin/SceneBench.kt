package dev.liquiddroid.benchmark

import android.os.Debug
import dev.liquiddroid.benchmark.baseline.mixer as baseline
import dev.liquiddroid.benchmark.current.mixer as current

private const val SAMPLES = 257
private const val BATCH = SAMPLES * 8
private fun level(index: Int) = (index % SAMPLES) / 256f

@Volatile private var sink: Any? = null

private fun allocated() = checkNotNull(Debug.getRuntimeStat("art.gc.bytes-allocated")).toLong()

private inline fun measure(label: String, report: Boolean, make: (Float) -> Any) {
    val bytes = allocated()
    val start = Debug.threadCpuTimeNanos()
    for (i in 0 until BATCH) sink = make(level(i))
    val elapsed = Debug.threadCpuTimeNanos() - start
    val delta = allocated() - bytes
    if (report) println("$label,$BATCH,$elapsed,$delta")
}

/** Run both versions on the same ART thread. No window or rendering is involved. */
fun main() {
    for (i in 0 until SAMPLES) {
        check(baseline(level(i)).packet.contentEquals(current(level(i)).packet)) {
            "Wire format changed at step $i"
        }
    }
    println("revision,scenes,thread_cpu_ns,art_bytes")
    repeat(12) { block ->
        val report = block >= 6
        measure("baseline", report, ::baseline)
        measure("current", report, ::current)
        measure("current", report, ::current)
        measure("baseline", report, ::baseline)
    }
}
