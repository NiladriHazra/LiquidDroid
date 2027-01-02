package dev.liquiddroid.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class ForegroundTest {
    @Test fun opaqueLightAndDarkArtNeedOppositeSupport() {
        assertEquals(Foreground.Bright, foregroundTone(intArrayOf(-1, 0xffffd900.toInt(), 0xff000000.toInt())))
        assertEquals(Foreground.Dark, foregroundTone(intArrayOf(0xff043153.toInt(), 0xff335942.toInt(), -1)))
    }

    @Test fun shadowsAndEmptyPixelsCannotFillAnIcon() {
        val shadow = IntArray(250) { 0x7f000000 }
        assertEquals(Foreground.Unknown, foregroundTone(shadow))
        assertEquals(Foreground.Bright, foregroundTone(shadow + intArrayOf(-1)))
        assertEquals(Foreground.Unknown, foregroundTone(intArrayOf()))
    }
}
