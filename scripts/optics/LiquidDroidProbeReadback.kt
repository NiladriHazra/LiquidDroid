// SPDX-License-Identifier: Apache-2.0
// LiquidDroid's optional Android readback path. Compiled only inside the pinned graphics module.
package io.github.neoruaa.glasmio.glass.render

import android.os.Handler
import android.os.Looper
import android.os.Trace
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import java.util.IdentityHashMap
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private const val Side = 16
private const val Pixels = Side * Side
private const val MaxPanes = 16

/** During a throttle delay only the latest raw source placement is needed. No DrawScope escapes. */
internal class LiquidDroidPendingProbe {
    private var source: GraphicsLayer? = null
    private var revision = 0L
    private var width = 0f
    private var height = 0f
    private var offset = Offset.Zero
    private var sharedSize: IntSize? = null

    fun offer(
        revision: Long, source: GraphicsLayer, width: Float, height: Float,
        offset: Offset, sharedSize: IntSize? = null,
    ) {
        this.source = source
        this.revision = revision
        this.width = width
        this.height = height
        this.offset = offset
        this.sharedSize = sharedSize
    }

    fun clear() {
        source = null
    }

    fun recordIfCurrent(
        current: Long, probe: GraphicsLayer, density: Density, direction: LayoutDirection,
    ): Boolean {
        val raw = source ?: return false
        clear()
        if (revision != current || raw.isReleased) return false
        val bounds = sharedSize
        probe.record(density, direction, IntSize(Side, Side)) {
            scale(Side / width, Side / height, Offset.Zero) {
                translate(offset.x, offset.y) {
                    if (bounds == null) drawLayer(raw)
                    else clipRect(0f, 0f, bounds.width.toFloat(), bounds.height.toFloat()) { drawLayer(raw) }
                }
            }
        }
        return true
    }
}

/**
 * Group due probes from one owner on the next looper turn and keep one read in flight per owner.
 * Nodes retain their own sampling cadence, revision checks, alpha weights and hysteresis. Only the
 * temporary snapshot and hardware -> software copy are shared. No layer crosses an owner thread.
 */
internal object LiquidDroidProbeReadback {
    private class Request(
        val probe: GraphicsLayer,
        val destination: IntArray,
        val started: (Long) -> Unit,
        val waiter: CancellableContinuation<Unit>,
    )

    private class Queue {
        val handler = Handler(checkNotNull(Looper.myLooper()))
        val pending = IdentityHashMap<GraphicsContext, ArrayDeque<Request>>()
        // A looper can host several windows. Match the two GPU slots in BufferReadback34
        // so another window waits for capacity instead of triggering a synchronous fallback.
        val slots = Semaphore(2)
    }

    private val queues = ThreadLocal.withInitial { Queue() }

    suspend fun read(
        owner: GraphicsContext, probe: GraphicsLayer, destination: IntArray, started: (Long) -> Unit,
    ): Unit = suspendCancellableCoroutine { waiter ->
        val request = Request(probe, destination, started, waiter)
        val queue = queues.get()!!
        val pending = queue.pending[owner]
        if (pending != null) {
            pending.add(request)
            return@suspendCancellableCoroutine
        }
        val work = ArrayDeque<Request>()
        work.addLast(request)
        queue.pending[owner] = work
        if (!queue.handler.post {
            // The first pane can detach without canceling its siblings. While the worker reads,
            // retain the queue in the identity map so new arrivals join its next batch.
            val context = request.waiter.context.minusKey(Job)
            CoroutineScope(context).launch(start = CoroutineStart.UNDISPATCHED) {
                val batch = ArrayList<Request>(MaxPanes)
                try {
                    while (work.isNotEmpty()) {
                        queue.slots.withPermit {
                            // Collect only after admission. Each node has at most one pending job.
                            while (work.isNotEmpty() && batch.size < MaxPanes) {
                                val next = work.removeFirst()
                                if (next.waiter.isActive) batch.add(next)
                            }
                            if (batch.isNotEmpty()) deliver(owner, batch)
                            batch.clear()
                        }
                    }
                } finally {
                    queue.pending.remove(owner)
                    // On exceptional exit, let every surviving node release its in-flight guard.
                    batch.forEach { it.waiter.cancel() }
                    work.forEach { it.waiter.cancel() }
                }
            }
        }) {
            queue.pending.remove(owner)
            waiter.cancel()
        }
    }

    private suspend fun deliver(owner: GraphicsContext, batch: List<Request>) {
        try {
            // A previous group may have suspended while reading pixels. Validate again on the owner.
            var active = if (batch.all { it.waiter.isActive }) batch else batch.filter { it.waiter.isActive }
            if (active.isEmpty()) return
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                val now = System.nanoTime()
                active.forEach { it.started(now) }
                val tiles = LiquidDroidAsyncReadback.read(active.map { it.probe })
                if (tiles != null) {
                    active.forEachIndexed { index, request ->
                        if (request.waiter.isActive) {
                            val offset = index * Pixels
                            tiles.copyInto(request.destination, 0, offset, offset + Pixels)
                            request.waiter.resumeWith(Result.success(Unit))
                        }
                    }
                    return
                }
                // A view can disappear while a device fails the asynchronous request.
                active = active.filter { it.waiter.isActive }
                if (active.isEmpty()) return
            }
            val image = snapshot(owner, active)
            withContext(Dispatchers.Default) {
                Trace.beginSection("LiquidDroid.probes.readPixels")
                try {
                    if (active.size == 1) {
                        image.readPixels(active[0].destination)
                    } else {
                        val pixels = IntArray(Pixels * active.size)
                        image.readPixels(pixels)
                        active.forEachIndexed { index, request ->
                            val first = index * Pixels
                            pixels.copyInto(request.destination, 0, first, first + Pixels)
                        }
                    }
                } finally {
                    Trace.endSection()
                }
            }
            active.forEach { if (it.waiter.isActive) it.waiter.resumeWith(Result.success(Unit)) }
        } catch (failure: Exception) {
            // Preserve the direct path on devices that cannot materialize the combined layer.
            // Each original caller handles a missing snapshot by keeping its previous sample.
            if (batch.size > 1) {
                for (request in batch) if (request.waiter.isActive) deliver(owner, listOf(request))
            } else {
                val waiter = batch.single().waiter
                if (waiter.isActive) waiter.resumeWith(Result.failure(failure))
            }
        }
    }

    private suspend fun snapshot(owner: GraphicsContext, batch: List<Request>): ImageBitmap {
        Trace.beginSection(if (batch.size == 1) "LiquidDroid.probes.single" else "LiquidDroid.probes.batch")
        try {
            val now = System.nanoTime()
            batch.forEach {
                check(!it.probe.isReleased && it.probe.size == IntSize(Side, Side))
                it.started(now)
            }
            if (batch.size == 1) return batch[0].probe.toImageBitmap()

            val atlas = owner.createGraphicsLayer()
            try {
                // Stack in whole rows. A tile may draw outside its logical bounds, so a parent-only
                // clip is insufficient. Each tile must see the same clip as a standalone snapshot.
                atlas.record(Density(1f), LayoutDirection.Ltr, IntSize(Side, Side * batch.size)) {
                    batch.forEachIndexed { index, request ->
                        translate(0f, (Side * index).toFloat()) {
                            clipRect(0f, 0f, Side.toFloat(), Side.toFloat()) { drawLayer(request.probe) }
                        }
                    }
                }
                return atlas.toImageBitmap()
            } finally {
                owner.releaseGraphicsLayer(atlas)
            }
        } finally {
            Trace.endSection()
        }
    }
}
