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
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.liquiddroid.compose.LiquidGlassHost
import dev.liquiddroid.compose.LiquidSwitch
import dev.liquiddroid.compose.material3.*
import dev.runedroid.gallery.components.SettingSwitch
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.emptyBackdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Consumer calls use a mix of positional arguments, named arguments and trailing content. */
@RunWith(AndroidJUnit4::class)
class MaterialAdaptersTest {
    @get:Rule val ui = createComposeRule()

    @Test fun hiddenNavigationLabelsRemainActionableAtTheKeyboardFocusTarget() {
        var selected by mutableIntStateOf(0)
        val requests = mutableListOf<Int>()
        lateinit var input: InputModeManager
        ui.setContent {
            input = LocalInputModeManager.current
            MaterialTheme {
                NavigationBar {
                    listOf("Browse", "Library", "Settings").forEachIndexed { index, name ->
                        NavigationBarItem(
                            selected = selected == index, enabled = index != 2,
                            onClick = { requests += index; selected = index },
                            icon = { Spacer(Modifier.size(24.dp)) },
                            label = { Text(name) }, alwaysShowLabel = false,
                        )
                    }
                }
            }
        }
        ui.onNodeWithText("Settings").assertIsNotEnabled()
        // Foundation selectable/toggleable controls take keyboard focus outside touch mode.
        ui.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        val library = ui.onNodeWithText("Library")
        library.assertIsNotSelected().performSemanticsAction(SemanticsActions.RequestFocus)
        library.assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        library.assertIsSelected()
        val browse = ui.onNodeWithText("Browse")
        browse.assertIsNotSelected().performTouchInput { click() }
        browse.assertIsSelected()
        ui.onNodeWithText("Settings").performTouchInput { click() }
        library.performClick()
        ui.runOnIdle { assertEquals(listOf(1, 0, 1), requests) }
    }

    @Test fun keyboardFocusChangesEachTargetVisiblyWithoutChangingSelection() {
        lateinit var input: InputModeManager
        ui.setContent {
            input = LocalInputModeManager.current
            MaterialTheme {
                Column {
                    LiquidSwitch(false, { error("Focus toggled the switch") }, Modifier.testTag("toggle"))
                    NavigationBar {
                        for (name in listOf("Browse", "Library")) {
                            NavigationBarItem(
                                selected = name == "Browse", onClick = { error("Focus selected a tab") },
                                icon = { Spacer(Modifier.size(24.dp)) }, label = { Text(name) },
                            )
                        }
                    }
                }
            }
        }
        ui.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        val toggle = ui.onNodeWithTag("toggle")
        val library = ui.onNodeWithText("Library")
        toggle.performSemanticsAction(SemanticsActions.RequestFocus)
        val focusedSwitch = toggle.assertIsFocused().captureToImage().asAndroidBitmap()
        val idleTab = library.assertIsNotFocused().captureToImage().asAndroidBitmap()
        library.performSemanticsAction(SemanticsActions.RequestFocus)
        val idleSwitch = toggle.assertIsNotFocused().assertIsOff().captureToImage().asAndroidBitmap()
        val focusedTab = library.assertIsFocused().assertIsNotSelected().captureToImage().asAndroidBitmap()
        assertFalse("No switch focus cue", focusedSwitch.sameAs(idleSwitch))
        assertFalse("No tab focus cue", idleTab.sameAs(focusedTab))
    }

    @Test fun sliderOnlyObservesLiveBackdropWhileTheThumbIsLifted() {
        var observers = 0
        val source = object : Backdrop by emptyBackdrop() {
            override fun observeSourceChanges(observer: () -> Unit): () -> Unit {
                observers++
                return { observers-- }
            }
        }
        var level by mutableFloatStateOf(.5f)
        ui.setContent {
            LiquidGlassHost(Color.White, Modifier.fillMaxSize()) {
                GlasmioBackdropProvider(source) {
                    Slider(level, { level = it }, Modifier.testTag("level"))
                }
            }
        }
        val slider = ui.onNodeWithTag("level")
        ui.runOnIdle { assertEquals(0, observers) }
        ui.mainClock.autoAdvance = false
        try {
            slider.performTouchInput { down(center); moveBy(center * .25f) }
            ui.mainClock.advanceTimeBy(240)
            ui.runOnIdle { assertTrue("Lifted thumb lost its backdrop", observers > 0) }
            slider.performTouchInput { cancel() }
            ui.mainClock.advanceTimeBy(1500)
        } finally {
            ui.mainClock.autoAdvance = true
        }
        ui.runOnIdle { assertEquals(0, observers) }
    }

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

    @Test fun standaloneAndRowSwitchesEachHaveOneKeyboardAndAccessibilityTarget() {
        var first by mutableStateOf(false)
        var second by mutableStateOf(true)
        var changes = 0
        lateinit var input: InputModeManager
        ui.setContent {
            input = LocalInputModeManager.current
            LiquidGlassHost(Color.White, Modifier.fillMaxSize()) {
                Column {
                    LiquidSwitch(first, { first = it; changes++ }, Modifier.semantics { contentDescription = "Audio" })
                    SettingSwitch("Refraction", second) { second = it; changes++ }
                }
            }
        }
        ui.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).assertCountEquals(2)
        ui.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        val audio = ui.onNodeWithContentDescription("Audio")
        audio.performSemanticsAction(SemanticsActions.RequestFocus)
        audio.performKeyInput { pressKey(Key.DirectionCenter) }
        audio.assertIsOn()
        val row = ui.onNodeWithContentDescription("Refraction")
        row.assertIsOn().performSemanticsAction(SemanticsActions.RequestFocus)
        row.assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        row.assertIsOff().performClick()
        row.assertIsOn()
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
