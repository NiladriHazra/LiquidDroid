package dev.runedroid.gallery

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kyant.capsule.ContinuousRoundedRectangle
import dev.runedroid.compose.*
import dev.runedroid.liquid.ButtonStyle
import dev.runedroid.liquid.GlassAppearance
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.GlassAppearance as SourceAppearance
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.GlasmioSlider
import io.github.neoruaa.glasmio.ui.GlasmioStepper
import io.github.neoruaa.glasmio.ui.GlasmioSwitch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * The two branches share the same device, source photo, typography, sizes and
 * density. Capture only the test window so a clock tick cannot change the score.
 * The direct branch bypasses every RuneDroid Compose entry point.
 */
@RunWith(AndroidJUnit4::class)
class MaterialParityTest {
    @get:Rule val ui = createComposeRule()

    private var direct by mutableStateOf(true)
    private var alternate by mutableStateOf(false)
    private var enabled by mutableStateOf(false)
    private var amount by mutableFloatStateOf(.52f)
    private var presses by mutableIntStateOf(0)
    private var count by mutableIntStateOf(2)
    private var selected by mutableIntStateOf(0)
    private val modes = listOf(0 to "Day", 1 to "Night")

    @Test fun light() = compare(false, false)
    @Test fun dark() = compare(true, false)
    @Test fun opaque() = compare(false, true)

    @Test fun heldLensesDrawAndCancelWithoutCommitting() {
        direct = false
        ui.setContent { Fixture(false, false) }
        for (name in listOf("switch", "slider", "primary")) {
            val node = ui.onNodeWithTag(name)
            val idle = frame()
            ui.mainClock.autoAdvance = false
            try {
                node.performTouchInput { down(center) }
                ui.mainClock.advanceTimeBy(180)
                val held = frame(0)
                val changed = idle.indices.count { distance(idle[it], held[it]) > 18 }
                Log.i("RuneParity", "$name changed pixels=$changed")
                assertTrue("$name was inert on touch", changed > 40)
            } finally {
                node.performTouchInput { cancel() }
                ui.mainClock.autoAdvance = true
            }
            val returned = frame()
            checkMatch("$name cancel", idle, returned)
        }
        ui.runOnIdle {
            assertEquals(0, presses)
            assertEquals(false, enabled)
            assertEquals(.52f, amount, .001f)
        }
    }

    private fun compare(dark: Boolean, solid: Boolean) {
        ui.setContent { Fixture(dark, solid) }
        val source = frame()
        ui.runOnIdle { direct = false }
        val actual = frame()
        checkMatch("rest", source, actual)
        ui.onNodeWithTag("switch").performTouchInput { click() }
        ui.onNodeWithTag("primary").performClick()
        ui.onNodeWithText("Night").performTouchInput { click() }
        ui.onNodeWithContentDescription("Increase count").performClick()
        ui.onNodeWithTag("slider").performTouchInput {
            swipe(center, centerRight - androidx.compose.ui.geometry.Offset(8f, 0f), 320)
        }
        ui.runOnIdle {
            assertTrue("No switch change", enabled)
            assertTrue("Slider did not track input", amount > .8f)
            assertEquals(1, presses)
            assertEquals(1, selected)
            assertEquals(3, count)
            alternate = true
        }
        val changed = frame()
        ui.runOnIdle { direct = true }
        val sourceAfter = frame()
        checkMatch("updated", sourceAfter, changed)
        // A stale or completely opaque layer would also pass if both renders
        // were black. Require a real response to a changed background.
        if (!solid) {
            val width = ui.onNodeWithTag("fixture").fetchSemanticsNode().size.width
            val y = (source.size / width) / 8
            val area = (y * width + width / 4)..(y * width + 3 * width / 4)
            val delta = area.map { index -> distance(actual[index], changed[index]) / 3.0 }.average()
            Log.i("RuneParity", "transmission delta=$delta")
            assertTrue("Backing layer did not change", delta > 2.0)
        }
    }

    private fun frame(advance: Long = 1_200): IntArray {
        ui.waitForIdle()
        if (advance > 0) ui.mainClock.advanceTimeBy(advance)
        ui.waitForIdle()
        val view = ui.onNodeWithTag("fixture").captureToImage().asAndroidBitmap()
        val bitmap = if (view.config == Bitmap.Config.HARDWARE) view.copy(Bitmap.Config.ARGB_8888, false) else view
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels
    }

    private fun distance(a: Int, b: Int) =
        abs((a and 255) - (b and 255)) + abs((a shr 8 and 255) - (b shr 8 and 255)) +
            abs((a shr 16 and 255) - (b shr 16 and 255))

    private fun checkMatch(label: String, source: IntArray, rendered: IntArray) {
        assertEquals(source.size, rendered.size)
        var error = 0L
        var outliers = 0
        for (index in source.indices) {
            val delta = distance(source[index], rendered[index])
            error += delta
            if (delta > 12) outliers++
        }
        val mean = error / (3.0 * source.size)
        val fraction = outliers.toDouble() / source.size
        Log.i("RuneParity", "$label mean=$mean outlierFraction=$fraction pixels=${source.size}")
        assertTrue("Mean RGB error $mean", mean <= .35)
        assertTrue("Different pixels $fraction", fraction <= .005)
    }

    @Composable private fun Photo() {
        val image = if (alternate) R.drawable.rune_pearl_light else R.drawable.lagoon
        Image(painterResource(image), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }

    @Composable private fun Fixture(dark: Boolean, solid: Boolean) {
        val size = Modifier.fillMaxWidth().heightIn(max = 600.dp).fillMaxHeight().testTag("fixture")
        if (direct) {
            GlasmioTheme(isDark = dark, appearance = SourceAppearance(reduceTransparency = solid)) {
                GlasmioBackdropHost(
                    sampledContentClipped = true, modifier = size,
                    sampledContent = { Photo() }, overlayContent = { Controls(true) },
                )
            }
        } else {
            val mode = if (dark) GlassAppearance.Dark else GlassAppearance.Light
            LiquidGlassHost(
                size, GlassSettings(mode, reducedTransparency = solid),
                backdrop = { Photo() },
            ) { Controls(false) }
        }
    }

    @Composable private fun Controls(source: Boolean) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (recipe in GlassRecipe.entries) {
                val panel = Modifier.fillMaxWidth().weight(1f)
                val title: @Composable BoxScope.() -> Unit = { Text(recipe.name, style = IosTypography.title2) }
                if (source) GlassSurface(
                    modifier = panel, material = recipe, shape = ContinuousRoundedRectangle(32.dp),
                    onClick = {}, content = title,
                ) else LiquidPane(panel, recipe, onClick = {}, content = title)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val track = Modifier.weight(1f).testTag("slider")
                val toggle = Modifier.testTag("switch")
                if (source) {
                    GlasmioSlider(amount, { amount = it }, track)
                    GlasmioSwitch(enabled, { enabled = it }, toggle)
                } else {
                    LiquidSlider(amount, { amount = it }, track)
                    LiquidSwitch(enabled, { enabled = it }, toggle)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val strip = Modifier.weight(1f).testTag("segments")
                if (source) {
                    GlasmioSegmentedControl(modes, selected, { selected = it }, strip)
                    GlasmioStepper(count, { count = it }, range = 1..3, increaseContentDescription = "Increase count")
                } else {
                    LiquidSegments(modes, selected, { selected = it }, strip)
                    LiquidStepper(count, { count = it }, range = 1..3, increaseContentDescription = "Increase count")
                }
            }
            for (style in listOf(ButtonStyle.Regular, ButtonStyle.Prominent)) {
                val primary = style == ButtonStyle.Prominent
                val button = Modifier.fillMaxWidth().testTag(if (primary) "primary" else "regular")
                val action = { presses += 1 }
                if (source) GlasmioButton(
                    onClick = action, modifier = button, size = GlassButtonSize.Large,
                    emphasis = if (primary) GlassEmphasis.Prominent else GlassEmphasis.Regular,
                ) { Text(style.name) }
                else LiquidButton(style.name, action, button, style)
            }
        }
    }
}
