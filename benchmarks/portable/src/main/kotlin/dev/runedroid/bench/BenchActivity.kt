package dev.runedroid.bench

import android.graphics.Bitmap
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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.runedroid.portable.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TAG = "RuneBench"
private const val FRAMES = 240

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
        setContent {
            var phase by remember { mutableIntStateOf(0) }
            val frame = remember { mutableIntStateOf(0) }
            val backdrop = rememberRuneBackdrop()
            val tint = Color.White.copy(alpha = if (phase == 4) .45f + .18f * wave(frame.intValue) else .62f)
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().runeSource(backdrop).drawBehind {
                    if (phase < 2) {
                        drawRect(if (phase == 0) Color.Red else Color.Blue)
                    } else {
                        drawRect(Color(0xFFEEEFFC))
                        val row = 64.dp.toPx()
                        val dy = if (phase == 2) frame.intValue * 4.dp.toPx() % (2 * row) else 0f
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
                        val rise = if (phase == 3) 208.dp.toPx() * (1f + wave(frame.intValue)) / 2f else 0f
                        IntOffset(0, -rise.roundToInt())
                    }, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f).height(62.dp)
                        .onGloballyPositioned {
                            probe = it.positionInWindow() + Offset(it.size.width / 2f, it.size.height / 2f)
                        }
                        .runeGlass(backdrop, CircleShape, tint, Color.Gray))
                    Box(Modifier.size(62.dp).runeGlass(backdrop, CircleShape, tint, Color.Gray))
                }
            }
            LaunchedEffect(Unit) {
                delay(600)
                val red = pixel()
                phase = 1
                delay(250)
                val blue = pixel()
                val live = android.graphics.Color.red(red) > android.graphics.Color.blue(red) + 35 &&
                    android.graphics.Color.blue(blue) > android.graphics.Color.red(blue) + 35
                Log.i(TAG, "live=$live red=${red.toUInt().toString(16)} blue=${blue.toUInt().toString(16)}")
                for ((index, name) in listOf("scroll", "lift", "tint").withIndex()) {
                    phase = index + 2
                    repeat(90) { f -> withFrameNanos { frame.intValue = f } }
                    val times = LongArray(FRAMES)
                    repeat(FRAMES) { f -> times[f] = withFrameNanos { frame.intValue = f; it } }
                    delay(250)
                    summarize(name, times)
                }
                Log.i(TAG, "complete")
            }
        }
    }

    private suspend fun pixel(): Int {
        val result = CompletableDeferred<Int>()
        val bitmap = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(window, bitmap, { status ->
            if (status == PixelCopy.SUCCESS) result.complete(bitmap.getPixel(probe.x.toInt(), probe.y.toInt()))
            else result.completeExceptionally(IllegalStateException("PixelCopy $status"))
        }, Handler(mainLooper))
        return try { result.await() } finally { bitmap.recycle() }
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

    override fun onDestroy() {
        window.removeOnFrameMetricsAvailableListener(listener)
        stats.quitSafely()
        super.onDestroy()
    }
}

private fun wave(frame: Int) = sin(frame * (Math.PI / 60.0)).toFloat()
