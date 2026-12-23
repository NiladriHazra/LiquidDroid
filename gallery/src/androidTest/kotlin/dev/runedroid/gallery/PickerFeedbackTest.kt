package dev.runedroid.gallery

import android.icu.text.DateTimePatternGenerator
import android.icu.util.ULocale
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.liquiddroid.compose.GlassSettings
import dev.liquiddroid.compose.LiquidCalendar
import dev.liquiddroid.compose.LiquidColorPicker
import dev.liquiddroid.compose.LiquidGlassHost
import dev.liquiddroid.compose.LiquidSelect
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PickerFeedbackTest {
    @get:Rule val ui = createComposeRule()

    private val events = mutableListOf<HapticFeedbackType>()
    private val recorder = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
            events += hapticFeedbackType
        }
    }

    private fun expect(event: HapticFeedbackType? = null) {
        ui.runOnIdle {
            assertEquals(listOfNotNull(event), events)
            events.clear()
        }
    }

    @Test fun menuOpenAndChoiceAreTwoDistinctGestures() {
        var selected by mutableStateOf("Speaker")
        var feedback by mutableStateOf(true)
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides recorder) {
                LiquidGlassHost(Color.White, Modifier.fillMaxSize(), GlassSettings(haptics = feedback)) {
                    LiquidSelect(selected, listOf("Speaker", "Headphones"), { selected = it }, label = { it })
                }
            }
        }
        ui.onNodeWithText("Speaker").performClick()
        expect(HapticFeedbackType.VirtualKey)
        ui.onNodeWithText("Headphones").performClick()
        expect(HapticFeedbackType.SegmentTick)
        ui.runOnIdle {
            assertEquals("Headphones", selected)
            feedback = false
        }
        ui.onNodeWithText("Headphones").performClick()
        expect()
    }

    @Test fun calendarHeaderTapsAndAcceptedMonthChangesEachPulseOnce() {
        val date = LocalDate.of(2026, 2, 1)
        var month by mutableStateOf(YearMonth.from(date))
        var accept = false
        var enabled by mutableStateOf(true)
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides recorder) {
                LiquidGlassHost(Color.White, Modifier.fillMaxSize(), GlassSettings(haptics = enabled)) {
                    LiquidCalendar(
                        date, {}, locale = Locale.US, visibleMonth = month,
                        onVisibleMonthChange = { if (accept) month = it },
                    )
                }
            }
        }
        ui.onNodeWithText("February 2026").performClick()
        expect(HapticFeedbackType.VirtualKey)
        val label = DateTimePatternGenerator.getInstance(ULocale.forLocale(Locale.US))
            .getAppendItemName(DateTimePatternGenerator.MONTH)
        val wheel = ui.onNodeWithContentDescription(label)
        wheel.performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        expect()
        ui.runOnIdle { accept = true }
        wheel.performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        expect(HapticFeedbackType.SegmentFrequentTick)
        ui.runOnIdle { month = YearMonth.of(2026, 4) }
        expect()
        ui.onNodeWithText("April 2026").performClick()
        expect(HapticFeedbackType.VirtualKey)
        ui.runOnIdle { enabled = false }
        ui.onNodeWithText("April 2026").performClick()
        expect()
    }

    @Test fun onlyAcceptedUserDismissalsOfTheColorSheetPulse() {
        var visible by mutableStateOf(true)
        var accept = false
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides recorder) {
                LiquidGlassHost(Color.White, Modifier.fillMaxSize()) {
                    LiquidColorPicker(visible, Color.Blue, {}, { if (accept) visible = false }, "Color")
                }
            }
        }
        val close = ui.onNodeWithContentDescription("Close")
        close.performClick()
        expect()
        ui.runOnIdle { accept = true }
        close.performClick()
        expect(HapticFeedbackType.SegmentTick)
        ui.runOnIdle { visible = true }
        expect()
        ui.runOnIdle { visible = false }
        expect()
    }
}
