package dev.runedroid.gallery

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.*
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.liquiddroid.compose.*
import dev.liquiddroid.liquid.GlassAppearance
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiquidDockTest {
    @get:Rule val ui = createComposeRule()

    private val tabs = listOf(
        LiquidDockItem(10, "主页", LiquidDockSymbol.House, selectedSymbol = LiquidDockSymbol.HouseFilled),
        LiquidDockItem(20, "已保存", LiquidDockSymbol.Star),
        LiquidDockItem(30, "音频", LiquidDockSymbol.Waveform),
        LiquidDockItem(40, "Prefs", LiquidDockSymbol.Gearshape, contentDescription = "设置"),
    )
    private val events = mutableListOf<HapticFeedbackType>()
    private val recorder = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
            events += hapticFeedbackType
        }
    }

    private fun item(name: String, role: Role = Role.Tab) = ui.onNode(
        hasContentDescription(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, role),
    )

    @Test fun interruptedTravelEndsAtTheLatestKeyAndSearchNeverOwnsSelection() {
        var selected by mutableIntStateOf(10)
        val requests = mutableListOf<Int>()
        val repeated = mutableListOf<Int>()
        var searches = 0
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides recorder) {
                LiquidDroidApp {
                    LiquidDock(
                        tabs, selected, onSelected = { requests += it; selected = it },
                        onReselect = { repeated += it }, onSearch = { searches++ },
                        searchContentDescription = "Find music",
                    )
                }
            }
        }
        item("主页").assertIsSelected()
        ui.mainClock.autoAdvance = false
        try {
            for (destination in listOf("设置", "主页", "音频", "设置")) {
                item(destination).performTouchInput { click() }
                ui.mainClock.advanceTimeBy(80)
                item(destination).assertIsSelected()
            }
            ui.mainClock.advanceTimeBy(1000)
        } finally {
            ui.mainClock.autoAdvance = true
        }
        item("设置").assertIsSelected().performClick()
        item("Find music", Role.Button).assertHasClickAction().performTouchInput { click() }
        item("设置").assertIsSelected()
        item("主页").assertIsNotSelected()
        ui.runOnIdle {
            assertEquals(listOf(40, 10, 30, 40), requests)
            assertEquals(listOf(40), repeated)
            assertEquals(1, searches)
            assertEquals(List(5) { HapticFeedbackType.SegmentTick } + HapticFeedbackType.VirtualKey, events)
        }
    }

    @Test fun disabledFeedbackRejectionsAndProgrammaticChangesAreQuiet() {
        var selected by mutableIntStateOf(10)
        var accept by mutableStateOf(false)
        var searches = 0
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides recorder) {
                val enabled = !accept
                val mode = if (enabled) GlassAppearance.Light else GlassAppearance.Dark
                LiquidDroidApp(GlassSettings(mode, reducedTransparency = !enabled, haptics = enabled)) {
                    LiquidDock(
                        tabs, selected, onSelected = { if (!enabled) selected = it },
                        onSearch = if (enabled) null else { { searches++ } },
                        windowInsets = WindowInsets(0),
                    )
                }
            }
        }
        item("搜索", Role.Button).assertDoesNotExist()
        item("设置").performClick()
        item("主页").assertIsSelected().performClick()
        ui.runOnIdle { selected = 20 }
        item("已保存").assertIsSelected()
        ui.runOnIdle { accept = true }
        item("音频").performClick()
        item("音频").assertIsSelected()
        item("搜索", Role.Button).performClick()
        ui.runOnIdle {
            assertEquals(1, searches)
            assertEquals(emptyList<HapticFeedbackType>(), events)
        }
    }

    @Test fun compactDockExpandsWithoutChangingDestination() {
        val compact = mutableFloatStateOf(1f)
        var actions = 0
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides recorder) {
                LiquidDock(
                    tabs, 20, onSelected = { actions++ }, onReselect = { actions++ },
                    compactProgress = compact, onExpand = { compact.floatValue = 0f },
                )
            }
        }
        item("已保存").assertIsSelected().performClick()
        item("设置").assertHasClickAction()
        item("已保存").assertIsSelected()
        ui.runOnIdle {
            assertEquals(0, actions)
            assertEquals(listOf(HapticFeedbackType.SegmentTick), events)
        }
    }
}
