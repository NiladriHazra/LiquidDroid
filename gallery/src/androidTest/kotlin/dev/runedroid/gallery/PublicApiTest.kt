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
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import dev.liquiddroid.compose.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Exercises a consumer screen without direct access to the backing UI modules. */
@RunWith(AndroidJUnit4::class)
class PublicApiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun aLoadingButtonKeepsItsNameAndReportsProgressWithoutATapTarget() {
        var custom by mutableStateOf(false)
        var loading by mutableStateOf(true)
        var count = 0
        ui.setContent {
            LiquidGlassHost(Color.White, Modifier.fillMaxSize()) {
                val label = if (custom) Modifier.semantics { contentDescription = "Save draft" } else Modifier
                LiquidButton("Save", { count++ }, label.testTag("save"), loading = loading)
            }
        }
        val save = ui.onNodeWithTag("save")
        save.assertTextEquals("Save").assertIsNotEnabled().assertHasNoClickAction()
            .assertRangeInfoEquals(ProgressBarRangeInfo.Indeterminate)
        save.performTouchInput { click() }
        ui.runOnIdle { check(count == 0); custom = true }
        save.assertTextEquals("Save").assertContentDescriptionEquals("Save draft")
        ui.runOnIdle { loading = false }
        save.assertIsEnabled().assertHasClickAction().performClick()
        ui.runOnIdle { check(count == 1) }
    }

    @Test fun aLongPressOnlyPaneSupportsTouchKeyboardAndTalkBackWithoutInventingATap() {
        var hits = 0
        var increment by mutableStateOf(1)
        ui.setContent {
            val step = increment
            LiquidGlassHost(Color.White, Modifier.fillMaxSize()) {
                LiquidPane(Modifier.size(128.dp).testTag("pane"), onLongClick = { hits += step }) {
                    Text("Details")
                }
            }
        }
        val pane = ui.onNodeWithTag("pane")
        pane.assertHasNoClickAction().performTouchInput { click() }
        pane.performTouchInput { down(center); cancel() }
        pane.performTouchInput {
            down(center)
            moveTo(center.copy(x = width * .85f))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 50L)
            up()
        }
        ui.runOnIdle { check(hits == 0) }
        pane.performTouchInput { longClick() }
        ui.runOnIdle { check(hits == 1); increment = 2 }
        pane.performSemanticsAction(SemanticsActions.OnLongClick)
        ui.runOnIdle { check(hits == 3) }
        pane.performSemanticsAction(SemanticsActions.RequestFocus)
        pane.performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.F10) } }
        ui.runOnIdle { check(hits == 5) }
    }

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

    @Test fun disablingASelectClosesItsMenuWithoutCommitting() {
        var enabled by mutableStateOf(true)
        var selected by mutableStateOf("Studio")
        ui.setContent {
            LiquidGlassHost(Color.White, Modifier.fillMaxSize()) {
                LiquidSelect(
                    selected, listOf("Studio", "Hall"), { selected = it },
                    label = { it }, enabled = enabled,
                )
            }
        }
        ui.onNodeWithText("Studio").performTouchInput { click() }
        val option = ui.onAllNodesWithText("Hall", useUnmergedTree = true)
        ui.waitUntil(10_000) { option.fetchSemanticsNodes().isNotEmpty() }
        ui.runOnIdle { enabled = false }
        ui.waitUntil(10_000) { option.fetchSemanticsNodes().isEmpty() }
        ui.runOnIdle { enabled = true }
        ui.onNodeWithText("Studio").assertIsDisplayed()
        option.assertCountEquals(0)
        ui.runOnIdle { check(selected == "Studio") }
    }

    @Test
    @SdkSuppress(minSdkVersion = 33)
    fun heldSliderInTheBarFollowsBodyColorWithoutSamplingItself() {
        var page by mutableStateOf(Color(0xffd74538))
        ui.setContent {
            LiquidGlassTheme {
                LiquidScaffold(topBar = {
                    LiquidSlider(.5f, {}, Modifier.fillMaxWidth().testTag("level"))
                }) {
                    Box(Modifier.fillMaxSize().background(page))
                }
            }
        }
        val slider = ui.onNodeWithTag("level")
        fun sample(): Float {
            ui.mainClock.advanceTimeBy(320)
            ui.waitForIdle()
            val pixels = slider.captureToImage().toPixelMap()
            // Inside the lifted thumb, between the top highlight and the rail.
            val color = pixels[pixels.width / 2, pixels.height / 3]
            return color.red - color.blue
        }
        ui.waitForIdle()
        ui.mainClock.autoAdvance = false
        try {
            slider.performTouchInput { down(center) }
            val warm = sample()
            ui.runOnIdle { page = Color(0xff3280e5) }
            val cool = sample()
            check(warm > .12f && cool < -.12f) { "Held lens did not follow the page. Red minus blue was $warm and $cool" }
        } finally {
            slider.performTouchInput { cancel() }
            ui.mainClock.autoAdvance = true
        }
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
