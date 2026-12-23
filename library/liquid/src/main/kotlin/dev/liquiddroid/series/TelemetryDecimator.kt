package dev.liquiddroid.series

/**
 * Selects source indices for a time plot. Prepare these on a worker when the data or
 * viewport changes, then reuse the result for drawing. Do not mutate inputs during a call.
 *
 * Timestamps must be nondecreasing. Each occupied time column retains its first,
 * lowest, highest and last samples in input order. Equal extrema use the earliest index.
 * NaN and infinity break the path. One non-finite index represents each gap, even if
 * the gap starts and ends within the same column. Start a new path after that index.
 */
public object TelemetryDecimator {
    /**
     * [columns] is the horizontal resolution of the visible data, and must be positive.
     * [preferNative] opts into one JNI call for large batches if the optional library exists.
     * The output has at most four points per column per continuous run, plus gap markers.
     */
    @JvmStatic
    @JvmOverloads
    public fun decimate(
        timestamps: LongArray,
        values: DoubleArray,
        columns: Int,
        preferNative: Boolean = false,
    ): IntArray {
        require(timestamps.size == values.size) { "Each timestamp needs a value" }
        require(columns > 0) { "Columns must be positive" }
        if (values.isEmpty()) return IntArray(0)
        if (preferNative && values.size >= 65_536) {
            NativeSeries.tryDecimate(timestamps, values, columns)?.let { return it }
        }
        return select(timestamps, values, columns)
    }

    private fun select(times: LongArray, values: DoubleArray, columns: Int): IntArray {
        // Unsigned offsets cover the entire Long domain, including Long.MIN_VALUE..Long.MAX_VALUE.
        val start = times.first()
        val span = (times.last() - start).toULong()
        val count = columns.toULong()
        val safeOffset = ULong.MAX_VALUE / count
        var output = IntArray(minOf(values.size.toLong(), 4L * columns + 1).toInt())
        var used = 0
        var first = -1
        var low = 0
        var high = 0
        var previousColumn = -1
        for (i in times.indices) {
            require(i == 0 || times[i] >= times[i - 1]) { "Timestamps must be nondecreasing" }
            val offset = (times[i] - start).toULong()
            val column = when {
                !values[i].isFinite() -> -1
                span == 0uL -> 0
                offset >= span -> columns - 1
                offset <= safeOffset -> (offset * count / span).toInt()
                else -> wideColumn(offset, span, columns)
            }
            if (i != 0 && column == previousColumn) {
                if (column >= 0) {
                    if (values[i] < values[low]) low = i
                    if (values[i] > values[high]) high = i
                }
                continue
            }
            if (first >= 0) used = emit(output, used, first, low, high, i - 1)
            // Reserve room for the new group. Gaps may split a column many times.
            if (output.size - used < 4 && output.size < values.size) {
                output = output.copyOf(minOf(values.size.toLong(), output.size * 2L).toInt())
            }
            previousColumn = column
            if (column == -1) {
                output[used++] = i
                first = -1
            } else {
                first = i
                low = i
                high = i
            }
        }
        if (first >= 0) used = emit(output, used, first, low, high, times.lastIndex)
        return if (used == output.size) output else output.copyOf(used)
    }

    private fun emit(out: IntArray, pos: Int, first: Int, low: Int, high: Int, last: Int): Int {
        var n = pos
        out[n++] = first
        val a = minOf(low, high)
        val b = maxOf(low, high)
        if (a != first && a != last) out[n++] = a
        if (b != a && b != last && b != first) out[n++] = b
        if (last != first) out[n++] = last
        return n
    }

    // For unusually wide spans, find the final boundary <= offset without a 128-bit product.
    // ceil(span * k / count) = quotient * k + ceil(remainder * k / count).
    private fun wideColumn(offset: ULong, span: ULong, columns: Int): Int {
        val count = columns.toULong()
        val quotient = span / count
        val remainder = span % count
        var lo = 0
        var hi = columns
        while (lo + 1 < hi) {
            val mid = lo + (hi - lo) / 2
            val k = mid.toULong()
            val boundary = quotient * k + (remainder * k + count - 1uL) / count
            if (boundary <= offset) lo = mid else hi = mid
        }
        return lo
    }
}

internal object NativeSeries {
    private val loaded = try {
        System.loadLibrary("liquiddroid_series")
        true
    } catch (_: LinkageError) {
        false
    } catch (_: SecurityException) {
        false
    }

    fun tryDecimate(times: LongArray, values: DoubleArray, columns: Int): IntArray? {
        if (!loaded) return null
        return try {
            selectIndices(times, values, columns)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    @JvmStatic private external fun selectIndices(times: LongArray, values: DoubleArray, columns: Int): IntArray?
}
