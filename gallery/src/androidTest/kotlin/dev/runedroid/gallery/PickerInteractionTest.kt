package dev.runedroid.gallery

import android.icu.text.DateTimePatternGenerator
import android.icu.text.MeasureFormat
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Exercise the installed gallery through its real directory and accessibility actions. */
@RunWith(AndroidJUnit4::class)
class PickerInteractionTest {
    @get:Rule val ui = createAndroidComposeRule<GalleryActivity>()
    private val locale get() = ui.activity.resources.configuration.locales[0]

    private fun visible(matcher: SemanticsMatcher, scroll: Boolean = false): SemanticsNodeInteraction {
        val candidates = ui.onAllNodes(matcher)
        var result: SemanticsNodeInteraction? = null
        ui.waitUntil(timeoutMillis = 10_000) {
            val indices = candidates.fetchSemanticsNodes(atLeastOneRootRequired = false).indices
            result = indices.firstOrNull { candidates[it].isDisplayed() }?.let { candidates[it] }
            if (result == null && scroll && indices.count() == 1) result = candidates[0]
            result != null
        }
        val node = checkNotNull(result)
        if (scroll && !node.isDisplayed()) node.performScrollTo()
        return node.assertIsDisplayed()
    }

    private fun open(page: Page) {
        visible(hasTestTag("Component directory")).performScrollToNode(hasText(page.label))
        action(page.label).performClick()
    }

    private fun action(name: String) = visible(
        hasClickAction() and (hasText(name) or hasContentDescription(name)), scroll = true,
    )

    private fun switchMode(from: String, to: String) {
        val current = action(from)
        // Narrow layouts and enlarged text replace the segmented control with a menu.
        if (current.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == null) {
            current.performClick()
        }
        action(to).performClick()
    }

    private fun adjust(name: String, value: Float) {
        visible(hasContentDescription(name) and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress), scroll = true)
            .performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(value)) }
    }

    private fun value(name: String): Float = visible(
        hasContentDescription(name) and SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
        scroll = true,
    ).fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current

    private fun day(date: LocalDate) = action(
        date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)),
    )

    @Test fun colorsSamplePhotoAndKeepEditedSwatchesAcrossVisits() {
        open(Page.Color)
        action("Grid").assertIsSelected()
        action("Eyedropper").performClick()
        val photoHeight = 100f * ui.activity.resources.displayMetrics.density
        val sampleArea = SemanticsMatcher("sampling area, excluding its toolbar button") {
            it.boundsInRoot.height > photoHeight && !it.config.contains(SemanticsActions.OnClick)
        }
        visible(hasContentDescription("Eyedropper") and sampleArea).performTouchInput { click() }
        ui.onAllNodes(hasContentDescription("Eyedropper") and sampleArea).assertCountEquals(0)
        action("Spectrum").performClick()
        visible(hasContentDescription("Spectrum") and sampleArea).performTouchInput { click() }
        action("Sliders").performClick()
        visible(hasContentDescription("Hex Color") and hasSetTextAction(), scroll = true)
            .performTextReplacement("1267AB")
        assertEquals(18f, value("Red"), 0f)
        assertEquals(103f, value("Green"), 0f)
        assertEquals(171f, value("Blue"), 0f)
        adjust("Opacity", .5f)
        action("Save color").performClick()
        action("#1267AB").assertIsSelected()
        action("Close").performClick()
        val edited = hasContentDescription("Change event color") and
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "#801267AB")
        visible(edited)
        ui.activityRule.scenario.recreate()
        visible(edited)
        ui.onAllNodes(hasContentDescription("Eyedropper")).assertCountEquals(0)
        action("Back").performClick()
        open(Page.Color)
        action("Grid").assertIsSelected()
        action("Sliders").performClick()
        action("#1267AB").assertIsSelected()
        action("#34C759").performClick()
        action("#1267AB").assertIsNotSelected().performClick()
        action("#1267AB").assertIsSelected()
    }

    @Test fun calendarKeepsMultipleDatesSeparateFromReverseRange() {
        open(Page.Calendar)
        val today = LocalDate.now()
        val first = today.withDayOfMonth(if (today.dayOfMonth == 8) 9 else 8)
        switchMode("Single", "Multiple")
        day(first).assertIsOff().performClick()
        day(first).assertIsOn()
        switchMode("Multiple", "Range")
        day(first.plusDays(3)).performClick()
        day(first).performClick()
        day(first.minusDays(1)).assertIsOff()
        day(first.plusDays(1)).assertIsOn()
        day(first.plusDays(3)).assertIsOn()
        action("Clear selection").performClick()
        day(first).assertIsOff()
        switchMode("Range", "Multiple")
        day(first).assertIsOn().performClick()
        day(first).assertIsOff()
    }

    @Test fun combinedDateAndTimeSharesOneSelectionAcrossStyles() {
        open(Page.DateTime)
        val minutes = DateTimePatternGenerator.getInstance(ULocale.forLocale(locale))
            .getAppendItemName(DateTimePatternGenerator.MINUTE)
        adjust(minutes, 17f)
        switchMode("Wheels", "Inline")
        val month = LocalDate.now().plusDays(1)
        val chosen = month.withDayOfMonth(if (month.dayOfMonth == 10) 11 else 10)
        day(chosen).performClick()
        day(chosen).assertIsSelected()
        switchMode("Inline", "Compact")
        action(chosen.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)))
        switchMode("Compact", "Wheels")
        assertEquals(17f, value(minutes), 0f)
    }

    private val clock = SemanticsMatcher("timer digits") { node ->
        val text = node.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text
        text != null && text.length == 5 && text[2] == ':' &&
            text.take(2).all(Char::isDigit) && text.takeLast(2).all(Char::isDigit)
    }

    private fun remainingSeconds(): Int {
        val digits = ui.onNode(clock).fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        return digits.take(2).toInt() * 60 + digits.takeLast(2).toInt()
    }

    @Test fun timerRestoresPausedValueAndResumesTheSameCountdown() {
        open(Page.Timer)
        val names = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE)
        val minutes = names.getUnitDisplayName(MeasureUnit.MINUTE)
        val seconds = names.getUnitDisplayName(MeasureUnit.SECOND)
        adjust(minutes, 2f)
        adjust(seconds, 30f)
        action("Start").performClick()
        action("Pause").performClick()
        action("Resume").assertIsEnabled()
        val paused = remainingSeconds()
        assertTrue(paused in 1..150)
        ui.activityRule.scenario.recreate()
        action("Resume").assertIsEnabled()
        assertEquals(paused, remainingSeconds())
        action("Resume").performClick()
        action("Pause").assertIsEnabled()
        // Wait for one real elapsed-clock boundary. Compose's animation clock does not drive this timer.
        ui.waitUntil(timeoutMillis = 4_000) { remainingSeconds() < paused }
        val running = remainingSeconds()
        ui.activityRule.scenario.recreate()
        action("Pause").assertIsEnabled()
        assertTrue(remainingSeconds() in 1..running)
        action("Cancel").performClick()
        assertEquals(2f, value(minutes), 0f)
        assertEquals(30f, value(seconds), 0f)
        action("Start").assertIsEnabled()
        visible(hasText("Recents"), scroll = true)
    }
}
