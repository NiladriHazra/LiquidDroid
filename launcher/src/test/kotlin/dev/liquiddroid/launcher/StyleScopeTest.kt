package dev.liquiddroid.launcher

import org.junit.Assert.*
import org.junit.Test

class StyleScopeTest {
    private val maps = installationKey("org.example.maps", 704)
    private val dialer = installationKey("com.android.dialer", 810)
    private val plain = Styling(StyleScope.Selected)

    @Test fun motionUsesOnlyTheVisibleIconsAndIndependentPortablePanel() {
        val minimal = Preferences(minimal = true, styling = plain.copy(selected = setOf(maps)))
        fun visible(prefs: Preferences, item: String) =
            prefs.motionTarget(HomeSurface.Dock, false) { selected, grid ->
                grid && (selected == null || item in selected)
            }
        assertTrue(visible(minimal, maps))
        assertFalse(visible(minimal, dialer))
        assertFalse(visible(minimal.copy(styling = Styling()), maps))
        assertFalse(visible(minimal.copy(solid = true), maps))
        assertFalse(visible(minimal.copy(quiet = true), maps))
        assertTrue(minimal.motionTarget(HomeSurface.Library, false) { selected, _ -> selected == setOf(maps) })
        assertFalse(minimal.motionTarget(HomeSurface.Controls, false) { _, _ -> true })
        for (panel in HomeSurface.entries) {
            val scoped = Preferences(styling = plain, surfaces = setOf(panel))
            for (visible in HomeSurface.entries) {
                assertEquals(panel == visible, scoped.motionTarget(visible, true) { _, _ -> false })
                assertFalse(scoped.motionTarget(visible, false) { _, _ -> false })
                assertFalse(scoped.copy(quiet = true).motionTarget(visible, true) { _, _ -> false })
            }
        }
    }

    @Test fun existingLayoutsDefaultToTheFullLauncherAndRetainTheirChosenFinish() {
        val old = Preferences(finish = Finish.Original)
        assertTrue(old.styling.full)
        assertTrue(old.styling.hasGlass)
        assertEquals(IconTreatment.Original, old.styling.icon(maps, old.finish))
        assertEquals(IconTreatment.Clear, old.styling.icon(maps, Finish.Clear))
    }

    @Test fun iconEditIsARecoverableDraftIndependentOfOtherApps() {
        val first = plain.select(dialer, true)
        val draft = first.withLook(maps, IconLook.Iris)
        assertEquals(IconTreatment.Tinted, draft.icon(maps, Finish.Original))
        assertEquals(IconTreatment.Clear, draft.icon(dialer, Finish.Clear))
        assertEquals(IconTreatment.Android, first.icon(maps, Finish.Clear))
        assertEquals(first, draft.select(maps, false))
        assertEquals(first, draft.withoutPackage("org.example.maps"))
        assertEquals(first, draft.reconcile(mapOf("org.example.maps" to "org.example.maps/99")))
        assertEquals(draft, draft.reconcile(emptyMap()))
        assertEquals(IconTreatment.ColorGlass, draft.withLook(maps, IconLook.Default).icon(maps, Finish.ColorGlass))
        assertEquals(IconTreatment.Android, draft.copy(scope = StyleScope.Full)
            .withLook(maps, IconLook.Android).icon(maps, Finish.Clear))
    }

    @Test fun iconLookDecoderIgnoresUnknownAndMalformedChoices() {
        assertEquals(mapOf(maps to IconLook.Color), IconLook.decode(setOf(
            "$maps:Color", "$dialer:Default", "example:Clear", "maps/123:Stale", "/22:Android", 1)))
    }

    @Test fun legacyArtPreservesItsAspectAndIsCentered() {
        assertEquals(IconBox(0, 24, 96, 48), fitIcon(120, 60, 96, 0))
        assertEquals(IconBox(30, 10, 40, 80), fitIcon(60, 120, 100, 10))
        assertEquals(IconBox(3, 3, 90, 90), fitIcon(-1, -1, 96, 3))
        assertEquals(IconBox(0, 47, 96, 1), fitIcon(Int.MAX_VALUE, 1, 96, 0))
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

    @Test fun glassPacksNeverOverrideAnUnselectedAndroidIcon() {
        val choice = plain.select(maps, true)
        for (pack in Finish.entries) {
            assertEquals(IconTreatment.Android, choice.icon(dialer, pack))
            assertTrue(choice.icon(maps, pack) != IconTreatment.Android)
        }
        assertEquals(IconTreatment.Tinted, choice.icon(maps, Finish.Tinted))
        assertEquals(IconTreatment.ColorGlass, choice.icon(maps, Finish.ColorGlass))
        assertEquals(IconTreatment.Clear, choice.icon(maps, Finish.Original))
    }

    @Test fun filterSeparatesSupportingAppsFromOrdinaryIconsAndCurrentSelection() {
        for (compatible in listOf(false, true)) for (chosen in listOf(false, true)) {
            assertTrue(AppFilter.All.accepts(compatible, chosen))
            assertEquals(compatible, AppFilter.Compatible.accepts(compatible, chosen))
            assertEquals(chosen, AppFilter.Chosen.accepts(compatible, chosen))
        }
    }

    @Test fun customSymbolColorIsOptionalAndNeverHidesApps() {
        for (theme in GlassTheme.entries) {
            val chosen = Preferences(theme = theme, styling = plain.select(maps, true), finish = Finish.Tinted)
            assertEquals(theme.accent, chosen.symbolInk)
            assertEquals(0xffffffffL, chosen.copy(symbolTint = 0x00102030).symbolInk)
            assertEquals(0xff007f7fL, chosen.copy(symbolTint = 0xff007f7f.toInt()).symbolInk)
            assertEquals(0xff7fffffL, chosen.copy(symbolTint = 0x8000ffff.toInt()).symbolInk)
            val edited = chosen.copy(symbolTint = 0xffab2345.toInt())
            assertEquals(IconTreatment.Android, edited.styling.icon(dialer, edited.finish))
            assertEquals(IconTreatment.Tinted, edited.styling.icon(maps, edited.finish))
            assertEquals(chosen, edited.copy(symbolTint = null))
        }
    }

    @Test fun panelAndThemeEditsDoNotChangeIconScope() {
        val original = Preferences(styling = plain.select(maps, true))
        for (theme in GlassTheme.entries) for (dock in DockShape.entries) {
            val next = original.copy(theme = theme, dock = dock, controls = ControlLayout.Compact,
                tools = listOf(Tool.Notifications), showPlayer = false)
            assertEquals(original.styling, next.styling)
            assertEquals(IconTreatment.Android, next.styling.icon(dialer, next.finish))
        }
        assertTrue(Tool.Notifications in defaultTools)
    }
}
