package dev.liquiddroid.launcher

import org.junit.Assert.*
import org.junit.Test

class LockDraftTest {
    @Test fun returningFromPreviewTracksReleaseDirectionAndRejectsAccidentalTaps() {
        assertFalse(finishGlancePull(.02f, 4f))
        assertFalse(finishGlancePull(.09f, .4f))
        assertTrue(finishGlancePull(.09f, 1.6f))
        assertTrue(finishGlancePull(.24f, 0f))
        assertFalse(finishGlancePull(.38f, -1.45f))
    }

    @Test fun powerReadingUsesValidCapacityThenObservedState() {
        assertEquals("31%", chargeReading(31, 55, 110, true, true, false))
        assertEquals("50%", chargeReading(Int.MIN_VALUE, 55, 110, true, true, false))
        assertEquals("Charging", chargeReading(230, 55, 0, true, true, false))
        assertEquals("Plugged in", chargeReading(null, -1, 100, false, true, false))
        assertEquals("Saver on", chargeReading(-1, 199, 100, false, false, true))
        assertEquals("Saver off", chargeReading(null, null, null, false, false, false))
        assertEquals("Power settings", chargeReading(null, null, null, null, null, null))
    }

    @Test fun chargingClockRequiresAllFourConditions() {
        for (mask in 0..15) {
            val eligible = showsChargingClock(mask and 1 != 0, mask and 2 != 0, mask and 4 != 0, mask and 8 != 0)
            assertEquals(mask == 15, eligible)
        }
    }

    @Test fun previousDesignRestoresWithoutOptingIntoNewFeatures() {
        val raw = "v1|Pearl|Serif|Small|Bold|Mint|true|false|Alarm|Calendar|Files|true|true"
        val style = LockStyle.restore(raw)
        assertEquals(LockStyle(Sky.Pearl, ClockFont.Serif, ClockSize.Small, ClockWeight.Bold, ClockInk.Mint,
            contrast = true, depth = false, GlanceWidget.Alarm, Tool.Calendar, Tool.Files, true, true), style)
        assertEquals(style, LockStyle.restore(style.encode()))
        assertFalse(style.bedside)
        assertFalse(LockStyle.restore(raw + "|extra").counts)
    }

    @Test fun personalDataAndActionsAreIndependentOfLooks() {
        val original = LockStyle(counts = true, afterUnlock = true, contrast = true, bedside = true,
            left = Tool.Camera, right = Tool.Battery, leftVisible = false, widgets = GlanceWidget.Progress)
        LockLook.entries.forEach { look ->
            val next = look.applyTo(original)
            assertTrue(next.counts && next.afterUnlock && next.contrast && next.bedside)
            assertFalse(next.leftVisible)
            assertEquals(original.left, next.left)
            assertEquals(original.right, next.right)
            assertEquals(original.widgets, next.widgets)
            assertEquals(next, LockStyle.restore(next.encode()))
        }
    }

    @Test fun editsAreAtomicAndClosedCallbacksAreInert() {
        val draft = LockDraft(LockStyle())
        val committed = mutableListOf<LockStyle>()
        var closed = 0
        draft.change { copy(weight = ClockWeight.Bold) }
        draft.change { copy(position = ClockPosition.Low, date = LockDate.Hidden) }
        draft.undo()
        draft.change { copy(font = ClockFont.Narrow) }
        draft.finish(true, { committed += it }) { closed++ }
        draft.undo()
        draft.change { copy(counts = true) }
        draft.finish(true, { committed += it }) { closed++ }
        assertEquals(1, closed)
        assertEquals(LockStyle(font = ClockFont.Narrow, weight = ClockWeight.Bold), committed.single())
        assertEquals(committed.single(), draft.design)
    }

    @Test fun undoRevertsOneWholeSizeGestureAndDoneUsesLastMove() {
        val start = LockStyle(size = ClockSize.Small)
        val draft = LockDraft(start)
        draft.resize(ClockSize.Medium)
        draft.resize(ClockSize.Large)
        draft.resize(ClockSize.Medium)
        draft.endResize()
        draft.undo()
        assertEquals(start, draft.design)
        draft.resize(ClockSize.Large)
        draft.resize(ClockSize.Medium)
        draft.finish(true, { assertEquals(start.copy(size = ClockSize.Medium), it) }) {}
        draft.resize(ClockSize.Small)
        assertEquals(ClockSize.Medium, draft.design.size)
    }

    @Test fun backDismissesOnlyTopLayerAndCancelNeverCommits() {
        val draft = LockDraft(LockStyle())
        draft.part = LockPart.Widgets
        draft.change { copy(widgets = GlanceWidget.Week) }
        draft.preview = true
        draft.back { fail("Preview discarded edits") }
        assertFalse(draft.preview)
        assertEquals(LockPart.Widgets, draft.part)
        draft.back { fail("Sheet dismissed editor") }
        assertNull(draft.part)
        draft.busy = true
        draft.finish(true, { fail("Saved incomplete photo") }) { fail("Closed on import") }
        draft.back { draft.finish(false, { fail("Cancel committed") }) {} }
        assertTrue(draft.finished)
        draft.change { copy(photo = "8".repeat(32), art = LockArt.Photo) }
        assertNull(draft.design.photo)
    }

    @Test fun wallpaperCanOnlyReferToAnAppOwnedId() {
        val key = "abc123af".repeat(4)
        val style = LockStyle(art = LockArt.Photo, photo = key)
        assertEquals(style, LockStyle.restore(style.encode()))
        for (unsafe in listOf("..", "/sdcard/secret", "content://provider", "8".repeat(33),
            "../" + "a".repeat(29), "z".repeat(32), "x|true", "")) {
            val result = LockStyle.restore(style.encode().replace(key, unsafe))
            assertEquals(LockArt.Gallery, result.art)
            assertNull(result.photo)
            assertFalse(result.bedside)
        }
        assertNull(style.selectWallpaper(Sky.Pearl).photo)
    }

    @Test fun shortcutExchangeAndAllNewOptionsSurviveRecreation() {
        val swapped = LockStyle().assign(true, Tool.Camera)
        assertEquals(Tool.Alarm, swapped.right)
        assertEquals(Tool.Camera, swapped.left)
        val hidden = swapped.assign(false, null)
        assertFalse(hidden.rightVisible)
        for (date in LockDate.entries) for (slot in ClockPosition.entries) for (widget in GlanceWidget.entries) {
            val style = hidden.copy(date = date, position = slot, widgets = widget)
            assertEquals(style, LockStyle.restore(style.encode()))
        }
    }
}
