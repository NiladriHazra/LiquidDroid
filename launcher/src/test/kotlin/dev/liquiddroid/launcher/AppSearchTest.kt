package dev.liquiddroid.launcher

import org.junit.Assert.*
import org.junit.Test

class AppSearchTest {
    private fun String.rank(label: String, pkg: String = "org.example.tool") =
        AppSearch(this).rank(label, searchLetters(label), pkg)

    @Test fun flexibleLabelsKeepExactMatchesAtTheTop() {
        assertTrue("cafe".rank("Café") > "cafe".rank("Cafe"))
        assertTrue("cafe".rank("Café") < "cafe".rank("Café Notes"))
        assertTrue("cafe".rank("Café Notes") < "cafe".rank("Visit Cafe"))
        assertEquals("todo".rank("To Do"), "todo".rank("To‑Do"))
        assertTrue("  POKEMON GO ".rank("Pokémon GO") >= 0)
        assertEquals(0, "ORG.EXAMPLE.TOOL".rank("Camera"))
        assertEquals(-1, "---".rank("Clock"))
        assertEquals(-1, "orgexampletool".rank("Clock"))
        assertEquals(0, " ".rank("Clock"))
    }

    @Test fun nativeLettersAndCombiningMarksStayDistinct() {
        assertEquals(-1, "कला".rank("किला"))
        assertEquals(-1, "すし".rank("すじ"))
        assertTrue("地図".rank("東京 地図") >= 0)
        assertTrue("café".rank("Cafe\u0301") >= 0)
    }
}
