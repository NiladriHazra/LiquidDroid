package dev.liquiddroid.launcher

import org.junit.Assert.*
import org.junit.Test

class CaptionTonesTest {
    private fun flat(rgb: Int) = CaptionTones(IntArray(CaptionTones.WIDTH * CaptionTones.HEIGHT) { rgb })

    @Test fun choosesTheHigherContrastInk() {
        assertFalse(flat(0xff000000.toInt()).darkText(0f, 0f, .6f))
        assertFalse(flat(0xff757575.toInt()).darkText(.5f, .5f, .1f))
        assertTrue(flat(0xff767676.toInt()).darkText(.5f, .5f, .1f))
        assertTrue(flat(0xffffffff.toInt()).darkText(1f, 1f, .6f))
        assertTrue(flat(0xff00ff00.toInt()).darkText(.5f, .5f, .6f))
        assertFalse(flat(0xff0000ff.toInt()).darkText(.5f, .5f, .6f))
    }

    @Test fun controlCaptionsConsiderTheShadeOverTheWallpaper() {
        val gray = flat(0xff909090.toInt())
        assertTrue(gray.darkText(.5f, .5f, .3f))
        assertFalse(gray.darkText(.5f, .5f, .3f, controls = true))
        assertTrue(flat(-1).darkText(.5f, .5f, .3f, controls = true))
        assertFalse(flat(0xff000000.toInt()).darkText(.5f, .5f, .3f, controls = true))
    }

    @Test fun majorityResistsAThinHighlightOrShadowAndClampsAtTheEdges() {
        val frame = CaptionTones(IntArray(CaptionTones.WIDTH * CaptionTones.HEIGHT) {
            val column = it % CaptionTones.WIDTH
            val bright = it / CaptionTones.WIDTH < CaptionTones.HEIGHT / 2
            if (bright != (column == CaptionTones.WIDTH / 2)) -1 else 0xff000000.toInt()
        })
        assertTrue(frame.darkText(.5f, .25f, .4f))
        assertFalse(frame.darkText(.5f, .75f, .4f))
        assertTrue(frame.darkText(-.4f, -.4f, .5f))
        assertFalse(frame.darkText(1.4f, 1.2f, .5f))
    }
}
