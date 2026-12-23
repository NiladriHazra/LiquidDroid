package dev.liquiddroid.series

import java.math.BigInteger
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TelemetryDecimatorTest {
    @Test fun keepsExtremaInTimestampOrderAndDoesNotBridgeGaps() {
        val values = doubleArrayOf(1.0, 9.0, -9.0, 4.0, 3.0, Double.NaN, Double.POSITIVE_INFINITY, 2.0, 2.0, 2.0)
        verify(LongArray(values.size), values, 1, intArrayOf(0, 1, 2, 4, 5, 7, 9))
    }

    @Test fun handlesEmptySingleAndMissingRuns() {
        verify(longArrayOf(), doubleArrayOf(), 4, intArrayOf())
        verify(longArrayOf(17), doubleArrayOf(2.0), Int.MAX_VALUE, intArrayOf(0))
        verify(LongArray(4), DoubleArray(4) { Double.NaN }, 1, intArrayOf(0))
        verify(LongArray(20), DoubleArray(20) { if (it % 2 == 1) Double.NaN else 1.0 }, 1, IntArray(20) { it })
    }

    @Test fun checksTheContractEvenForMissingOrNativeData() {
        assertThrows(IllegalArgumentException::class.java) {
            TelemetryDecimator.decimate(longArrayOf(1), doubleArrayOf(), 1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TelemetryDecimator.decimate(longArrayOf(), doubleArrayOf(), 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TelemetryDecimator.decimate(LongArray(70_000) { -it.toLong() }, DoubleArray(70_000) { Double.NaN }, 1, true)
        }
    }

    @Test fun exactTimeBoundariesAndExtremeTimestamps() {
        val rng = Random(821)
        repeat(150) { round ->
            val n = 35 + rng.nextInt(200)
            val times = LongArray(n) { if (round % 2 == 0) rng.nextLong() else rng.nextLong(-10, 11) }.sortedArray()
            if (round % 2 == 0) {
                times[0] = Long.MIN_VALUE
                times[n - 1] = Long.MAX_VALUE
            }
            val values = DoubleArray(n) { if (rng.nextInt(10) == 0) Double.NaN else rng.nextInt(-3, 4).toDouble() }
            val columns = if (round % 17 == 0) Int.MAX_VALUE else rng.nextInt(1, 13)
            verify(times, values, columns, reference(times, values, columns))
        }
    }

    @Test fun nativeOptInAndFallbackReturnTheSameLargeResult() {
        val times = LongArray(100_000) { (it / 13).toLong() }
        val values = DoubleArray(times.size) { if (it % 211 < 3) Double.NaN else (it % 541).toDouble() }
        val expected = TelemetryDecimator.decimate(times, values, 390)
        assertArrayEquals(expected, TelemetryDecimator.decimate(times, values, 390, true))
        verify(times, values, 390, expected)
    }

    private fun verify(times: LongArray, values: DoubleArray, columns: Int, expected: IntArray) {
        assertArrayEquals(expected, TelemetryDecimator.decimate(times, values, columns))
        if (times.isEmpty()) return
        val result = NativeSeries.tryDecimate(times, values, columns)
        if (result != null || java.lang.Boolean.getBoolean("liquiddroid.requireNative")) {
            assertArrayEquals(expected, result)
        }
    }

    // Deliberately independent grouping and arbitrary-precision arithmetic for the test oracle.
    private fun reference(times: LongArray, values: DoubleArray, width: Int): IntArray {
        val start = times.first().toBigInteger()
        val span = (times.last().toBigInteger() - start).max(BigInteger.ONE)
        fun key(i: Int): Int = if (!values[i].isFinite()) -1 else
            ((times[i].toBigInteger() - start) * width.toBigInteger() / span).toInt().coerceAtMost(width - 1)
        val out = mutableListOf<Int>()
        var i = 0
        while (i < times.size) {
            val first = i
            val bucket = key(i++)
            while (i < times.size && key(i) == bucket) i++
            val run = first until i
            if (bucket < 0) out.add(first) else out.addAll(sortedSetOf(
                first, run.minBy { values[it] }, run.maxBy { values[it] }, i - 1,
            ))
        }
        return out.toIntArray()
    }
}
