package dev.runedroid.gallery

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.core.view.descendants
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.kyant.capsule.ContinuousRoundedRectangle
import dev.runedroid.compose.GlassRecipe
import dev.runedroid.compose.GlassSettings
import dev.runedroid.compose.LiquidGlassHost
import dev.runedroid.compose.LiquidPane
import dev.runedroid.liquid.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/** Compare the actual SurfaceView with the same two Compose surfaces in one window.
 * Android 12 uses a different Compose fallback. The optical comparison needs RuntimeShader. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 33)
class NativeBackdropTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun light() = compare(GlassAppearance.Light)
    @Test fun dark() = compare(GlassAppearance.Dark)

    @Composable private fun Reference(tone: GlassAppearance) {
        val shade = if (tone == GlassAppearance.Dark) Color.Black else Color.White
        LiquidGlassHost(Modifier.fillMaxSize().testTag("photo"), GlassSettings(tone), backdrop = {
            Image(painterResource(R.drawable.lagoon), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to shade.copy(alpha = .76f), .14f to shade.copy(alpha = .56f),
                .25f to shade.copy(alpha = .04f), .94f to shade.copy(alpha = .04f),
                1f to shade.copy(alpha = .48f),
            )))
        }) {
            Column(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 18.dp)
                    .widthIn(max = 550.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Leading 67 pt, title line 42.5 pt and 16 pt to the first panel.
                Spacer(Modifier.height(111.5.dp))
                for (recipe in listOf(GlassRecipe.RegularLarge, GlassRecipe.Clear)) {
                    LiquidPane(
                        Modifier.fillMaxWidth().height(144.dp).testTag(recipe.name),
                        recipe, ContinuousRoundedRectangle(30.dp), onClick = {},
                    ) {}
                }
            }
        }
    }

    private fun compare(tone: GlassAppearance) {
        val config = ui.activity.resources.configuration
        // Compare the same composition. A folded layout or a larger font
        // moves the title and may put one pane offscreen.
        assumeTrue("Phone portrait, at least 320 × 640 dp at normal text scale",
            config.screenWidthDp >= 320 && config.screenHeightDp >= 640 &&
            config.screenWidthDp <= config.screenHeightDp && abs(config.fontScale - 1f) < .01f)
        val photo = ui.activity.resources.openRawResource(R.drawable.lagoon).use { GlassBackdrop.jpeg(it.readBytes()) }
        val scene = liquidScene("Materials", quality = GlassQuality.Full, appearance = tone) {
            surface(1, "Regular", SurfaceStyle.RegularLarge) {}
            surface(2, "Clear", SurfaceStyle.Clear) {}
        }.withBackdrop(photo)
        ui.runOnUiThread { ui.activity.enableEdgeToEdge() }
        var native by mutableStateOf(false)
        val presented = CountDownLatch(1)
        ui.setContent {
            if (native) RuneDroid(scene, Modifier.fillMaxSize(), onFirstFrame = { presented.countDown() })
            else Reference(tone)
        }
        ui.waitForIdle()
        val image = ui.onNodeWithTag("photo").captureToImage().asAndroidBitmap()
        val reference = image.copy(Bitmap.Config.ARGB_8888, false)
        val bounds = listOf(GlassRecipe.RegularLarge, GlassRecipe.Clear).associateWith {
            ui.onNodeWithTag(it.name).fetchSemanticsNode().boundsInRoot
        }
        ui.runOnIdle { native = true }
        ui.waitForIdle()
        assertTrue("Rune never presented", presented.await(15, TimeUnit.SECONDS))
        val view = ui.runOnUiThread {
            (ui.activity.window.decorView as android.view.ViewGroup).descendants.filterIsInstance<LiquidView>().single()
        }
        assertEquals(reference.width, view.width)
        assertEquals(reference.height, view.height)
        val actual = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val handler = Handler(Looper.getMainLooper())
        val sampleRow = (bounds.getValue(GlassRecipe.Clear).bottom + view.height * .08f).roundToInt()
        // The JPEG decoder can finish after the first presentation. Wait for
        // the actual photo below the panes, never a fixed number of frames.
        ui.waitUntil(timeoutMillis = 15_000) {
            val latch = CountDownLatch(1)
            var status = PixelCopy.ERROR_UNKNOWN
            PixelCopy.request(view, actual, { status = it; latch.countDown() }, handler)
            latch.await(2, TimeUnit.SECONDS) && status == PixelCopy.SUCCESS &&
                (1..7).map { x -> delta(reference, actual, view.width*x/8, sampleRow) }.average() < 24.0
        }
        for ((recipe, b) in bounds) {
            // Leave text and rounded corners out. Test edges separately so a
            // blurred rectangle can't hide a missing lens in the mean.
            val cx = b.center.x
            val cy = b.center.y
            val sums = LongArray(2)
            val counts = IntArray(2)
            for (y in b.top.roundToInt() until b.bottom.roundToInt()) {
                for (x in b.left.roundToInt() until b.right.roundToInt()) {
                    val u = abs(x + .5f - cx) / b.width
                    val v = abs(y + .5f - cy) / b.height
                    if ((u < .19f && v < .21f) || (u > .38f && v > .24f)) continue
                    val band = if (u > .43f || v > .34f) 1 else 0
                    sums[band] += delta(reference, actual, x, y).toLong()
                    counts[band]++
                }
            }
            val core = sums[0] / (3.0 * counts[0])
            val edge = sums[1] / (3.0 * counts[1])
            Log.i("RuneParity", "native $tone $recipe core=$core edge=$edge")
            assertTrue("$tone $recipe center $core edge $edge", core < 9.0 && edge < 14.0)
        }
    }

    private fun delta(reference: Bitmap, actual: Bitmap, x: Int, y: Int): Int {
        val a = reference.getPixel(x, y)
        val b = actual.getPixel(x, y)
        return abs((a and 255) - (b and 255)) + abs((a shr 8 and 255) - (b shr 8 and 255)) +
            abs((a shr 16 and 255) - (b shr 16 and 255))
    }
}
