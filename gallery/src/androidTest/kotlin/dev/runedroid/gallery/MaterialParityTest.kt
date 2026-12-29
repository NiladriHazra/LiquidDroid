package dev.runedroid.gallery

import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kyant.capsule.ContinuousRoundedRectangle
import dev.liquiddroid.compose.*
import dev.liquiddroid.liquid.ButtonStyle
import dev.liquiddroid.liquid.GlassAppearance
import io.github.neoruaa.glasmio.core.GlasmioTheme as GlassTheme
import io.github.neoruaa.glasmio.core.GlassAppearance as SourceAppearance
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost as GlassBackdropHost
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.ui.GlasmioButton as GlassButton
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl as GlassSegmentedControl
import io.github.neoruaa.glasmio.ui.GlasmioSlider as GlassSlider
import io.github.neoruaa.glasmio.ui.GlasmioStepper as GlassStepper
import io.github.neoruaa.glasmio.ui.GlasmioSwitch as GlassSwitch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.time.TimeSource

/**
 * The two branches share the same device, source photo, typography, sizes and
 * density. Capture only the test window so a clock tick cannot change the score.
 * The direct branch bypasses every LiquidDroid Compose entry point.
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

    @Test fun contactAndScrubbingFollowTheSourceAtTheSameFrame() {
        ui.setContent { Fixture(false, false) }
        for (name in listOf("switch", "slider", "regular", "primary")) {
            // Remount the source for each gesture. Neither branch inherits a drag
            // velocity, a running indicator spring or a pressed interaction.
            ui.runOnIdle { direct = true; amount = .52f }
            val reference = sampleGesture(name)
            ui.runOnIdle { direct = false; amount = .52f }
            sampleGesture(name).forEachIndexed { index, frame ->
                checkMatch("$name ${if (index == 0) 64 else 176}ms", reference[index], frame)
            }
        }
        ui.runOnIdle {
            assertEquals(0, presses)
            assertEquals(false, enabled)
        }
    }

    private fun sampleGesture(name: String): List<IntArray> {
        val node = ui.onNodeWithTag(name)
        val resting = frame()
        ui.mainClock.autoAdvance = false
        try {
            node.performTouchInput { down(center) }
            val lifting = frame(64)
            if (name == "slider") {
                node.performTouchInput {
                    moveTo(percentOffset(.65f, .5f), 32)
                    moveTo(percentOffset(.80f, .5f), 32)
                }
            }
            val holding = frame(112)
            if (name == "slider") assertTrue("Thumb failed to follow drag", amount > .70f)
            val painted = holding.indices.count { distance(resting[it], holding[it]) > 18 }
            assertTrue("$name failed to respond", painted > 40)
            return listOf(lifting, holding)
        } finally {
            node.performTouchInput { cancel() }
            ui.mainClock.autoAdvance = true
            ui.waitForIdle()
        }
    }

    @Test fun aBackdropInheritsThemeAndFontUnlessOverridden() {
        val dark = GlassSettings(GlassAppearance.Dark, reducedTransparency = true)
        val light = GlassSettings(GlassAppearance.Light, reducedTransparency = false)
        var parent by mutableStateOf(dark)
        var font by mutableStateOf<FontFamily>(FontFamily.Monospace)
        val observed = mutableMapOf<String, Triple<Boolean, Boolean, FontFamily?>>()
        @Composable fun read(slot: String) {
            val value = Triple(GlassTheme.colors.isDark, GlassTheme.appearance.reduceTransparency,
                GlassTheme.typography.bodyLarge.fontFamily)
            SideEffect { observed[slot] = value }
        }
        ui.setContent {
            LiquidGlassTheme(parent, font) {
                Column {
                    LiquidGlassHost(Modifier.size(64.dp), backdrop = { read("background") }) { read("live") }
                    LiquidGlassHost(Color.White, Modifier.size(64.dp)) { read("color") }
                    LiquidGlassHost(Color.Black, Modifier.size(64.dp), settings = dark) { read("local") }
                    LiquidGlassHost(Color.Gray, Modifier.size(64.dp), font = FontFamily.Cursive) { read("font") }
                }
            }
        }
        fun verify(inherited: Boolean) = ui.runOnIdle {
            for (slot in listOf("background", "live", "color")) {
                assertEquals(slot, Triple(inherited, inherited, font), observed[slot])
            }
            assertEquals(Triple(true, true, font), observed["local"])
            assertEquals(Triple(inherited, inherited, FontFamily.Cursive), observed["font"])
        }
        verify(true)
        ui.runOnIdle { parent = light; font = FontFamily.Serif }
        verify(false)
    }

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
        // The minimum lift uses a monotonic clock. Advancing only the
        // synthetic Compose clock can compare a still-raised thumb
        // with a freshly mounted, resting source control.
        val release = TimeSource.Monotonic.markNow()
        ui.runOnIdle {
            assertTrue("No switch change", enabled)
            assertTrue("Slider did not track input", amount > .8f)
            assertEquals(1, presses)
            assertEquals(1, selected)
            assertEquals(3, count)
            alternate = true
        }
        ui.waitUntil(timeoutMillis = 2_000) { release.elapsedNow().inWholeMilliseconds >= 220 }
        ui.mainClock.advanceTimeByFrame()
        val changed = settledFrame()
        ui.runOnIdle { direct = true }
        val sourceAfter = settledFrame()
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

    private fun settledFrame(): IntArray {
        // Android can still have a compositor frame pending after Compose
        // goes idle. Settle each branch against itself before comparing.
        var pixels = frame()
        ui.waitUntil(timeoutMillis = 6_000) {
            val next = frame(240)
            val stable = next.contentEquals(pixels)
            pixels = next
            stable
        }
        return pixels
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
        // Allow two APKs to compare the fixture without exporting any screenshots.
        if (InstrumentationRegistry.getArguments().getString("frameDigest") == "true") {
            val bytes = java.nio.ByteBuffer.allocate(rendered.size * Int.SIZE_BYTES)
            bytes.asIntBuffer().put(rendered)
            val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes.array())
            val hex = hash.joinToString("") { "%02x".format(it) }
            InstrumentationRegistry.getInstrumentation().sendStatus(0, android.os.Bundle().apply {
                putString("stream", "\nLiquidPixels,$label,${rendered.size},$hex\n")
            })
        }
        if (mean > .35 || fraction > .005) {
            val width = ui.onNodeWithTag("fixture").fetchSemanticsNode().size.width
            val rect = Rect()
            for (i in source.indices) {
                if (distance(source[i], rendered[i]) <= 12) continue
                val x = i % width
                val y = i / width
                rect.union(x, y, x + 1, y + 1)
            }
            Log.e("RuneParity", "Mismatch in $rect at slider=$amount")
            val dir = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
            for ((name, pixels) in listOf("source" to source, "host" to rendered)) {
                val bitmap = Bitmap.createBitmap(pixels, width, pixels.size / width, Bitmap.Config.ARGB_8888)
                dir.resolve("parity-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
        }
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
            GlassTheme(isDark = dark, appearance = SourceAppearance(reduceTransparency = solid)) {
                GlassBackdropHost(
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
                    GlassSlider(amount, { amount = it }, track)
                    GlassSwitch(enabled, { enabled = it }, toggle)
                } else {
                    LiquidSlider(amount, { amount = it }, track)
                    LiquidSwitch(enabled, { enabled = it }, toggle)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val strip = Modifier.weight(1f).testTag("segments")
                if (source) {
                    GlassSegmentedControl(modes, selected, { selected = it }, strip)
                    GlassStepper(count, { count = it }, range = 1..3, increaseContentDescription = "Increase count")
                } else {
                    LiquidSegments(modes, selected, { selected = it }, strip)
                    LiquidStepper(count, { count = it }, range = 1..3, increaseContentDescription = "Increase count")
                }
            }
            for (style in listOf(ButtonStyle.Regular, ButtonStyle.Prominent)) {
                val primary = style == ButtonStyle.Prominent
                val button = Modifier.fillMaxWidth().testTag(if (primary) "primary" else "regular")
                val action = { presses += 1 }
                if (source) GlassButton(
                    onClick = action, modifier = button, size = GlassButtonSize.Large,
                    emphasis = if (primary) GlassEmphasis.Prominent else GlassEmphasis.Regular,
                ) { Text(style.name) }
                else LiquidButton(style.name, action, button, style)
            }
        }
    }
}
