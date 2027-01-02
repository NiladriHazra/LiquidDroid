package dev.liquiddroid.launcher

import org.junit.Assert.*
import org.junit.Test

class AlertPolicyTest {
    private val apps = mapOf("a" to "a/101", "a.two" to "a.two/55")

    @Test fun noActivitiesByDefaultAndAnEmptySelectionIsNotAllApps() {
        val initial = AlertPolicy()
        assertFalse(initial.activities)
        assertFalse(initial.playback)
        assertTrue(initial.filter(emptyMap()).accepts("no-icon"))
        val selected = initial.copy(selectedOnly = true)
        assertFalse(selected.filter(apps).accepts("a"))
        assertFalse(selected.filter(apps).accepts("no-icon"))
    }

    @Test fun selectionRequiresAnExactCurrentInstallation() {
        val one = AlertPolicy(selectedOnly = true).select("a/101", true)
        assertTrue(one.filter(apps).accepts("a"))
        assertFalse(one.filter(apps).accepts("a.two"))
        assertFalse(one.filter(emptyMap()).accepts("a"))
        assertFalse(one.filter(mapOf("a" to "a/102")).accepts("a"))
        assertFalse(one.select("a/101", false).filter(apps).accepts("a"))
        assertTrue(one.copy(selectedOnly = false).filter(apps).accepts("a.two"))
    }

    @Test fun reinstallationForgetAndTemporaryUnavailabilityAreDistinct() {
        val both = AlertPolicy(true, apps.values.toSet(), true, true, true)
        assertEquals(both, both.reconcile(emptyMap()))
        val onlyTwo = both.copy(selected = setOf("a.two/55"))
        assertEquals(onlyTwo, both.forget("a"))
        assertEquals(onlyTwo, both.reconcile(mapOf("a" to "a/102")))
        assertEquals(both, both.reconcile(apps))
    }
}
