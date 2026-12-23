package dev.runedroid.gallery

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.liquiddroid.compose.LiquidTabHost
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiquidTabHostTest {
    @get:Rule val ui = createComposeRule()

    @Test fun interruptedTravelKeepsOnlyTheNewestPageInteractiveAndPreservesState() {
        val taps = mutableListOf<String>()
        var selected by mutableStateOf("First")
        ui.setContent {
            LiquidTabHost(selected, prepare = listOf("Last", "Middle")) { page, _ ->
                var count by remember { mutableIntStateOf(0) }
                Box(Modifier.fillMaxSize().clickable { count++; taps.add(page) }) {
                    Text("$page $count")
                }
            }
        }
        ui.onRoot().performTouchInput { click() }
        ui.onNodeWithText("First 1").assertIsDisplayed()
        ui.mainClock.autoAdvance = false
        try {
            for (next in listOf("Last", "Middle", "First", "Last")) {
                ui.runOnUiThread { selected = next }
                ui.mainClock.advanceTimeBy(48)
            }
            ui.onRoot().performTouchInput { click() }
            ui.mainClock.advanceTimeBy(1000)
        } finally {
            ui.mainClock.autoAdvance = true
        }
        ui.onNodeWithText("Last 1").assertIsDisplayed()
        ui.onNodeWithText("First 1").assertDoesNotExist()
        ui.onNodeWithText("Middle 0").assertDoesNotExist()
        ui.runOnIdle {
            assertEquals(listOf("First", "Last"), taps)
            selected = "First"
        }
        ui.onNodeWithText("First 1").assertIsDisplayed()
    }

    @Test fun aBlankDestinationDoesNotPassATapToTheExitingPage() {
        var selected by mutableStateOf(1)
        var leaked = false
        ui.setContent {
            LiquidTabHost(selected) { page, _ ->
                if (page == 1) Box(Modifier.fillMaxSize().clickable { leaked = true })
            }
        }
        ui.mainClock.autoAdvance = false
        try {
            ui.runOnUiThread { selected = 2 }
            ui.mainClock.advanceTimeBy(48)
            ui.onRoot().performTouchInput { click() }
            ui.mainClock.advanceTimeBy(1000)
        } finally {
            ui.mainClock.autoAdvance = true
        }
        ui.runOnIdle { assertEquals(false, leaked) }
    }
}
