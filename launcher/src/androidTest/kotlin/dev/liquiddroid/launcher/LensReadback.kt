package dev.liquiddroid.launcher

import android.app.Instrumentation
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.math.abs
import org.junit.Assert.assertTrue

internal fun report(message: String) {
    InstrumentationRegistry.getInstrumentation().sendStatus(2, Bundle().apply {
        putString(Instrumentation.REPORT_KEY_STREAMRESULT, "\nLiquid Home $message\n")
    })
}

// Read the real AGSL output, without capturing the desktop, installed applications or device UI.
@RequiresApi(33)
internal fun checkLensReadback() {
    val width = 192
    val height = 128
    val sample = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val base = 88
    sample.eraseColor(Color.rgb(base, base, base))
    val size = IntSize(width, height)
    val glass = Lenses(sample, size)
    val node = RenderNode("Glass measurement").apply { setPosition(0, 0, width, height) }
    val usage = HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT
    ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2, usage).use { reader ->
        val renderer = HardwareRenderer()
        try {
            renderer.setSurface(reader.surface)
            renderer.setContentRoot(node)
            fun draw(lens: Lenses, light: Illumination): Bitmap {
                val canvas = node.beginRecording()
                try {
                    lens.render(canvas, Offset.Zero, width.toFloat(), height.toFloat(), 38f,
                        .55f, light, 2f, .10f, GlassTheme.Crystal)
                } finally {
                    node.endRecording()
                }
                renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
                val deadline = SystemClock.elapsedRealtime() + 3000
                while (SystemClock.elapsedRealtime() < deadline) {
                    reader.acquireNextImage()?.use { image ->
                        requireNotNull(image.hardwareBuffer).use { buffer ->
                            val frame = requireNotNull(Bitmap.wrapHardwareBuffer(buffer, ColorSpace.get(ColorSpace.Named.SRGB)))
                            return requireNotNull(frame.copy(Bitmap.Config.ARGB_8888, false)).also { frame.recycle() }
                        }
                    }
                    SystemClock.sleep(10)
                }
                error("No hardware frame")
            }

            val rest = draw(glass, Illumination())
            val down = draw(glass, Illumination().apply {
                touch = Offset(96f, 8f)
                energy.snap(1f)
            })
            val neighbor = draw(glass, Illumination().apply {
                touch = Offset(384f, 64f)
                energy.snap(1f)
            })
            fun level(bitmap: Bitmap, y: Int) = Color.green(bitmap.getPixel(96, y))
            val face = level(rest, 64)
            val rim = (0..10).maxOf { level(rest, it) }
            val response = level(down, 64) - face
            val distant = level(neighbor, 64) - face
            val hue = abs(Color.red(rest.getPixel(96, 64)) - Color.blue(rest.getPixel(96, 64)))

            val steps = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            for (y in 0 until height) for (x in 0 until width) {
                steps.setPixel(x, y, if (x in 12..179) Color.WHITE else Color.BLACK)
            }
            val edge = draw(Lenses(steps, size), Illumination())
            val bend = Color.green(edge.getPixel(4, 64)) - Color.green(rest.getPixel(4, 64))
            report("shader neutral=$base face=$face hueSpread=$hue rim=$rim touchDelta=$response distantDelta=$distant edgeFold=$bend")
            assertTrue("Excess neutral veil or tint", abs(face - base) <= 5 && hue <= 1)
            assertTrue("Missing refraction at the curved edge", bend > 15)
            assertTrue("Missing specular rim", rim > face + 25)
            assertTrue("No localized light response", response > 3)
            assertTrue("Highlight bled outside its reach", abs(distant) <= 1)
        } finally {
            renderer.destroy()
        }
    }
}
