package dev.liquiddroid.launcher

import android.media.session.PlaybackState
import org.junit.Assert.*
import org.junit.Test

class PlaybackTest {
    @Test fun cancelledAndReversedScrubsRequireAFreshRelease() {
        val scrub = SeekGesture()
        scrub.begin()
        scrub.preview(.4f)
        scrub.preview(.9f)
        assertNull(scrub.finish())
        scrub.pointerUp()
        scrub.begin()
        scrub.preview(.6f)
        assertNull(scrub.finish())
        scrub.begin()
        scrub.preview(.8f)
        scrub.preview(.33f)
        scrub.pointerUp()
        assertEquals(.33f, requireNotNull(scrub.finish()), 0f)
        assertNull(scrub.finish())
        assertFalse(scrub.dragging)
    }

    private val active = Transport(PlaybackState.STATE_PLAYING,
        PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_SEEK_TO, 22000, 45000, 1000, 1.5f)

    @Test fun positionRespectsClockSpeedAndDuration() {
        assertEquals(25000L, active.at(3000))
        assertEquals(45000L, active.at(60000))
        assertEquals(22000L, active.at(200))
        assertEquals(22000L, active.copy(updated = 0).at(60000))
        assertEquals(0L, active.copy(speed = -2f).at(60000))
    }

    @Test fun liveAndUnknownPositionStayDistinctFromZero() {
        val live = active.copy(duration = -1)
        assertFalse(live.canSeek)
        assertEquals(110500L, live.at(60000))
        assertNull(active.copy(position = -1).at(2000))
        assertEquals("–:––", timelineLabel(null))
        assertEquals("0:00", timelineLabel(0))
        assertEquals("1:01:01", timelineLabel(3661000))
    }

    @Test fun clockSleepsAtBoundariesAndOnUnusablePositions() {
        assertTrue(active.movingAt(1500))
        assertFalse(active.movingAt(60000))
        assertTrue(active.copy(duration = -1).movingAt(60000))
        assertFalse(active.copy(updated = 0).movingAt(60000))
        assertFalse(active.copy(speed = Float.NaN).movingAt(1500))
        assertFalse(active.copy(speed = -2f).movingAt(60000))
        assertFalse(active.copy(position = -1).movingAt(60000))
        assertFalse(active.copy(status = PlaybackState.STATE_PAUSED).movingAt(1500))
        assertEquals(45000L, active.copy(speed = Float.MAX_VALUE).at(60000))
        assertEquals(45000L, active.copy(position = Long.MAX_VALUE).at(60000))
        assertEquals(0L, active.copy(speed = -Float.MAX_VALUE).at(60000))
    }

    @Test fun playbackCapabilitiesFollowSessionFlags() {
        assertTrue(active.pause && active.toggleEnabled && active.canSeek)
        val paused = active.copy(status = PlaybackState.STATE_PAUSED)
        assertFalse(paused.toggleEnabled)
        assertEquals(22000L, paused.at(9000))
        assertTrue(paused.copy(actions = PlaybackState.ACTION_PLAY_PAUSE).toggleEnabled)
        assertFalse(paused.copy(actions = 0).canSeek)
        assertFalse(active.copy(status = PlaybackState.STATE_BUFFERING).canSeek)
        assertFalse(active.copy(status = PlaybackState.STATE_ERROR).canSeek)
        assertEquals(0L, active.copy(status = PlaybackState.STATE_STOPPED).at(3000))
    }

    @Test fun playingOutranksPausedAndRetiredSessions() {
        val sessions = listOf(PlaybackState.STATE_STOPPED, PlaybackState.STATE_ERROR, PlaybackState.STATE_PAUSED,
            PlaybackState.STATE_BUFFERING, PlaybackState.STATE_PLAYING).map { active.copy(status = it) }
        assertEquals(sessions, sessions.reversed().sortedBy { it.rank })
    }
}
