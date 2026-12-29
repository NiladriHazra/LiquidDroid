package dev.liquiddroid.launcher

import org.junit.Assert.*
import org.junit.Test

class StyleScopeTest {
    private val maps = installationKey("org.example.maps", 704)
    private val dialer = installationKey("com.android.dialer", 810)
    private val plain = Styling(StyleScope.Selected)

    @Test fun existingLayoutsDefaultToTheFullLauncherAndRetainTheirChosenFinish() {
        val old = Preferences(finish = Finish.Original)
        assertTrue(old.styling.full)
        assertTrue(old.styling.hasGlass)
        assertEquals(IconTreatment.Original, old.styling.icon(maps, old.finish))
        assertEquals(IconTreatment.Clear, old.styling.icon(maps, Finish.Clear))
    }

    @Test fun emptySelectionKeepsNativeIconsAndExplicitChoicesStayLocal() {
        assertFalse(plain.hasGlass)
        val choice = plain.select(dialer, true)
        assertTrue(choice.hasGlass)
        assertEquals(IconTreatment.Clear, choice.icon(dialer, Finish.Original))
        assertEquals(IconTreatment.Android, choice.icon(maps, Finish.Clear))
        assertEquals(plain, choice.select(dialer, false))
        assertEquals(choice, choice.select(dialer, true))
        assertEquals(choice, choice.copy(scope = StyleScope.Full).copy(scope = StyleScope.Selected))
    }

    @Test fun newlyAddedAppsAndReinstallsStartNativeWhileTemporaryAbsencesDoNotForgetChoices() {
        val choice = plain.select(maps, true)
        assertEquals(choice, choice.reconcile(emptyMap()))
        assertEquals(choice, choice.reconcile(mapOf("com.android.dialer" to dialer)))
        assertEquals(choice, choice.reconcile(mapOf("org.example.maps" to maps)))
        val replacement = installationKey("org.example.maps", 9999)
        assertEquals(IconTreatment.Android, choice.icon(replacement, Finish.Clear))
        assertEquals(plain, choice.reconcile(mapOf("org.example.maps" to replacement)))
    }

    @Test fun removingAnAppOnlyClearsThatExactPackage() {
        val both = plain.select(maps, true).select(dialer, true)
        assertEquals(both, both.withoutPackage("org.example"))
        assertEquals(plain.select(dialer, true), both.withoutPackage("org.example.maps"))
        assertTrue(Styling().selected.isEmpty())
    }
}
