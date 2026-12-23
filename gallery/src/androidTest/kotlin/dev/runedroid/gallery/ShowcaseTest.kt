package dev.runedroid.gallery

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.runedroid.gallery.components.Example
import dev.runedroid.gallery.components.directoryColumns
import dev.runedroid.gallery.components.directoryGroups
import dev.liquiddroid.liquid.GalleryExample
import org.junit.Assert.assertEquals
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

    @Test fun directoryCoversEveryDemoAndFindsControlsByName() {
        val pages = Page.entries.filter { it != Page.Catalog && it != Page.Search }
        val indexed = Example.entries.mapNotNull { it.page }
        assertEquals(pages.toSet(), indexed.toSet())
        assertEquals(pages.size, indexed.size)
        assertEquals(Example.entries.size, Example.entries.distinctBy { it.title }.size)
        assertEquals(listOf(Example.Rune), Example.matching("nATive   gpu"))
        assertEquals(listOf(Example.Presentations), Example.matching("bottom sheet"))
        assertEquals(listOf(Example.Materials), Example.matching("Regular Small"))
        assertEquals(listOf(Example.Controls), Example.matching("liquid glass switch"))
        assertEquals(listOf(Example.Presentations), Example.matching("Recording quality"))
        assertEquals(listOf(Example.Controls), Example.matching("head-tracking"))
        assertEquals(listOf(Example.Lists), Example.matching("pull to refresh"))
        val native = listOf(Example.Buttons, Example.Magnifier, Example.Morphing, Example.Study)
        assertEquals(GalleryExample.entries, Example.entries.mapNotNull { it.demo })
        assertEquals(emptyList<Example>(), Example.matching("!?"))
        assertEquals(Example.Buttons, Example.matching("buttons").first())
        assertEquals(listOf(Example.Settings), Example.matching("fps"))
        assertEquals(Example.Magnifier, Example.matching("magnifier").first())
        assertTrue(Example.matching("rune").containsAll(native))
        for (example in native) {
            assertEquals(example, Example.matching(example.title).first())
            example.open({ error("Native example routed to a tab") }, { assertEquals(example, it) })
        }
        assertEquals(emptyList<Example>(), Example.matching("toggle", titlesOnly = true))
        val browse = directoryGroups.flatMap { it.examples }
        assertEquals(Example.entries.toSet(), browse.toSet())
        assertEquals(Example.entries.size, browse.size)
        assertTrue(label("Pickers").fetchSemanticsNode().boundsInRoot.bottom <
            label("Live demos").fetchSemanticsNode().boundsInRoot.top)
        label("Rune gallery").assertIsDisplayed()
        label("Kotlin mixer").assertIsDisplayed()
        val field = visible(hasSetTextAction() and hasAnyAncestor(hasTestTag("Component directory")))
        field.tap()
        field.performTextInput("no such example")
        label("No results").assertIsDisplayed()
        field.performTextReplacement("toggle")
        label("Switches, sliders, segments and steppers").tap()
        icon("Spatial audio").assertIsDisplayed()
        icon("Back").tap()
        visible(hasSetTextAction() and hasText("toggle")).assertIsDisplayed()
        label("Switches, sliders, segments and steppers").assertIsDisplayed()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        label("Kotlin mixer").assertIsDisplayed()
        label("Rune gallery").assertIsDisplayed()
    }

    @Test fun searchOpensAFocusedPickerAndRestoresItsQueryAndSourceTab() {
        icon("Controls").tap()
        icon("Spatial audio").assertIsDisplayed()
        icon("Search").tap()
        visible(hasSetTextAction()).performTextInput("time picker")
        visible(hasText(Page.Time.detail) and hasAnyAncestor(hasTestTag("Search results"))).tap()
        visible(hasText("Wheels") or hasContentDescription("Wheels")).assertIsDisplayed()
        icon("Back").tap()
        visible(hasSetTextAction() and hasText("time picker")).assertIsDisplayed()
        label(Page.Time.detail).assertIsDisplayed()
        visible(hasContentDescription("Cancel") or hasText("Cancel")).tap()
        icon("Spatial audio").assertIsDisplayed()
    }

    @Test fun nestedPickerReturnsToTheOverviewBeforeBrowse() {
        openExample("Pickers")
        label("Date picker").tap()
        visible(hasText("Inline") or hasContentDescription("Inline")).assertIsDisplayed()
        ui.activityRule.scenario.recreate()
        visible(hasText("Inline") or hasContentDescription("Inline")).assertIsDisplayed()
        icon("Back").tap()
        label("Photo session").assertIsDisplayed()
        icon("Back").tap()
        visible(hasText(Page.Pickers.label) and hasAnyAncestor(hasTestTag("Component directory"))).assertIsDisplayed()
    }

    @Test fun sidebarRetainsPrimaryAndSecondaryKeywordMatchesExactlyOnce() {
        for (query in listOf("", "slider", "toggle", "blur", "transparency", "audio", "bottom sheet", "xyz")) {
            val (primary, other) = sidebarMatches(query, tabs)
            val found = primary.mapNotNull { tab -> Example.entries.singleOrNull { it.page == tab.key } } + other
            assertEquals(query, Example.matching(query).toSet(), found.toSet())
            assertEquals(query, found.size, found.distinct().size)
        }
        assertEquals(listOf(Page.Catalog), sidebarMatches("browse", tabs).first.map { it.key })
    }

    @Test fun directoryLayoutSurvivesRecreationAndKeepsTheSameDestinations() {
        icon("Show list").tap()
        try {
            val mixer = label("Kotlin mixer").fetchSemanticsNode().boundsInRoot
            val gallery = label("Rune gallery").fetchSemanticsNode().boundsInRoot
            assertTrue("List should put the mixer below the gallery", mixer.top >= gallery.bottom)
            ui.activityRule.scenario.recreate()
            icon("Show grid").assertIsDisplayed()
            label("Adaptive Glass").assertIsDisplayed()
        } finally {
            icon("Show grid").tap()
        }
        icon("Show list").assertIsDisplayed()
        label("Explore the native GPU renderer").assertIsDisplayed()
    }

    @Test fun materialButtonReleasesStayOnTheSameBackdrop() {
        icon("Materials").tap()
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
        val directory = hasTestTag("Component directory")
        val list = visible(directory and hasScrollToIndexAction())
        // Scroll by the grid's actual lazy key. Walking a full viewport at a time can
        // skip a short row between sections. Each heading starts a new set of rows.
        val columns = ui.runOnUiThread {
            val config = ui.activity.resources.configuration
            directoryColumns(config.screenWidthDp, config.fontScale)
        }
        val row = directoryGroups.flatMap { it.examples.chunked(columns) }
            .single { entries -> entries.any { it.title == title } }
        list.performScrollToKey(row.first())
        visible(hasText(title) and hasAnyAncestor(directory)).assertIsDisplayed().tap()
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
        icon("Materials").tap()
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
        // The text enters the popup while the menu is still scaling from the bubble.
        // Touch the enabled action row once the window and spring are settled.
        label("Pin").assertIsDisplayed()
        ui.waitForIdle()
        visible(hasClickAction() and isEnabled() and hasAnyDescendant(hasText("Pin"))).tap()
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

    @Test fun fpsSwitchIsOptionalAndSurvivesRecreation() {
        assertEquals(120, sampledFps(60, 500))
        assertEquals(48, sampledFps(36, 750))
        assertEquals(null, sampledFps(0, 500))
        assertEquals(null, sampledFps(10, 0))
        assertEquals(false, GalleryOptions().showFps)
        icon("Settings").tap()
        icon("Show FPS").assertIsOff().tap()
        try {
            icon("Show FPS").assertIsOn()
            ui.activityRule.scenario.recreate()
            icon("Show FPS").assertIsOn()
        } finally {
            icon("Show FPS").tap()
        }
        icon("Show FPS").assertIsOff()
    }

    @Test fun gallerySheetAndAlertReturnToTheSamePage() {
        openExample("Presentations")
        label("Input").tap()
        label("Audio input").assertIsDisplayed()
        label("USB").tap()
        label("USB").assertIsDisplayed()
        label("Reset preset").tap()
        label("Reset preset?").assertIsDisplayed()
        label("Cancel").tap()
        label("USB").assertIsDisplayed()
        icon("Back").tap()
        label("Presentations").assertIsDisplayed()
    }
}
