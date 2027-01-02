package dev.liquiddroid.launcher

import org.junit.Assert.*
import org.junit.Test

class SavedStyleTest {
    private val flags = listOf(false, true)

    @Test fun temporaryConstraintsNeverEnterAPlanOrItsUndoSnapshot() {
        for (quiet in flags) for (solid in flags) {
            val before = SavedStyle(Preferences(quiet = quiet, solid = solid))
            for (onApply in flags) for (onUndo in flags) {
                val preview = plan("Minimal", before.preferences, emptyList()).style
                val display = preview.effective(onApply, onApply)
                assertEquals(quiet || onApply, display.quiet)
                assertEquals(solid || onApply, display.solid)
                val applied = checkNotNull(before.plan(before, preview))
                assertTrue(applied.preferences.minimal)
                assertEquals(quiet, applied.preferences.quiet)
                assertEquals(solid, applied.preferences.solid)
                val constrained = applied.preferences.effective(onUndo, onUndo)
                assertSame(applied, applied.edit(constrained, onUndo, onUndo))
                val restored = checkNotNull(applied.restore(applied))
                assertEquals(before.preferences, restored.preferences)
                assertNull(restored.undo)
                val rendered = restored.preferences.effective(onUndo, onUndo)
                assertEquals(quiet || onUndo, rendered.quiet)
                assertEquals(solid || onUndo, rendered.solid)
                assertEquals(before.preferences, restored.preferences.effective(false, false))
            }
        }
    }

    @Test fun staleUndoOrApplyCannotOverwriteAnIndependentEdit() {
        val original = SavedStyle(Preferences())
        val plan = original.preferences.copy(large = true)
        val active = checkNotNull(original.plan(original, plan))
        val edited = active.edit(plan.copy(labels = false), false, false)
        val identical = edited.edit(plan, false, false)
        for (current in listOf(edited, identical)) {
            assertNull(current.undo)
            assertNull(current.restore(active))
            assertNull(current.plan(original, plan))
        }
        assertNull(active.plan(active, plan))
        assertNull(active.restore(original))
    }

    @Test fun forcingOneFlagDoesNotDiscardTheOtherPreference() {
        val initial = SavedStyle(Preferences())
        val edit = initial.preferences.copy(quiet = true, solid = true)
        assertEquals(edit.copy(quiet = false), initial.edit(edit, true, false).preferences)
        assertEquals(edit.copy(solid = false), initial.edit(edit, false, true).preferences)
    }
}
