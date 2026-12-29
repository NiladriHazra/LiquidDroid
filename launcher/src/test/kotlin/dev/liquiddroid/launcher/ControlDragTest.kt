package dev.liquiddroid.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import org.junit.Assert.*
import org.junit.Test

class ControlDragTest {
    private val finger = PointerId(1L)

    private fun up(id: PointerId = finger, consumed: Boolean = false) = PointerInputChange(
        id, 15L, Offset(0f, 200f), false, 12L, Offset(0f, 200f), true, consumed
    )

    @Test fun aConsumedUpIsACancellationAndAnotherFingerCannotFinishTheDrag() {
        val released = up()
        assertSame(released, listOf(released).activePointer(finger))
        assertNull(listOf(up(consumed = true)).activePointer(finger))
        assertNull(listOf(up(PointerId(2L))).activePointer(finger))
        assertNull(listOf(released, up(PointerId(2L))).activePointer(finger))
        assertNull(emptyList<PointerInputChange>().activePointer(finger))
    }

    private fun ControlDrag.settled(velocity: Float?): Pair<Boolean, Float> {
        var result: Pair<Boolean, Float>? = null
        finish(velocity) { open, speed -> result = open to speed }
        return checkNotNull(result)
    }

    @Test fun cancellingPastTheThresholdRestoresThePreviousTargetAndDropsVelocity() {
        val pull = ControlDrag(0f, false).apply { move(220f) }
        assertTrue(pull.settled(0f).first)
        assertEquals(false to 0f, pull.settled(null))
        val dismiss = ControlDrag(1f, true).apply { move(-220f) }
        assertFalse(dismiss.settled(0f).first)
        assertEquals(true to 0f, dismiss.settled(null))
    }

    @Test fun interruptedSettleKeepsItsDestinationOnCancelAndCanReverseOnRelease() {
        val opening = ControlDrag(.22f, true).apply { move(-180f) }
        assertEquals(true to 0f, opening.settled(null))
        val closing = ControlDrag(.88f, false).apply { move(180f) }
        assertEquals(false to 0f, closing.settled(null))
        assertTrue(opening.settled(900f).first)
        assertFalse(closing.settled(-900f).first)
        assertEquals(2400f / 340f, closing.settled(6000f).second, 1e-6f)
        assertEquals(0f, opening.settled(Float.NaN).second, 0f)
        closing.move(-34f)
        assertEquals(.90f, closing.progress, 1e-6f)
    }
}
