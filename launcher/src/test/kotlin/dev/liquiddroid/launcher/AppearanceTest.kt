package dev.liquiddroid.launcher

import org.junit.Assert.*
import org.junit.Test

class AppearanceTest {
    @Test fun requireAUniqueSameProfileCallerWithMatchingPackageUid() {
        val name = "example.reader"
        val owners = arrayOf(name)
        assertTrue(singleCaller(name, owners, true, 10101, 10101, null))
        assertFalse(singleCaller(null, owners, true, 10101, 10101, null))
        assertFalse(singleCaller(name, null, true, 10101, 10101, null))
        assertFalse(singleCaller("example.other", owners, true, 10101, 10101, null))
        assertFalse(singleCaller(name, owners, true, 10101, 10999, null))
        assertFalse(singleCaller(name, owners, false, 10101, 10101, null))
        assertFalse(singleCaller(name, owners + "example.other", true, 10101, 10101, null))
        assertFalse(singleCaller(name, owners, true, 10101, 10101, "example.shared"))
    }
}
