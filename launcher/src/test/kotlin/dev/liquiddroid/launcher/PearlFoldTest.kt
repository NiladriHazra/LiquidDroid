package dev.liquiddroid.launcher

import org.junit.Assert.*
import org.junit.Test

class PearlFoldTest {
    @Test fun crestFollowsBothExportedPearlImages() {
        // Strongest local luminance drop in each 1170 × 2532 source image.
        val fold = PearlFold(1170, 2532)
        val y = listOf(.094f, .122f, .154f, .201f, .243f, .275f)
        for (crest in listOf(
            listOf(626, 613, 578, 496, 403, 328),
            listOf(626, 614, 579, 496, 404, 328)
        )) {
            y.forEachIndexed { i, v -> assertEquals(crest[i].toFloat(), fold.edge(v * 2532), 2.6f) }
        }
    }

    @Test fun coverCropFollowsTheSamePointInPortraitAndLandscape() {
        val source = PearlFold(390, 844)
        val narrow = PearlFold(360, 844)
        val wide = PearlFold(780, 694)
        for (y in listOf(260f, 301f, 320f, 390f)) {
            assertEquals(source.edge(y) - 15f, narrow.edge(y), .01f)
            assertEquals(source.edge(y) * 2, wide.edge(y * 2 - 497f), .01f)
        }
    }
}
