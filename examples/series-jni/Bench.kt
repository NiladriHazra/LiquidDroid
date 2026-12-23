package dev.liquiddroid.series

import kotlin.math.sin
import kotlin.system.measureNanoTime

/** Standalone host comparison. Compile alongside TelemetryDecimator.kt. */
fun main() {
    for (count in listOf(100_000, 1_000_000)) {
        val times = LongArray(count) { 1_700_000_000_000L + it * 17L }
        val values = DoubleArray(count) { if (it % 5003 < 2) Double.NaN else sin(it * 0.0123) }
        val width = 1080
        fun kotlin() = TelemetryDecimator.decimate(times, values, width)
        fun rust() = checkNotNull(NativeSeries.tryDecimate(times, values, width)) { "JNI library missing" }
        val expected = kotlin()
        val k = LongArray(51)
        val r = LongArray(51)
        repeat(25 + k.size) { i ->
            val nativeFirst = i % 2 == 0
            for (native in listOf(nativeFirst, !nativeFirst)) {
                val indices: IntArray
                val elapsed = measureNanoTime { indices = if (native) rust() else kotlin() }
                check(expected.contentEquals(indices))
                if (i >= 25) (if (native) r else k)[i - 25] = elapsed
            }
        }
        println("$count -> ${expected.size}, median µs Kotlin ${k.sorted()[25] / 1000}, JNI ${r.sorted()[25] / 1000}")
    }
}
