package dev.runedroid.gallery

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.liquiddroid.compose.*
import dev.liquiddroid.liquid.LocalRuneHapticsEnabled
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Check platform feedback requests independently of the emulator's vibrator and user settings. */
@RunWith(AndroidJUnit4::class)
class LiquidHapticsTest {
    @get:Rule val ui = createComposeRule()

    private val events = mutableListOf<HapticFeedbackType>()
    private val recorder = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
            events += hapticFeedbackType
        }
    }

    private fun expect(expected: HapticFeedbackType? = null) {
        ui.runOnIdle {
            assertEquals(listOfNotNull(expected), events)
            events.clear()
        }
    }

    @Test fun repeatedRefractionChangesKeepOnePulsePerAcceptedTapWhileTheLensSettles() {
        var checked by mutableStateOf(true)
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides recorder) {
                LiquidGlassHost(
                    Color.White, Modifier.fillMaxSize(),
                    GlassSettings(refraction = checked, adaptiveColor = true),
                ) {
                    LiquidSwitch(checked, { checked = it }, Modifier.testTag("refraction"))
                }
            }
        }
        val knob = ui.onNodeWithTag("refraction")
        knob.assertIsOn()
        ui.mainClock.autoAdvance = false
        try {
            repeat(8) {
                knob.performTouchInput { click() }
                ui.mainClock.advanceTimeBy(96)
                if (it % 2 == 0) knob.assertIsOff() else knob.assertIsOn()
            }
        } finally {
            ui.mainClock.autoAdvance = true
        }
        ui.runOnIdle {
            assertTrue(checked)
            assertEquals(List(8) {
                if (it % 2 == 0) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn
            }, events)
        }
    }

    @Test fun volumeTicksOnlyAtAcceptedEndsAndRespectsLiveOptOut() {
        var level by mutableStateOf(.5f)
        var accept by mutableStateOf(true)
        var haptics by mutableStateOf(true)
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides recorder) {
                LiquidGlassHost(Color.White, Modifier.fillMaxSize(), GlassSettings(haptics = haptics)) {
                    LiquidVolumeSlider(level, { if (accept) level = it }, Modifier.fillMaxWidth().testTag("level"))
                }
            }
        }
        fun set(level: Float) {
            ui.onNodeWithTag("level").performSemanticsAction(SemanticsActions.SetProgress) { it(level) }
        }
        set(.6f)
        expect()
        set(1f)
        expect(HapticFeedbackType.SegmentTick)
        ui.runOnIdle { accept = false }
        set(0f)
        expect()
        ui.runOnIdle { accept = true }
        set(0f)
        expect(HapticFeedbackType.SegmentTick)
        ui.runOnIdle { haptics = false }
        set(1f)
        expect()
        ui.runOnIdle { assertEquals(1f, level, 0f) }
    }

    @Test fun namedIconWorksWithoutABackdropAndOnlyEnabledClicksPulse() {
        var clicks = 0
        var enabled by mutableStateOf(true)
        var haptics by mutableStateOf(true)
        var runeEnabled = false
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides recorder) {
                LiquidGlassTheme(GlassSettings(haptics = haptics)) {
                    val rune = LocalRuneHapticsEnabled.current
                    SideEffect { runeEnabled = rune }
                    LiquidIconButton(GlassSymbol.Play, "Play audio", enabled = enabled) { clicks++ }
                }
            }
        }

        val play = ui.onNodeWithContentDescription("Play audio")
        play.assertContentDescriptionEquals("Play audio").assertIsEnabled().assertHasClickAction().performClick()
        expect(HapticFeedbackType.VirtualKey)
        ui.runOnIdle {
            assertTrue(runeEnabled)
            assertEquals(1, clicks)
            haptics = false
        }
        play.performClick()
        expect()
        ui.runOnIdle {
            assertFalse(runeEnabled)
            assertEquals(2, clicks)
            haptics = true
            enabled = false
        }
        play.assertIsNotEnabled().performTouchInput { click() }
        expect()
        ui.runOnIdle { assertEquals(2, clicks) }
    }

    @Test fun acceptedChangesTickOnceAndIgnoredOrProgrammaticChangesStayQuiet() {
        var allow = false
        var checked by mutableStateOf(false)
        var selected by mutableStateOf(0)
        var count by mutableStateOf(0)
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides recorder) {
                LiquidGlassHost(Color.White, Modifier.fillMaxSize()) {
                    Column {
                        LiquidSwitch(checked, { if (allow) checked = it }, Modifier.testTag("power"))
                        LiquidSegments(
                            items = listOf(0 to "Near", 1 to "Far"),
                            selected = selected,
                            onSelected = { selected = it },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        LiquidStepper(count, { count = it }, range = 0..1)
                    }
                }
            }
        }

        val power = ui.onNodeWithTag("power")
        power.performClick()
        expect()
        ui.runOnIdle { allow = true }
        power.performClick()
        expect(HapticFeedbackType.ToggleOn)
        power.performClick()
        expect(HapticFeedbackType.ToggleOff)
        ui.runOnIdle { checked = true }
        expect()
        val far = ui.onNode(hasText("Far") and hasClickAction())
        far.performClick()
        expect(HapticFeedbackType.SegmentTick)
        far.performClick()
        expect()
        val increase = ui.onNodeWithContentDescription("Increase")
        increase.performClick()
        expect(HapticFeedbackType.SegmentFrequentTick)
        increase.assertIsNotEnabled().performTouchInput { click() }
        expect()
        ui.runOnIdle {
            assertEquals(1, selected)
            assertEquals(1, count)
        }
    }

    @Test fun existingWheelFeedbackHonorsLiveOptOutAndACalendarTapAddsOneTick() {
        var haptics by mutableStateOf(true)
        var date by mutableStateOf(LocalDate.of(2026, 2, 1))
        var row by mutableStateOf(0)
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides recorder) {
                LiquidGlassHost(Color.White, Modifier.fillMaxSize(), GlassSettings(haptics = haptics)) {
                    Column {
                        LiquidCalendar(date, { date = it }, Modifier.fillMaxWidth(), locale = Locale.US)
                        LiquidWheelPicker(
                            components = listOf(GlassWheelColumn(listOf("A", "B", "C"), row, "Letter")),
                            onSelectedRowChange = { _, next -> row = next },
                            visibleRowCount = 3,
                        )
                    }
                }
            }
        }

        val day = LocalDate.of(2026, 2, 2)
        val name = day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.US))
        val cell = ui.onNodeWithContentDescription(name)
        cell.performClick()
        expect(HapticFeedbackType.SegmentTick)
        cell.performClick()
        expect()

        val wheel = ui.onNodeWithContentDescription("Letter")
        wheel.performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
        expect(HapticFeedbackType.SegmentFrequentTick)
        ui.runOnIdle { haptics = false }
        wheel.performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        expect()
        ui.runOnIdle {
            assertEquals(2, row)
            assertEquals(day, date)
        }
    }

    @Test fun buttonTapAndLongPressHaveSeparateOwners() {
        var clicks = 0
        var holds = 0
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides recorder) {
                LiquidGlassHost(Color.White, Modifier.fillMaxSize()) {
                    Column {
                        LiquidButton("Open", { clicks++ })
                        LiquidPane(Modifier.size(96.dp).testTag("hold"), onLongClick = { holds++ }) {}
                    }
                }
            }
        }

        ui.onNodeWithText("Open").performClick()
        expect(HapticFeedbackType.VirtualKey)
        ui.onNodeWithTag("hold").performTouchInput { longClick() }
        expect(HapticFeedbackType.LongPress)
        ui.runOnIdle {
            assertEquals(1, clicks)
            assertEquals(1, holds)
        }
    }
}
