package dev.liquiddroid.launcher

import org.junit.Assert.*
import org.junit.Test

class PackDataTest {
    @Test fun acceptsOnlyLocalDrawableNames() {
        assertTrue(safeDrawable("example_home_27"))
        listOf(null, "", "android:drawable/a", "../file", "@drawable/pack", "12", "a".repeat(129))
            .forEach { assertFalse(safeDrawable(it)) }
    }

    @Test fun limitsDecompressedBytesAndPixelBounds() {
        assertEquals(64, ByteArray(64).inputStream().boundedBytes(64)?.size)
        assertNull(ByteArray(65).inputStream().boundedBytes(64))
        assertTrue(supportedRaster("image/webp", 1024, 192))
        assertTrue(supportedRaster("image/png", 72, 48))
        assertFalse(supportedRaster("image/png", 1025, 1))
        assertFalse(supportedRaster("image/png", -1, 0))
        assertFalse(supportedRaster("image/gif", 1, 1))
    }
}
