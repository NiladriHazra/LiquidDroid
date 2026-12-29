package dev.runedroid.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.liquiddroid.compose.GlassSettings
import dev.liquiddroid.compose.LiquidButton
import dev.liquiddroid.compose.LiquidGlassHost
import dev.liquiddroid.compose.LiquidSwitch
import dev.liquiddroid.compose.LiquidDroidApp
import dev.liquiddroid.compose.material3.Scaffold
import dev.liquiddroid.liquid.LocalRuneHapticsEnabled
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiquidDroidAppTest {
    @get:Rule val ui = createComposeRule()

    @Test fun opticalChangesUpdateReadersWithoutRecomposingUnrelatedContent() {
        var glass by mutableStateOf(GlassSettings())
        var unrelated = 0
        val received = mutableListOf<Pair<Boolean, Boolean>>()
        val fixed: @Composable () -> Unit = { SideEffect { unrelated++ } }
        val observer: @Composable () -> Unit = {
            val optical = LocalGlassAppearance.current
            SideEffect { received += optical.liquidGlassEnabled to optical.adaptiveColorScheme }
        }
        ui.setContent {
            LiquidDroidApp(settings = glass) {
                fixed()
                observer()
            }
        }
        val baseline = ui.runOnIdle {
            assertEquals(true to false, received.last())
            glass = glass.copy(refraction = false, adaptiveColor = true)
            unrelated
        }
        ui.runOnIdle {
            assertEquals(false to true, received.last())
            assertEquals(baseline, unrelated)
            glass = glass.copy(refraction = true)
        }
        ui.runOnIdle {
            assertEquals(true to true, received.last())
            assertEquals(baseline, unrelated)
        }
    }

    @Test fun scaffoldSlotsKeepStateWhileTheSurfaceAndTransparencyChange() {
        var reduced by mutableStateOf(false)
        var color by mutableStateOf(Color.White)
        val identities = arrayOfNulls<Any>(4)
        val surfaces = arrayOfNulls<Any>(4)
        var inherited: Any? = null
        var sampling = false
        @Composable fun Slot(index: Int) {
            val identity = remember { Any() }
            val surface = LocalGlassBackdrop.current
            val blur = LocalBlurBackdrop.current
            SideEffect {
                assertSame(surface, blur)
                identities[index] = identity
                surfaces[index] = surface
            }
            Box(Modifier.size(12.dp))
        }
        ui.setContent {
            LiquidDroidApp(settings = GlassSettings(reducedTransparency = reduced)) {
                val parent = LocalGlassBackdrop.current
                val enabled = LocalGlassAppearance.current.usesBackdrop
                SideEffect { inherited = parent; sampling = enabled }
                Scaffold(
                    containerColor = color,
                    topBar = { Slot(0) }, bottomBar = { Slot(1) },
                    snackbarHost = { Slot(2) }, floatingActionButton = { Slot(3) },
                ) { Box(Modifier.fillMaxSize()) }
            }
        }
        val initial = ui.runOnIdle { identities.copyOf() }
        assumeTrue("A system preference already disables glass sampling", sampling)
        assertTrue(initial.all { it != null })
        val first = surfaces.first()
        ui.runOnIdle { color = Color.Black.copy(alpha = .6f) }
        ui.runOnIdle { assertNotSame(first, surfaces.first()) }
        for (next in listOf(true, false, true, false)) {
            ui.runOnIdle { reduced = next }
            ui.runOnIdle {
                assertEquals(!next, sampling)
                for (i in initial.indices) {
                    assertSame(initial[i], identities[i])
                    if (next) assertSame(inherited, surfaces[i]) else assertNotSame(inherited, surfaces[i])
                }
            }
        }
    }

    @Test fun existingMaterialThemeAndScreenStateSurvivePaletteChanges() {
        val brand = lightColorScheme(primary = Color(0xff612172))
        val shape = RoundedCornerShape(19.dp)
        val type = Typography(bodyLarge = TextStyle(fontSize = 23.sp))
        var preserve by mutableStateOf(true)
        ui.setContent {
            MaterialTheme(colorScheme = brand, shapes = Shapes(small = shape), typography = type) {
                CompositionLocalProvider(
                    LocalContentColor provides Color.Magenta,
                    LocalTextStyle provides TextStyle(fontSize = 21.sp),
                ) {
                    LiquidDroidApp(preserveMaterialTheme = preserve) {
                        var count by remember { mutableIntStateOf(0) }
                        val primary = MaterialTheme.colorScheme.primary
                        val small = MaterialTheme.shapes.small
                        val body = MaterialTheme.typography.bodyLarge.fontSize
                        val tint = LocalContentColor.current
                        val text = LocalTextStyle.current.fontSize
                        SideEffect {
                            if (preserve) {
                                assertEquals(brand.primary, primary)
                                assertEquals(shape, small)
                                assertEquals(23.sp, body)
                                assertEquals(Color.Magenta, tint)
                                assertEquals(21.sp, text)
                            } else {
                                assertTrue(primary != brand.primary)
                                assertTrue(tint != Color.Magenta)
                            }
                        }
                        LiquidButton("Save $count", { count++ }, Modifier.testTag("save"))
                    }
                }
            }
        }
        val button = ui.onNodeWithTag("save")
        button.assertTextEquals("Save 0").performClick()
        ui.runOnIdle { preserve = false }
        button.assertTextEquals("Save 1").performClick()
        ui.runOnIdle { preserve = true }
        button.assertTextEquals("Save 2")
    }

    @Test fun acceptedTapsPulseOnceAndOptOutAlsoGatesStrongFeedback() {
        val events = mutableListOf<HapticFeedbackType>()
        val recorder = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                events += hapticFeedbackType
            }
        }
        var muted by mutableStateOf(false)
        var checked by mutableStateOf(false)
        var saves = 0
        var runeEnabled = false
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides recorder) {
                LiquidDroidApp(settings = GlassSettings(haptics = !muted), strongHaptics = muted) {
                    val active = LocalRuneHapticsEnabled.current
                    SideEffect { runeEnabled = active }
                    Column {
                        LiquidButton("Save", { saves++ }, Modifier.testTag("save"))
                        LiquidSwitch(checked, { checked = it }, Modifier.testTag("sync"))
                    }
                }
            }
        }
        val save = ui.onNodeWithTag("save")
        val sync = ui.onNodeWithTag("sync")
        save.performClick()
        sync.performClick()
        ui.runOnIdle {
            assertTrue(checked && runeEnabled)
            assertEquals(listOf(HapticFeedbackType.VirtualKey, HapticFeedbackType.ToggleOn), events)
            events.clear()
            muted = true
        }
        save.performClick()
        sync.performClick()
        ui.runOnIdle {
            assertEquals(2, saves)
            assertFalse(checked)
            assertFalse(runeEnabled)
            assertTrue(events.isEmpty())
        }
    }

    @Test fun aLiveHostTakesPrecedenceOverTheDefaultSurfaceInEitherNestingOrder() {
        ui.setContent {
            LiquidDroidApp {
                val surface = LocalGlassBackdrop.current
                val sheetSurface = LocalBlurBackdrop.current
                LiquidGlassHost(
                    modifier = Modifier.size(192.dp),
                    backdrop = { Box(Modifier.fillMaxSize().background(Color.Cyan)) },
                ) {
                    val live = LocalGlassBackdrop.current
                    val sheet = LocalBlurBackdrop.current
                    LiquidDroidApp {
                        val nested = LocalGlassBackdrop.current
                        val nestedSheet = LocalBlurBackdrop.current
                        SideEffect {
                            assertSame(surface, sheetSurface)
                            assertNotSame(surface, live)
                            assertNotSame(sheetSurface, sheet)
                            assertSame(live, nested)
                            assertSame(sheet, nestedSheet)
                        }
                        LiquidButton("Join", {}, Modifier.testTag("join"))
                    }
                }
            }
        }
        ui.onNodeWithTag("join").assertTextEquals("Join").performClick()
    }
}
