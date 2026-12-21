package dev.runedroid.gallery

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Exercise the real launcher and the same retained tabs used by an installed app. */
@RunWith(AndroidJUnit4::class)
class ShowcaseTest {
    @get:Rule val ui = createAndroidComposeRule<GalleryActivity>()

    private fun visible(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        // Tabs can retain off-screen pages. Use the visible instance of a
        // label, never the order of the parked entries in the semantics tree.
        val nodes = ui.onAllNodes(matcher, useUnmergedTree = true)
        var visible: SemanticsNodeInteraction? = null
        ui.waitUntil(timeoutMillis = 15_000) {
            val indices = nodes.fetchSemanticsNodes(atLeastOneRootRequired = false).indices
            visible = indices.firstOrNull { nodes[it].isDisplayed() }?.let { nodes[it] }
            visible != null
        }
        return checkNotNull(visible)
    }

    private fun label(text: String) = visible(hasText(text))
    private fun icon(text: String) = visible(hasContentDescription(text))
    private fun SemanticsNodeInteraction.tap() = performTouchInput { click() }

    @Test fun materialButtonReleasesStayOnTheSameBackdrop() {
        val list = visible(hasScrollToIndexAction() and hasAnyDescendant(hasText("Regular Small")))
        list.performScrollToIndex(6)
        val origin = label("Glass Prominent").fetchSemanticsNode().boundsInRoot
        // Sample only the exposed margin, away from the toolbar and button glow.
        fun margin(): List<Int> {
            val frame = ui.onRoot().captureToImage().asAndroidBitmap()
            return (1..7).map { frame.getPixel(2, frame.height * (it + 3) / 14) }
        }
        val before = margin()
        for (name in listOf("Glass", "Glass Prominent")) {
            label(name).performTouchInput {
                down(center)
                advanceEventTime(180)
                up()
            }
            ui.waitForIdle()
            org.junit.Assert.assertEquals(origin, label("Glass Prominent").fetchSemanticsNode().boundsInRoot)
            org.junit.Assert.assertEquals(before, margin())
        }
    }

    private fun openExample(title: String) {
        icon("All components").tap()
        label("Rune gallery")
        ui.onNodeWithText(title, useUnmergedTree = true).performScrollTo()
        label(title).tap()
    }

    private fun windowGeometry(): String = ui.runOnUiThread {
        val window = ui.activity.window
        val root = window.decorView
        val content = root.findViewById<android.view.View>(android.R.id.content)
        val loc = IntArray(2)
        content.getLocationInWindow(loc)
        "window=${root.width}×${root.height} content=${content.width}×${content.height} " +
            "origin=${loc.contentToString()} insets=${root.rootWindowInsets?.getInsets(android.view.WindowInsets.Type.systemBars())}"
    }

    @Test fun adaptivePaneTracksAndRestoresItsPosition() {
        label("Adaptive Glass").tap()
        val surface = icon("Adaptive glass surface")
        val start = surface.fetchSemanticsNode().boundsInRoot.center
        surface.performTouchInput { swipe(center, center + Offset(0f, -height * .72f), 360) }
        ui.waitForIdle()
        val finish = surface.fetchSemanticsNode().boundsInRoot.center
        assertTrue("Surface did not follow finger", finish.y < start.y - 30f)
        val geometry = windowGeometry()
        ui.activityRule.scenario.recreate()
        val restored = icon("Adaptive glass surface")
        // Wait for a full-window layout before comparing the displacement.
        android.util.Log.i("RuneParity",
            "before $finish $geometry after ${restored.fetchSemanticsNode().boundsInRoot.center} ${windowGeometry()}")
        ui.waitUntil(timeoutMillis = 5_000) {
            windowGeometry() == geometry &&
                (finish - restored.fetchSemanticsNode().boundsInRoot.center).getDistance() < 4f
        }
        ui.waitForIdle()
        val after = restored.fetchSemanticsNode().boundsInRoot.center
        assertTrue("Pane moved after restoration ($finish -> $after)", (finish - after).getDistance() < 4f)
        org.junit.Assert.assertEquals(geometry, windowGeometry())
        icon("Back").tap()
        label("Regular Small").assertIsDisplayed()
    }

    @Test fun albumPagerSynchronizesTheScrubberAndRestoresSelection() {
        openExample("Indicators")
        val track = label("North Pier")
        track.performTouchInput {
            val span = ui.density.density * 115f
            swipe(center + Offset(span, 0f), center - Offset(span, 0f), 350)
        }
        label("Golden Hour").assertIsDisplayed()
        val selected = SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.StateDescription,
            "Track 5 of 16, Golden Hour",
        )
        visible(selected)
        ui.activityRule.scenario.recreate()
        label("Golden Hour").assertIsDisplayed()
        visible(selected)
    }

    @Test fun noteTextAndTitleSurviveRecreation() {
        openExample("Text Editing")
        icon("Title").performTextReplacement("Tide log")
        icon("Notes").performTextReplacement("Low tide\nHigh tide")
        label("18 characters").assertIsDisplayed()
        ui.activityRule.scenario.recreate()
        icon("Title").assertTextEquals("Tide log")
        icon("Notes").assertTextEquals("Low tide\nHigh tide")
    }

    @Test fun messageActionsFollowTheSelectedBubbleAndSurviveRecreation() {
        openExample("Messages")
        label("I saved a seat by the window.").performTouchInput { longClick() }
        label("Pin").tap()
        label("Pinned").assertIsDisplayed()
        icon("New message").performTextInput("See you there.")
        icon("Add to preview").tap()
        label("See you there.").assertIsDisplayed()
        ui.activityRule.scenario.recreate()
        label("Pinned").assertIsDisplayed()
        label("See you there.").assertIsDisplayed()
    }

    @Test fun hiddenPagesKeepValuesAndSearchReturnsToTheActiveTab() {
        icon("Controls").tap()
        val switch = icon("Spatial audio")
        switch.assertIsOn().tap()
        switch.assertIsOff()
        icon("Head tracking").assertIsNotEnabled()
        icon("Search").tap()
        visible(hasContentDescription("Cancel") or hasText("Cancel")).tap()
        icon("Spatial audio").assertIsOff()
        icon("Settings").tap()
        label("Reduce transparency").assertIsDisplayed()
        icon("Controls").tap()
        icon("Spatial audio").assertIsOff()
    }

    @Test fun gallerySheetAndAlertReturnToTheSamePage() {
        icon("All components").tap()
        label("Presentations").tap()
        label("Input").tap()
        label("Audio input").assertIsDisplayed()
        label("USB").tap()
        label("USB").assertIsDisplayed()
        label("Reset preset").tap()
        label("Reset preset?").assertIsDisplayed()
        label("Cancel").tap()
        label("USB").assertIsDisplayed()
        icon("Back").tap()
        label("Rune gallery").assertIsDisplayed()
    }
}
