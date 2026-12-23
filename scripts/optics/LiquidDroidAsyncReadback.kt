// SPDX-License-Identifier: Apache-2.0
// LiquidDroid's optional Android 14+ readback path for the pinned Compose graphics module.
package io.github.neoruaa.glasmio.glass.render

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.HardwareBufferRenderer
import android.graphics.PorterDuff
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.Trace
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import java.time.Duration
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Read 1–16 raw, already-recorded probes belonging to a single graphics owner.
 *
 * Call on the layers' looper. The caller keeps each 16 × 16 probe frozen until this method returns.
 * The render request synchronizes the recorded nodes with RenderThread before yielding. No worker
 * accesses a Compose layer. Null selects the normal bitmap fallback. Results are consecutive
 * row-major 16 × 16 tiles of unpremultiplied sRGB ARGB, in input order.
 */
internal object LiquidDroidAsyncReadback {
    suspend fun read(probes: List<GraphicsLayer>): IntArray? {
        if (Build.VERSION.SDK_INT < 34 || probes.size !in 1..16) return null
        val looper = Looper.myLooper() ?: return null
        val size = IntSize(16, 16)
        if (probes.any { it.isReleased || it.size != size }) return null
        currentCoroutineContext().ensureActive()
        val pixels = BufferReadback34.read(looper, probes)
        // On cancellation the GPU still owns its target. Release it before unwinding the caller.
        currentCoroutineContext().ensureActive()
        return pixels
    }
}

@RequiresApi(34)
private object BufferReadback34 {
    private const val Side = 16
    private const val MaxSlots = 2
    private const val IdleMillis = 2_000L
    private const val CallbackTimeoutMillis = 750L
    private const val RetryMillis = 5_000L
    private val fenceTimeout = Duration.ofMillis(250)
    private val srgb = ColorSpace.get(ColorSpace.Named.SRGB)
    private val executor = Dispatchers.Default.asExecutor()
    private val pools = ThreadLocal<Pool>()
    private val usage = HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE

    /** A renderer stays bound to exactly one buffer. Nothing here references an Activity or View. */
    private class Slot(
        val rows: Int,
        val buffer: HardwareBuffer,
        val renderer: HardwareBufferRenderer,
        val root: RenderNode,
    ) {
        private val scope = CanvasDrawScope()
        private val density = Density(1f)

        fun record(probes: List<GraphicsLayer>) {
            val canvas = root.beginRecording()
            try {
                // HardwareBufferRenderer preserves previous contents, including transparent pixels.
                canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                scope.draw(density, LayoutDirection.Ltr, Canvas(canvas), Size(Side.toFloat(), rows.toFloat())) {
                    probes.forEachIndexed { index, probe ->
                        translate(0f, (index * Side).toFloat()) {
                            clipRect(0f, 0f, Side.toFloat(), Side.toFloat()) { drawLayer(probe) }
                        }
                    }
                }
            } finally {
                root.endRecording()
            }
        }

        /** A wrapped Bitmap must never outlive an exclusive lease on its buffer. */
        fun pixels(count: Int): IntArray? {
            Trace.beginSection("LiquidDroid.probes.map")
            val mapped = try {
                LiquidDroidNativeReadback.read(buffer, count)
            } finally {
                Trace.endSection()
            }
            if (mapped != null) return mapped
            val hardware = Bitmap.wrapHardwareBuffer(buffer, srgb) ?: return null
            try {
                val readable = hardware.copy(Bitmap.Config.ARGB_8888, false) ?: return null
                try {
                    val height = count * Side
                    val result = IntArray(Side * height)
                    readable.getPixels(result, 0, Side, 0, 0, Side, height)
                    return result
                } finally {
                    readable.recycle()
                }
            } finally {
                hardware.recycle()
            }
        }

        fun close() {
            try {
                renderer.close()
            } finally {
                buffer.close()
            }
        }
    }

    private fun createSlot(rows: Int): Slot? {
        if (!HardwareBuffer.isSupported(Side, rows, HardwareBuffer.RGBA_8888, 1, usage)) return null
        val root = RenderNode("LiquidDroid probe strip")
        root.setPosition(0, 0, Side, rows)
        root.setClipToBounds(true)
        // A signaled strip is at most 16 KiB. Map it on the worker instead of scheduling
        // a second RenderThread copy. Some vendors support only GPU usage for these sizes.
        val cpuUsage = usage or HardwareBuffer.USAGE_CPU_READ_OFTEN
        val readable = if (LiquidDroidNativeReadback.available &&
            HardwareBuffer.isSupported(Side, rows, HardwareBuffer.RGBA_8888, 1, cpuUsage)
        ) {
            try {
                HardwareBuffer.create(Side, rows, HardwareBuffer.RGBA_8888, 1, cpuUsage)
            } catch (_: RuntimeException) {
                null
            }
        } else null
        val buffer = readable ?: HardwareBuffer.create(Side, rows, HardwareBuffer.RGBA_8888, 1, usage)
        try {
            val renderer = HardwareBufferRenderer(buffer)
            try {
                renderer.setContentRoot(root)
                return Slot(rows, buffer, renderer, root)
            } catch (failure: Throwable) {
                renderer.close()
                throw failure
            }
        } catch (failure: Throwable) {
            buffer.close()
            throw failure
        }
    }

    /** Looper confined. Capacity grows in powers of two and the idle trim releases GPU resources. */
    private class Pool(val owner: Handler) {
        private val free = ArrayList<Slot>(MaxSlots)
        private var active = 0
        private var retryAt = 0L
        private val trim = Runnable {
            free.forEach { it.close() }
            free.clear()
        }

        fun acquire(count: Int): Slot? {
            if (active == MaxSlots || SystemClock.uptimeMillis() < retryAt) return null
            val required = count * Side
            val match = free.indexOfFirst { it.rows >= required }
            val slot = if (match >= 0) {
                free.removeAt(match)
            } else {
                if (active + free.size == MaxSlots) free.removeAt(0).close()
                val rows = Integer.highestOneBit(required - 1) shl 1
                val created = try {
                    createSlot(rows)
                } catch (_: RuntimeException) {
                    null
                }
                if (created == null) {
                    retryAt = SystemClock.uptimeMillis() + RetryMillis
                    return null
                }
                created
            }
            active++
            return slot
        }

        fun release(slot: Slot, reusable: Boolean) {
            active--
            // Drop references to the original display lists before pooling the otherwise empty root.
            slot.root.discardDisplayList()
            if (!reusable) {
                retryAt = SystemClock.uptimeMillis() + RetryMillis
                slot.close()
                return
            }
            free.add(slot)
            owner.removeCallbacks(trim)
            owner.postDelayed(trim, IdleMillis)
        }
    }

    suspend fun read(looper: Looper, probes: List<GraphicsLayer>): IntArray? {
        val pool = pools.get() ?: Pool(Handler(looper)).also { pools.set(it) }
        val count = probes.size
        val slot = pool.acquire(count) ?: return null
        val job = currentCoroutineContext()[Job]
        // Callback and timeout compete for exclusive ownership of the target. A late callback
        // may close its fence but must never read or return the retired slot a second time.
        return suspendCoroutine { result ->
            val claimed = AtomicBoolean()
            val timeout = Runnable {
                if (claimed.compareAndSet(false, true)) {
                    pool.release(slot, reusable = false)
                    result.resume(null)
                }
            }
            Trace.beginSection("LiquidDroid.probes.async.submit")
            try {
                slot.record(probes)
                if (!pool.owner.postDelayed(timeout, CallbackTimeoutMillis)) {
                    timeout.run()
                    return@suspendCoroutine
                }
                slot.renderer.obtainRenderRequest().setColorSpace(srgb).draw(executor) { rendered ->
                    if (!claimed.compareAndSet(false, true)) {
                        rendered.fence.close()
                        return@draw
                    }
                    pool.owner.removeCallbacks(timeout)
                    Trace.beginSection("LiquidDroid.probes.async.fenceAndPixels")
                    var canceledAfterRender = false
                    val pixels = try {
                        val ready = rendered.fence.use { it.await(fenceTimeout) }
                        if (ready && rendered.status == HardwareBufferRenderer.RenderResult.SUCCESS) {
                            canceledAfterRender = job?.isActive == false
                            if (canceledAfterRender) null else slot.pixels(count)
                        } else null
                    } catch (_: RuntimeException) {
                        null
                    } finally {
                        Trace.endSection()
                    }
                    val posted = pool.owner.post {
                        pool.release(slot, reusable = canceledAfterRender || pixels != null)
                        result.resume(pixels)
                    }
                    if (!posted) {
                        // The owner looper has quit, so its pool cannot be reused.
                        slot.close()
                        result.resume(null)
                    }
                }
            } catch (_: RuntimeException) {
                pool.owner.removeCallbacks(timeout)
                timeout.run()
            } finally {
                Trace.endSection()
            }
        }
    }
}
