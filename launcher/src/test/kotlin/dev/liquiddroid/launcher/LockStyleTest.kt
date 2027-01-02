package dev.liquiddroid.launcher

import org.junit.Assert.*
import org.junit.Test

class LockStyleTest {
    @Test fun allEditorChoicesSurviveRecreation() {
        for (sky in LockStyle.wallpapers) for (weight in ClockWeight.entries) {
            val design = LockStyle(sky, ClockFont.Serif, ClockSize.Small, weight, ClockInk.Mint,
                contrast = true, depth = false, GlanceWidget.Alarm, Tool.Calendar, Tool.Photos,
                counts = true, afterUnlock = true)
            assertEquals(design, LockStyle.restore(design.encode()))
            assertEquals(sky != Sky.Lagoon, design.hasRidge)
        }
    }

    @Test fun defaultsKeepPersonalInformationAndAutomaticDisplayOff() {
        for (saved in listOf(null, "true", "bad data", "x".repeat(2048), LockStyle().encode())) {
            assertEquals(LockStyle(), LockStyle.restore(saved))
            assertFalse(LockStyle.restore(saved).counts)
            assertFalse(LockStyle.restore(saved).afterUnlock)
        }
    }

    @Test fun malformedAppearanceCanNeverInjectArbitraryActions() {
        val input = "v1|Dusk|other|Huge|Thin|Snow|0|true|Battery|Notifications|Home|enabled|TRUE"
        val design = LockStyle.restore(input)
        assertEquals(Sky.Midnight, design.sky)
        assertEquals(Tool.Alarm, design.left)
        assertEquals(Tool.Camera, design.right)
        assertFalse(design.afterUnlock)
        assertFalse(design.counts)
    }
}
