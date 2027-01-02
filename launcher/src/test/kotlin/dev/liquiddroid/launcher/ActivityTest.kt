package dev.liquiddroid.launcher

import org.junit.Assert.*
import org.junit.Test

class ActivityTest {
    @Test fun releaseNeverCommitsCancelOrReversal() {
        for (sign in listOf(-1f, 1f)) for (axis in listOf(true, false)) {
            assertEquals(ActivityRelease.Restore, activityRelease(axis, sign * 140f, true))
            assertEquals(ActivityRelease.Restore, activityRelease(axis, sign * 31.9f, false))
            assertEquals(ActivityRelease.Restore, activityRelease(axis, Float.NaN, false))
        }
        assertEquals(ActivityRelease.Next, activityRelease(true, -32f, false))
        assertEquals(ActivityRelease.Previous, activityRelease(true, 32f, false))
        assertEquals(ActivityRelease.Expand, activityRelease(false, 32f, false))
        assertEquals(ActivityRelease.Collapse, activityRelease(false, -32f, false))
    }

    @Test fun reverseTheSameSpringDuringExpansionAndSettleExactlyOnce() {
        val spring = BoundedSpring()
        repeat(8) {
            spring.retarget(1f, .36f)
            repeat(4) { spring.advance(.016, 1f) }
            val contact = spring.value
            val speed = spring.speed
            spring.retarget(0f, .36f)
            assertEquals(contact, spring.value, 0f)
            assertEquals(speed, spring.speed, 0f)
            repeat(3) { spring.advance(.016, 1f) }
        }
        repeat(160) { spring.advance(.016, 1f) }
        assertFalse(spring.active)
        assertEquals(0f, spring.value, 0f)
        spring.retarget(1f, .36f)
        spring.advance(.016, 0f)
        assertEquals(1f, spring.value, 0f)
        assertFalse(spring.active)
    }

    @Test fun readoutUsesProviderFieldsAndNeverRoundsDownBeforeExpiry() {
        fun readout(task: Ongoing) = LiveItem.Posted(Alert("key", 1L, "app", "Title", "Body",
            false, false, task), null).readout(100, 29_999)
        assertEquals(ActivityReadout("42%", .42f), readout(Ongoing.Progress(21, 50)))
        assertEquals("0:01", readout(Ongoing.Clock(30_000, true)).text)
        assertEquals("0:29", readout(Ongoing.Clock(1, false)).text)
        assertEquals("Route", readout(Ongoing.State.Navigation).text)
        assertEquals("0:00", clockLabel(0, true))
        assertEquals("1:00:00", clockLabel(3_599_999, true))
    }
}
