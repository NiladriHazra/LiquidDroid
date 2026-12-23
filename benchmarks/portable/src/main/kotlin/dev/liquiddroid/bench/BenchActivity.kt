package dev.liquiddroid.bench

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.FrameMetrics
import android.view.PixelCopy
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.liquiddroid.portable.*
import dev.liquiddroid.reference.rememberRuneBackdrop as rememberReference
import dev.liquiddroid.reference.runeGlass as referenceGlass
import dev.liquiddroid.reference.runeSource as referenceSource
import androidx.compose.ui.layout.layout
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TAG = "RuneBench"
private const val FRAMES = 240
private const val PAIRED_FRAMES = 120

// Preserve this order. The numeric check IDs appear in saved comparison reports.
private enum class Scene { Red, Blue, Scroll, Lift, Tint, Resize, Square, Fallback, Restored }

class BenchActivity : ComponentActivity() {
    private val stats = HandlerThread("FrameReports")
    private val reports = ArrayList<LongArray>(FRAMES + 32)
    private val listener = Window.OnFrameMetricsAvailableListener { _, m, dropped ->
        reports.add(longArrayOf(
            m.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP),
            m.getMetric(FrameMetrics.TOTAL_DURATION),
            m.getMetric(FrameMetrics.GPU_DURATION),
            m.getMetric(FrameMetrics.DRAW_DURATION),
            m.getMetric(FrameMetrics.DEADLINE), dropped.toLong(),
        ))
    }
    private var probe = Offset.Zero

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        stats.start()
        window.addOnFrameMetricsAvailableListener(listener, Handler(stats.looper))
        val paired = intent.getBooleanExtra("compare", false)
        setContent {
            var phase by remember { mutableStateOf(Scene.Red) }
            val frame = remember { mutableIntStateOf(0) }
            var old by remember { mutableStateOf(paired) }
            val reference = rememberReference()
            val current = rememberRuneBackdrop()
            val source = if (old) Modifier.referenceSource(reference) else Modifier.runeSource(current)
            val tint = Color.White.copy(alpha = if (phase == Scene.Tint) .45f + .18f * wave(frame.intValue) else .62f)
            val shape = if (phase == Scene.Square) RoundedCornerShape(0.dp) else CircleShape
            @Composable fun Modifier.lens(): Modifier = if (old) {
                referenceGlass(reference.takeUnless { phase == Scene.Fallback }, shape, tint, Color.Gray)
            } else {
                runeGlass(current.takeUnless { phase == Scene.Fallback }, shape, tint, Color.Gray)
            }
            val collapse = Modifier.layout { measurable, constraints ->
                val shrink = if (phase == Scene.Resize) (wave(frame.intValue) + 1f) / 2f else 0f
                val compact = 46.dp.roundToPx()
                val width = (constraints.maxWidth * (1f - shrink) + compact * shrink).roundToInt()
                val height = (constraints.maxHeight * (1f - shrink) + compact * shrink).roundToInt()
                val child = measurable.measure(Constraints.fixed(width, height))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    child.place(0, (constraints.maxHeight - height) / 2)
                }
            }
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().then(source).drawBehind {
                    if (phase == Scene.Red || phase == Scene.Blue) {
                        drawRect(if (phase == Scene.Red) Color.Red else Color.Blue)
                    } else {
                        drawRect(Color(0xFFEEEFFC))
                        val row = 64.dp.toPx()
                        val dy = if (phase == Scene.Scroll) frame.intValue * 4.dp.toPx() % (2 * row) else 0f
                        repeat((size.height / row).toInt() + 3) { i ->
                            val y = (i + .5f) * row - dy
                            drawCircle(if (i % 2 == 0) Color(0xFF4250FF) else Color(0xFFFF6060),
                                row * .34f, Offset(row * .5f, y))
                            repeat(3) { j ->
                                drawRect(Color(0xFF424662), Offset(row, y + (j - 1) * row * .17f),
                                    Size((size.width - row) * (.85f - j * .21f), row * .07f))
                            }
                        }
                    }
                })
                Row(Modifier.align(Alignment.BottomCenter).padding(14.dp).navigationBarsPadding()
                    .offset {
                        val rise = if (phase == Scene.Lift) 208.dp.toPx() * (1f + wave(frame.intValue)) / 2f else 0f
                        IntOffset(0, -rise.roundToInt())
                    }, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f).height(62.dp)
                        .onGloballyPositioned {
                            probe = it.positionInWindow() + Offset(it.size.width / 2f, it.size.height / 2f)
                        }
                        .then(collapse).lens())
                    Box(Modifier.size(62.dp).then(collapse).lens())
                }
            }
            LaunchedEffect(Unit) {
                delay(400)
                for (isOld in if (paired) listOf(true, false) else listOf(false)) {
                    old = isOld
                    phase = Scene.Red
                    delay(130)
                    val red = pixel()
                    phase = Scene.Blue
                    delay(130)
                    val blue = pixel()
                    val live = android.graphics.Color.red(red) > android.graphics.Color.blue(red) + 35 &&
                        android.graphics.Color.blue(blue) > android.graphics.Color.red(blue) + 35
                    Log.i(TAG, "old=$isOld live=$live")
                }
                if (paired) for (scene in Scene.entries.drop(2)) {
                    phase = scene
                    frame.intValue = 5
                    old = true
                    delay(150)
                    val a = pixels()
                    old = false
                    delay(150)
                    val b = pixels()
                    if (scene == Scene.Fallback) {
                        phase = Scene.Restored
                        delay(150)
                        val resumed = pixels()
                        phase = Scene.Fallback
                        delay(150)
                        Log.i(TAG, "fallback=${pixels().contentEquals(b)} resumed=${!resumed.contentEquals(b)}")
                    }
                    logPixelComparison(scene, a, b)
                }
                val workloads = listOf(Scene.Scroll, Scene.Lift, Scene.Tint, Scene.Resize).take(if (paired) 4 else 3)
                repeat(if (paired) 4 else 1) { trial ->
                    for ((index, scene) in workloads.withIndex()) {
                        val name = scene.name.lowercase()
                        repeat(if (paired) 2 else 1) { pass ->
                            old = paired && (trial + pass + index) % 2 == 0
                            phase = scene
                            repeat(if (paired) 36 else 90) { f -> withFrameNanos { frame.intValue = f } }
                            val times = LongArray(if (paired) PAIRED_FRAMES else FRAMES)
                            repeat(times.size) { f -> times[f] = withFrameNanos { frame.intValue = f; it } }
                            delay(if (paired) 85 else 250)
                            summarize(if (paired) "trial=$trial old=$old $name" else name, times)
                        }
                    }
                }
                Handler(stats.looper).post { Log.i(TAG, "complete") }
            }
        }
    }

    private fun logPixelComparison(scene: Scene, a: IntArray, b: IntArray) {
        check(a.size == b.size)
        var mismatches = 0
        var maxError = 0
        for (i in a.indices) if (a[i] != b[i]) {
            mismatches++
            for (shift in 0..24 step 8) {
                val before = a[i] shr shift and 255
                val after = b[i] shr shift and 255
                maxError = maxOf(maxError, kotlin.math.abs(before - after))
            }
        }
        Log.i(TAG, "check=${scene.ordinal} pixels=${a.size} mismatches=$mismatches max=$maxError")
    }

    private suspend fun pixel(): Int {
        val x = probe.x.toInt()
        val y = probe.y.toInt()
        return pixels(Rect(x, y, x + 1, y + 1)).single()
    }

    // Compare the app's lower half only. Captures stay in memory, outside timed sections.
    private suspend fun pixels(bounds: Rect = with(window.decorView) {
        Rect(0, height - height / 2, width, height)
    }): IntArray {
        val result = CompletableDeferred<IntArray>()
        val width = bounds.width()
        val height = bounds.height()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(window, bounds, bitmap, { status ->
            try {
                check(status == PixelCopy.SUCCESS) { "PixelCopy $status" }
                val values = IntArray(width * height)
                bitmap.getPixels(values, 0, width, 0, 0, width, height)
                result.complete(values)
            } catch (e: RuntimeException) {
                result.completeExceptionally(e)
            } finally {
                bitmap.recycle()
            }
        }, Handler(mainLooper))
        return result.await()
    }

    private fun summarize(name: String, times: LongArray) {
        Handler(stats.looper).post {
            val rows = reports.filter { it[0] in times.first()..times.last() }
            fun ms(column: Int, fraction: Double): Double {
                if (rows.isEmpty()) return -1.0
                val values = rows.map { it[column] }.sorted()
                return values[((values.size - 1) * fraction).roundToInt()] / 1e6
            }
            val rate = 1e9 * (times.size - 1) / (times.last() - times.first())
            Log.i(TAG, "$name frames=${rows.size} hz=$rate total50=${ms(1,.5)} total95=${ms(1,.95)} " +
                "gpu50=${ms(2,.5)} gpu95=${ms(2,.95)} draw50=${ms(3,.5)} draw95=${ms(3,.95)} " +
                "late=${rows.count { it[4] > 0 && it[1] > it[4] }} lost=${rows.sumOf { it[5] }}")
            reports.clear()
        }
    }

    override fun onPause() {
        Log.i(TAG, "interrupted")
        super.onPause()
    }

    override fun onDestroy() {
        window.removeOnFrameMetricsAvailableListener(listener)
        stats.quitSafely()
        super.onDestroy()
    }
}

private fun wave(frame: Int) = sin(frame * (Math.PI / 60.0)).toFloat()
