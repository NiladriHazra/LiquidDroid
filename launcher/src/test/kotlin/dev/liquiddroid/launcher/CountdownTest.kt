package dev.liquiddroid.launcher

import org.junit.Assert.*
import org.junit.Test

class CountdownTest {
    @Test fun restoreTheSameDeadlineAndDoNotResumeAfterReboot() {
        for (minutes in Countdown.choices) {
            val timer = Countdown.begin(7300, minutes, 20)
            val restored = Countdown.restore(timer.encode(), 8300, 20)
            assertEquals(timer, restored)
            assertEquals(minutes * 60_000L - 1000, requireNotNull(restored).remaining(8300))
            assertNull(Countdown.restore(timer.encode(), 8300, 21))
            assertNull(Countdown.restore(timer.encode(), 8300, -1))
            assertNull(Countdown.restore(timer.encode(), 7299, 20))
            assertNull(Countdown.restore(timer.encode(), 7300 + timer.duration, 20))
            assertEquals(0, timer.remaining(Long.MAX_VALUE))
        }
    }

    @Test fun rejectUntrustedStorageAndInvalidDurations() {
        for (record in listOf("a", "-1,5,4", "10,20,4", "1,5,4,", "1,0,4", "1,5,-1", "1,5,4".repeat(100)))
            assertNull(Countdown.restore(record, 1200, 4))
        assertThrows(IllegalArgumentException::class.java) { Countdown.begin(10, Int.MAX_VALUE, 2) }
        assertThrows(IllegalArgumentException::class.java) { Countdown.begin(-1, 1, 2) }
    }

    @Test fun timerUsesElapsedTimeOnly() {
        val timer = LiveItem.Timer(Countdown.begin(1000, 1, 2))
        assertEquals(ActivityReadout("1:00", 1f), timer.readout(1000, 100000))
        assertEquals(ActivityReadout("0:30", .5f), timer.readout(31000, 0))
        assertEquals("0:01", timer.readout(60999, 8_000_000).text)
        assertEquals(ActivityReadout("0:00", 0f), timer.readout(61000, 0))
    }
}
