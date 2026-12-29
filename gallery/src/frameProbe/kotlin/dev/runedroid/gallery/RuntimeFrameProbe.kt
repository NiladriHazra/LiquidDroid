package dev.runedroid.gallery

import android.animation.ValueAnimator
import android.os.Bundle
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.view.Choreographer
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.liquiddroid.compose.LiquidGlassTheme
import dev.liquiddroid.compose.LiquidSlider
import dev.liquiddroid.compose.LiquidSwitch
import dev.liquiddroid.liquid.GlassQuality
import dev.liquiddroid.liquid.LiquidDroid
import dev.liquiddroid.liquid.LiquidView
import dev.liquiddroid.liquid.liquidScene
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.render.Backdrop
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in real-clock probe. No test clock, FPS overlay or polling during idle windows. */
@RunWith(AndroidJUnit4::class)
class RuntimeFrameProbe {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val source = MovingSource()
    private var position by mutableIntStateOf(0)
    private var draws = 0
    private var native = false
    private var reduced = false
    private val presented = CountDownLatch(1)
    @Volatile private var renderError: String? = null

    /** A deterministic, changing source. Count actual downstream subscriptions and repaints. */
    private class MovingSource : Backdrop {
        private val readers = mutableSetOf<() -> Unit>()
        private var snapshot = emptyList<() -> Unit>()
        private var step by mutableIntStateOf(0)
        var samples = 0
        var notifications = 0
        val subscribers get() = readers.size
        val fill get() = Color(0xffccddee.toInt() + step % 16)
        fun advance() {
            step++
            notifications += snapshot.size
            snapshot.forEach { it() }
        }
        override val isCoordinatesDependent = false
        override fun observeSourceChanges(observer: () -> Unit): () -> Unit {
            readers.add(observer)
            snapshot = readers.toList()
            return { readers.remove(observer); snapshot = readers.toList() }
        }
        override fun DrawScope.drawBackdrop(
            density: Density, coordinates: LayoutCoordinates?, layerBlock: (GraphicsLayerScope.() -> Unit)?,
        ) {
            samples++
            drawRect(fill)
        }
    }

    @Composable private fun Fixture() {
        val step = position
        val checked = step % 32 >= 16
        val level = (step % 32) / 31f
        if (native) {
            // Leave the scene override off to exercise Rune's system preference handling.
            val scene = liquidScene("Controls", quality = GlassQuality.Full) {
                toggle(1, "Enable", checked) {}
                slider(2, "Level", level) {}
            }
            LiquidDroid(scene, Modifier.fillMaxSize(), onFirstFrame = { presented.countDown() },
                onRenderError = { renderError = it; presented.countDown() })
        } else LiquidGlassTheme {
            GlasmioBackdropProvider(source) {
                Column(Modifier.fillMaxSize().drawBehind { drawRect(source.fill) }.padding(40.dp)) {
                    LiquidSwitch(checked, {})
                    LiquidSlider(level, {})
                }
            }
        }
    }

    private data class Snapshot(
        val nanos: Long, val mainNanos: Long, val processMillis: Long, val draws: Int,
        val rune: Long, val samples: Int, val notifications: Int,
    )

    private fun snapshot() = Snapshot(
        SystemClock.elapsedRealtimeNanos(), Debug.threadCpuTimeNanos(), Process.getElapsedCpuTime(),
        draws, if (native) LiquidView.drawnFrameCount() else 0L, source.samples, source.notifications,
    )

    private fun report(name: String, start: Snapshot, end: Snapshot, gaps: LongArray = longArrayOf()) {
        gaps.sort()
        val p95 = if (gaps.isEmpty()) 0L else gaps[(gaps.size * 95 - 1) / 100]
        val row = listOf(
            "LiquidFrames", if (native) "rune" else "compose", reduced, name,
            end.nanos - start.nanos, end.mainNanos - start.mainNanos, end.processMillis - start.processMillis,
            end.draws - start.draws, end.rune - start.rune, end.samples - start.samples,
            end.notifications - start.notifications, source.subscribers, gaps.size, p95,
        ).joinToString(",")
        instrumentation.sendStatus(0, Bundle().apply { putString("stream", "\n$row\n") })
    }

    @Test fun frames() {
        val args = InstrumentationRegistry.getArguments()
        native = when (args.getString("renderer", "compose")) {
            "compose" -> false
            "rune" -> true
            else -> error("Expected compose or rune")
        }
        reduced = !ValueAnimator.areAnimatorsEnabled()
        if (native) LiquidView.preloadRenderer()
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.window.decorView.viewTreeObserver.addOnDrawListener(ViewTreeObserver.OnDrawListener {
                    draws++
                    if (!native) presented.countDown()
                })
                activity.setContent { Fixture() }
            }
            check(presented.await(60, TimeUnit.SECONDS)) { "No first frame" }
            check(renderError == null) { renderError.orEmpty() }
            fun read(): Snapshot {
                lateinit var value: Snapshot
                scenario.onActivity {
                    check(it.hasWindowFocus()) { "Gallery lost focus" }
                    value = snapshot()
                }
                return value
            }
            fun idle(name: String) {
                val lastChange = read()
                Thread.sleep(1500)
                val start = read()
                Thread.sleep(1500)
                val end = read()
                report("settle-$name", lastChange, start)
                report(name, start, end)
            }
            fun drive(name: String, frames: Int, change: () -> Unit) {
                val complete = CountDownLatch(1)
                val gaps = LongArray(frames)
                lateinit var start: Snapshot
                lateinit var end: Snapshot
                scenario.onActivity { activity ->
                    check(activity.hasWindowFocus())
                    val clock = Choreographer.getInstance()
                    clock.postFrameCallback(object : Choreographer.FrameCallback {
                        var index = 0
                        var previous = 0L
                        override fun doFrame(time: Long) {
                            if (index == 0) start = snapshot() else gaps[index - 1] = time - previous
                            if (index == frames) {
                                end = snapshot()
                                complete.countDown()
                                return
                            }
                            previous = time
                            index++
                            change()
                            clock.postFrameCallback(this)
                        }
                    })
                }
                check(complete.await(120, TimeUnit.SECONDS)) { "Incomplete $name" }
                check(renderError == null) { renderError.orEmpty() }
                read() // Require foreground ownership at both boundaries.
                report(name, start, end, gaps)
            }
            Thread.sleep(1000)
            drive("warm", 32) { position++ }
            idle("before")
            if (!native) drive("source", 96) { source.advance() }
            drive("controls", 96) { position++ }
            idle("after")
        }
    }
}
