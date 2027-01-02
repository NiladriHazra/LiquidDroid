package dev.liquiddroid.launcher

import org.junit.Assert.*
import org.junit.Test

class OngoingTest {
    private fun event(
        value: Int = -1, total: Int = 0, pending: Boolean = false,
        chrono: Boolean = false, down: Boolean = false, time: Long = 0,
        category: String? = null, promoted: Boolean = false, active: Boolean = true
    ) = Ongoing.from(active, value, total, pending, chrono, down, time, category, promoted)

    @Test fun requireActiveAndSupportedStandardFields() {
        assertNull(event())
        assertNull(event(50, 100, active = false))
        assertNull(event(chrono = true, down = true, time = 4, promoted = true, active = false))
        assertNull(event(chrono = true, time = -1))
        assertNull(event(category = "msg"))
        assertEquals(Ongoing.State.Navigation, event(category = "navigation"))
        assertEquals(Ongoing.State.Call, event(category = "call"))
        assertEquals(Ongoing.State.Live, event(promoted = true))
    }

    @Test fun progressCannotWrapOrClaimCompletion() {
        assertNull(event(100, 100))
        assertNull(event(101, 100))
        assertNull(event(-1, 100))
        assertEquals(0, (event(0, 50) as Ongoing.Progress).percent)
        assertEquals(42, (event(21, 50) as Ongoing.Progress).percent)
        assertEquals(99, (event(Int.MAX_VALUE - 1, Int.MAX_VALUE) as Ongoing.Progress).percent)
        assertEquals(Ongoing.State.Working, event(0, 0, pending = true))
    }

    @Test fun realChronometersStopAtZeroAndTakePrecedenceOverStaticProgress() {
        val down = event(40, 100, chrono = true, down = true, time = 30_000) as Ongoing.Clock
        assertEquals(1L, down.duration(29_999))
        assertTrue(down.expired(30_000))
        assertEquals(0L, down.duration(36000))
        val up = event(chrono = true, time = 10_000) as Ongoing.Clock
        assertFalse(up.expired(90_000))
        assertEquals(0L, up.duration(1))
        assertEquals(15_000L, up.duration(25_000))
    }
}
