package dev.liquiddroid.launcher

import androidx.compose.ui.graphics.Color
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test fun inkRangeRetainsDetailAndKeepsTheMainStrokeOnTheContrastingSide() {
        for (dominant in listOf(32, 216)) for (dark in listOf(false, true)) {
            for (tinted in listOf(false, true)) {
                val levels = IconLevels(Foreground.Bright, 32, 216, dominant)
                val ramp = levels.inkRange(dark, tinted)
                fun ink(y: Int) = y * ramp.scale + ramp.offset
                val main = ink(dominant)
                val fine = ink(248 - dominant)
                assertTrue(if (dark) main < fine && fine <= 116 else main > fine && fine >= 119)
                assertTrue(kotlin.math.abs(main - fine) >= 90f)
                assertTrue(main in 0f..255f && fine in 0f..255f)
            }
        }
    }

    @Test fun monochromeAndCustomTintsKeepTheirHueAndStayOffBothBackgrounds() {
        for (input in listOf(Color.Black, Color.White, Color.Blue, Color(0xffdeb0ff), Color.Yellow)) {
            for (bright in listOf(true, false)) {
                val ink = input.onIconPlate(bright)
                for (v in listOf(ink.red, ink.green, ink.blue)) {
                    // Compose stores sRGB components at eight bits.
                    val channel = (v * 255).roundToInt()
                    assertTrue("$input on light=$bright produced $ink", if (bright) channel in 15..87 else channel in 184..255)
                }
                assertEquals(input.red.compareTo(input.green), ink.red.compareTo(ink.green))
                assertEquals(input.green.compareTo(input.blue), ink.green.compareTo(ink.blue))
            }
        }
        assertTrue(iconLevels(intArrayOf(0xff00ff00.toInt())).highlight)
        assertTrue(!iconLevels(intArrayOf(0xffff0000.toInt())).highlight)
    }

    @Test fun shadowsAndEmptyPixelsCannotFillAnIcon() {
        val shadow = IntArray(250) { 0x7f000000 }
        assertEquals(Foreground.Unknown, iconLevels(shadow).tone)
        assertEquals(Foreground.Bright, iconLevels(shadow + intArrayOf(-1)).tone)
        assertEquals(Foreground.Unknown, iconLevels(intArrayOf()).tone)
    }
}
