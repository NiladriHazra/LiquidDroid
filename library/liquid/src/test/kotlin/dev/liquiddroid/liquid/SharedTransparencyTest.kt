package dev.liquiddroid.liquid

import org.junit.Assert.*
import org.junit.Test

class SharedTransparencyTest {
    private class Settings : TransparencySource {
        var registrations = 0
        var reads = 0
        var stops = 0
        var enabled = false
        var callback: (() -> Unit)? = null

        override fun reduced(): Boolean { reads++; return enabled }
        override fun observe(refresh: () -> Unit) {
            check(callback == null)
            registrations++
            callback = refresh
        }
        override fun stop() { stops++; callback = null }
    }

    @Test fun aListOfAdaptersSharesOneSubscriptionThroughScrollAndSettingsChanges() {
        val settings = Settings()
        val preference = SharedTransparency(settings)
        repeat(32) { preference.acquire() }
        repeat(200) {
            preference.release()
            preference.acquire()
        }
        assertEquals(1, settings.registrations)
        assertEquals(2, settings.reads)
        repeat(31) { preference.release() }
        assertEquals(0, settings.stops)
        settings.enabled = true
        settings.callback!!.invoke()
        assertTrue(preference.reduced)
        assertEquals(3, settings.reads)
        preference.release()
        assertEquals(1, settings.stops)
        assertNull(settings.callback)
    }

    @Test fun refreshesBeforeReturningFromIdleAndAgainIfSettingsChangeDuringRegistration() {
        val settings = Settings()
        val preference = SharedTransparency(settings)
        repeat(32) { preference.prepare() }
        assertEquals(1, settings.reads)
        settings.enabled = true
        preference.acquire()
        assertTrue(preference.reduced)
        preference.release()
        settings.enabled = false
        repeat(32) { preference.prepare() }
        assertEquals(3, settings.reads)
        assertFalse(preference.reduced)
        settings.enabled = true
        preference.acquire()
        assertTrue(preference.reduced)
        preference.release()
        assertEquals(2, settings.registrations)
        assertEquals(2, settings.stops)
    }
}
