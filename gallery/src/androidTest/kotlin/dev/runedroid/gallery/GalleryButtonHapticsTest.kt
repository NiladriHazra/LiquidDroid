package dev.runedroid.gallery

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.liquiddroid.compose.GlassSettings
import dev.liquiddroid.compose.LiquidGlassHost
import dev.runedroid.gallery.components.IndicatorExamples
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GalleryButtonHapticsTest {
    @get:Rule val ui = createComposeRule()

    @Test fun emptyStateActionsPulseOnceAndRespectLiveOptOut() {
        var feedback by mutableStateOf(true)
        val events = mutableListOf<HapticFeedbackType>()
        val recorder = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                events += hapticFeedbackType
            }
        }
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides recorder) {
                LiquidGlassHost(Color.White, Modifier.fillMaxSize(), GlassSettings(haptics = feedback)) {
                    Column(Modifier.verticalScroll(rememberScrollState())) { IndicatorExamples() }
                }
            }
        }
        // Use the static search state so a slow device cannot race the loading timeout.
        val results = ui.onNodeWithText("No results")
        val clear = ui.onNodeWithText("Clear search")
        results.performScrollTo().performClick()
        clear.performScrollTo()
        ui.runOnIdle { events.clear() }
        clear.performClick()
        ui.onNodeWithText("Refresh").assertExists()
        ui.runOnIdle {
            assertEquals(listOf(HapticFeedbackType.VirtualKey), events)
            events.clear()
            feedback = false
        }
        results.performClick()
        clear.performClick()
        ui.onNodeWithText("Refresh").assertExists()
        ui.runOnIdle { assertEquals(emptyList<HapticFeedbackType>(), events) }
    }
}
