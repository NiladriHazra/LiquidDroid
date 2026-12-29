package dev.liquiddroid.daypack

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** This test uses the installed provider, if present, with the production Activity and caller UID. */
@RunWith(AndroidJUnit4::class)
class ConsumerTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun installedProviderAndRecreation() {
        val choice = readHomeGlass(ui.activity.applicationContext)
        when (InstrumentationRegistry.getArguments().getString("expectHome")) {
            "absent" -> assertEquals(null, choice)
            "full", "selected" -> assertEquals(true, choice)
            "plain" -> assertEquals(false, choice)
        }
        val mode = if (choice == true) "glass" else "material"
        ui.waitUntil(timeoutMillis = 12_000) {
            ui.onAllNodesWithTag(mode).fetchSemanticsNodes().size == 1
        }
        ui.onNodeWithTag("trip").performTextReplacement("Alpine loop")
        ui.onNodeWithText("View list").performScrollTo().performClick()
        ui.onNodeWithText("Water bottle").performScrollTo().performClick()
        ui.activityRule.scenario.recreate()
        ui.waitUntil(timeoutMillis = 12_000) {
            ui.onAllNodesWithTag(mode).fetchSemanticsNodes().size == 1
        }
        ui.onNodeWithText("Alpine loop").assertExists()
        ui.onNodeWithText("Water bottle").assertIsOn()
    }
}
