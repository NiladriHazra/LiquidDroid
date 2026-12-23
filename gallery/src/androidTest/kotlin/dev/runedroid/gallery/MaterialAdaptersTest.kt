package dev.runedroid.gallery

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.liquiddroid.compose.LiquidGlassHost
import dev.liquiddroid.compose.material3.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Consumer calls use a mix of positional arguments, named arguments and trailing content. */
@RunWith(AndroidJUnit4::class)
class MaterialAdaptersTest {
    @get:Rule val ui = createComposeRule()

    @Test fun aSwitchWithNoCallbackLeavesTheParentAsTheOnlyToggle() {
        var checked by mutableStateOf(false)
        var changes = 0
        ui.setContent {
            LiquidGlassHost(Color.White, Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().height(64.dp).testTag("row")
                        .toggleable(checked, role = Role.Switch) { checked = it; changes++ },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Sync automatically", Modifier.weight(1f))
                    Switch(checked, null, Modifier.testTag("indicator"))
                }
            }
        }
        val row = ui.onNodeWithTag("row")
        row.assertIsOff().assertTextEquals("Sync automatically").assertHasClickAction()
        ui.onNodeWithTag("indicator", useUnmergedTree = true)
            .assertHasNoClickAction().performTouchInput { click() }
        row.assertIsOn().performClick()
        row.assertIsOff()
        ui.runOnIdle { assertEquals(2, changes) }
    }

    @Test fun activeSwitchRespondsToTouchKeyboardAndAccessibilityAndHonorsDisabling() {
        var value by mutableStateOf(false)
        var enabled by mutableStateOf(true)
        var changes = 0
        ui.setContent {
            LiquidGlassHost(Color.White, Modifier.fillMaxSize()) {
                Switch(
                    checked = value, onCheckedChange = { value = it; changes++ }, enabled = enabled,
                    modifier = Modifier.semantics { contentDescription = "Updates" },
                )
            }
        }
        val switch = ui.onNodeWithContentDescription("Updates")
        switch.assertIsOff().performTouchInput { click() }
        switch.assertIsOn().performSemanticsAction(SemanticsActions.RequestFocus)
        switch.performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.Spacebar)
            keyUp(Key.CtrlLeft)
        }
        switch.assertIsOn()
        switch.performKeyInput { pressKey(Key.Spacebar) }
        switch.assertIsOff().performClick()
        switch.assertIsOn()
        ui.runOnIdle { enabled = false }
        switch.assertIsNotEnabled().performTouchInput { click() }
        switch.assertIsOn()
        ui.runOnIdle { assertEquals(3, changes) }
    }

    @Test fun sliderKeepsItsRealRangeInteriorStopsAndSingleCompletion() {
        var value by mutableFloatStateOf(-5f)
        var steps by mutableIntStateOf(3)
        var enabled by mutableStateOf(true)
        val values = mutableListOf<Float>()
        var finishes = 0
        val range = -10f..10f
        ui.setContent {
            LiquidGlassHost(Color.White, Modifier.fillMaxSize()) {
                Slider(
                    value, { values += it; value = it }, Modifier.testTag("level"),
                    enabled, range, steps, { finishes++ },
                )
            }
        }
        val level = ui.onNodeWithTag("level")
        fun adjust(target: Float) = level.performSemanticsAction(SemanticsActions.SetProgress) { it(target) }
        level.assertRangeInfoEquals(ProgressBarRangeInfo(-5f, range, 3))
        adjust(3.75f)
        level.assertRangeInfoEquals(ProgressBarRangeInfo(5f, range, 3))
        adjust(4.5f) // Same stop, no second callback or completion.
        ui.runOnIdle {
            assertEquals(listOf(5f), values)
            assertEquals(1, finishes)
            steps = 0
        }
        adjust(4.25f)
        level.assertRangeInfoEquals(ProgressBarRangeInfo(4.25f, range, 0))
        ui.runOnIdle { enabled = false }
        level.assertIsNotEnabled().performTouchInput { swipeLeft() }
        ui.runOnIdle {
            assertEquals(listOf(5f, 4.25f), values)
            assertEquals(2, finishes)
        }
    }

    @Test fun buttonsKeepRowScopeContentAndDisabledActionsStayQuiet() {
        val actions = mutableListOf<String>()
        ui.setContent {
            LiquidGlassHost(Color.White, Modifier.fillMaxSize()) {
                Column {
                    Button({ actions += "save" }, Modifier.width(168.dp).testTag("save"), true) {
                        Text("Save", Modifier.weight(1f))
                        Text("now", Modifier.align(Alignment.CenterVertically))
                    }
                    FilledTonalButton(onClick = { actions += "copy" }, content = { Text("Copy") })
                    OutlinedButton(onClick = { actions += "remove" }, enabled = false) { Text("Remove") }
                    TextButton({ actions += "edit" }) { Text("Edit") }
                    ElevatedButton({ actions += "new" }) { Text("New") }
                    Row {
                        FilledIconButton({ actions += "add" }) { Symbol("Add") }
                        OutlinedIconButton({ actions += "mute" }, enabled = false) { Symbol("Mute") }
                        FilledTonalIconButton(onClick = { actions += "star" }) { Symbol("Favorite") }
                    }
                }
            }
        }
        ui.onNodeWithTag("save").assertWidthIsEqualTo(168.dp).assertTextEquals("Save", "now").performClick()
        ui.onNodeWithText("Copy").performClick()
        ui.onNodeWithText("Remove").assertIsNotEnabled().performTouchInput { click() }
        ui.onNodeWithText("Edit").performClick()
        ui.onNodeWithText("New").performClick()
        ui.onNodeWithContentDescription("Add").performClick()
        ui.onNodeWithContentDescription("Mute").assertIsNotEnabled().performTouchInput { click() }
        ui.onNodeWithContentDescription("Favorite").performClick()
        ui.runOnIdle { assertEquals(listOf("save", "copy", "edit", "new", "add", "star"), actions) }
    }

    @Test fun individualImportsWorkUnderAnExistingMaterialTheme() {
        var opens = 0
        ui.setContent {
            MaterialTheme {
                Column {
                    Button({ opens++ }) { Text("Open") }
                    IconButton({ opens++ }, Modifier.size(52.dp)) { Symbol("Open details") }
                }
            }
        }
        ui.onNodeWithText("Open").assertHasClickAction().performClick()
        ui.onNodeWithContentDescription("Open details").assertHasClickAction().performClick()
        ui.runOnIdle { assertEquals(2, opens) }
    }

    @Composable
    private fun Symbol(name: String) {
        Box(Modifier.size(24.dp).semantics { contentDescription = name })
    }
}
