package dev.liquiddroid.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class ForegroundTest {
    @Test fun opaqueLightAndDarkArtNeedOppositeSupport() {
        assertEquals(Foreground.Bright, iconLevels(intArrayOf(-1, 0xffffd900.toInt(), 0xff000000.toInt())).tone)
        assertEquals(Foreground.Dark, iconLevels(intArrayOf(0xff043153.toInt(), 0xff335942.toInt(), -1)).tone)
    }

    @Test fun levelsFollowActualDetailRatherThanShadowOrOneHotPixel() {
        val tones = IntArray(200) { if (it % 3 == 0) 0xffc8c8c8.toInt() else 0xffeeeeee.toInt() }
        val levels = iconLevels(tones + intArrayOf(-1, 0xff000000.toInt(), 0x7f040404))
        assertEquals(200, levels.low)
        assertEquals(238, levels.high)
        assertEquals(238, levels.median)
        val single = iconLevels(IntArray(10) { -1 })
        assertEquals(255, single.high)
        assertEquals(255, single.low)
    }

    @Test fun shadowsAndEmptyPixelsCannotFillAnIcon() {
        val shadow = IntArray(250) { 0x7f000000 }
        assertEquals(Foreground.Unknown, iconLevels(shadow).tone)
        assertEquals(Foreground.Bright, iconLevels(shadow + intArrayOf(-1)).tone)
        assertEquals(Foreground.Unknown, iconLevels(intArrayOf()).tone)
    }
}
