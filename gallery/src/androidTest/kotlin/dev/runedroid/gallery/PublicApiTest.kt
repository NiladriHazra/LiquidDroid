package dev.runedroid.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.runedroid.compose.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Exercises a consumer screen without direct access to the backing UI modules. */
@RunWith(AndroidJUnit4::class)
class PublicApiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun disablingAnOpenWellDismissesThePickerAndDoesNotReopenIt() {
        var enabled by mutableStateOf(true)
        var color by mutableStateOf(Color.Blue)
        ui.setContent {
            LiquidGlassHost(
                modifier = Modifier.fillMaxSize(),
                backdrop = { Box(Modifier.fillMaxSize().background(Color.White)) },
            ) {
                LiquidColorWell(
                    color, { color = it }, "Accent color", Modifier.size(48.dp),
                    enabled = enabled, contentDescription = "Accent",
                )
            }
        }

        val well = ui.onNodeWithContentDescription("Accent")
        val title = ui.onAllNodesWithText("Accent color", useUnmergedTree = true)
        well.performClick()
        ui.waitUntil(10_000) { title.fetchSemanticsNodes().isNotEmpty() }
        ui.runOnIdle { enabled = false }
        ui.waitUntil(10_000) { title.fetchSemanticsNodes().isEmpty() }
        well.assertIsNotEnabled()
        ui.runOnIdle { enabled = true }
        well.assertIsEnabled()
        title.assertCountEquals(0)
    }

    @Test fun listScrollsBehindTheBarsAndStopsInsideTheirInsets() {
        ui.setContent {
            LiquidGlassTheme {
                LiquidScaffold(
                    topBar = {
                        LiquidPane(Modifier.fillMaxWidth().height(56.dp).testTag("top")) { Text("Library") }
                    },
                    bottomBar = {
                        LiquidPane(Modifier.fillMaxWidth().height(52.dp).testTag("bottom")) { Text("Actions") }
                    },
                ) { padding ->
                    LiquidListPage(contentPadding = padding) {
                        items(64) { index -> Text("Row $index", Modifier.fillMaxWidth().height(50.dp)) }
                    }
                }
            }
        }
        val first = ui.onNodeWithText("Row 0").assertIsDisplayed().getUnclippedBoundsInRoot()
        val top = ui.onNodeWithTag("top").getUnclippedBoundsInRoot()
        check(first.top >= top.bottom - 1.dp) { "First row under top bar" }
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(63)
        val last = ui.onNodeWithText("Row 63").assertIsDisplayed().getUnclippedBoundsInRoot()
        val bottom = ui.onNodeWithTag("bottom").getUnclippedBoundsInRoot()
        check(last.bottom <= bottom.top + 1.dp) { "Last row under bottom bar" }
    }
}
