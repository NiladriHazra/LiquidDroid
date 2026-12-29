package dev.liquiddroid.daypack

import android.app.Instrumentation
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.math.abs
import org.junit.Assert.*

/** Emit numeric evidence from a synthetic test scene. No screen or user data leaves the emulator. */
internal fun report(message: String) {
    InstrumentationRegistry.getInstrumentation().sendStatus(2, Bundle().apply {
        putString(Instrumentation.REPORT_KEY_STREAMRESULT, "\nDaypack $message\n")
    })
}

internal fun assertLauncherIcon() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val pm = context.packageManager
    val main = requireNotNull(pm.getLaunchIntentForPackage(context.packageName))
    assertEquals(R.mipmap.daypack, pm.getActivityInfo(requireNotNull(main.component), 0).iconResource)
    val icon = pm.getActivityIcon(main) as AdaptiveIconDrawable
    fun verifyLayer(layer: Drawable, label: String) {
        val image = Bitmap.createBitmap(108, 108, Bitmap.Config.ARGB_8888)
        layer.setBounds(0, 0, 108, 108)
        layer.draw(Canvas(image))
        var opaque = 0
        var outside = 0
        for (y in 0..107) for (x in 0..107) {
            if ((image.getPixel(x, y) ushr 24) < 128) continue
            opaque++
            val dx = x + .5f - 54
            val dy = y + .5f - 54
            if (dx * dx + dy * dy > 33 * 33) outside++
        }
        assertTrue("$label has no recognizable silhouette", opaque in 900..2400)
        assertEquals("$label leaves Android's safe circle", 0, outside)
        report("$label opaque=$opaque outsideSafeCircle=$outside")
    }
    verifyLayer(icon.foreground, "foreground")
    if (Build.VERSION.SDK_INT >= 33) verifyLayer(requireNotNull(icon.monochrome), "monochrome")
}

// Compare equal-size crops of the same button. Avoid its corners, label and specular rim.
// An opaque button remains unchanged even when the lake below it turns from teal to plum.
internal fun interiorDelta(day: Bitmap, dusk: Bitmap): Double {
    assertEquals(day.width, dusk.width)
    assertEquals(day.height, dusk.height)
    var sum = 0L
    var channels = 0
    for (y in 0 until day.height) {
        val distance = abs((y + .5f) / day.height - .5f)
        if (distance !in 0.27f..0.36f) continue
        for (x in day.width / 4 until day.width * 3 / 4) {
            val a = day.getPixel(x, y)
            val b = dusk.getPixel(x, y)
            for (shift in 0..16 step 8) {
                sum += abs(((a ushr shift) and 255) - ((b ushr shift) and 255))
                channels++
            }
        }
    }
    assertTrue(channels > 0)
    return sum.toDouble() / channels
}
