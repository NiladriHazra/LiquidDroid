package dev.liquiddroid.launcher

import org.junit.Assert.*
import org.junit.Test

class PlannerTest {
    @Test fun presetPreviewsDeclareScopeAndKeepAccessibility() {
        val source = base.copy(styling = Styling(StyleScope.Selected, setOf("test.files/2")))
        for (preset in HomePreset.entries) {
            val proposal = plan(preset.request, source, apps)
            val result = proposal.style
            assertTrue(result.quiet && result.solid)
            assertEquals(source.iconPack, result.iconPack)
            if (preset == HomePreset.Controls) {
                assertTrue(result.styling.selected.isEmpty())
                assertEquals(setOf(HomeSurface.Controls), result.surfaces)
                assertTrue(proposal.changes.any { "clear app choices" in it })
            } else assertEquals(source.styling, result.styling)
            assertEquals(preset == HomePreset.Minimal, result.minimal)
        }
    }

    @Test fun hidingTheClockPreservesItsFace() {
        for (face in ClockFace.entries) {
            val current = Preferences(widgets = true, face = face)
            val hidden = plan("no clock", current, emptyList()).style
            assertEquals(current.copy(widgets = false), hidden)
            assertTrue(runCatching { plan("no clock, digital clock", current, emptyList()) }.isFailure)
        }
    }

    @Test fun pageControlCanChangeWithoutOverwritingOtherChoices() {
        val base = Preferences(minimal = true)
        val dots = plan("page dots", base, emptyList())
        assertEquals(base.copy(pageDots = true), dots.style)
        assertEquals(base, plan("search pill", dots.style, emptyList()).style)
        assertTrue(runCatching { plan("page dots, search pill", base, emptyList()) }.isFailure)
    }

    private val apps = listOf(Target("Calendar", "test.calendar/1", true), Target("Files", "test.files/2", false))
    private val base = Preferences(quiet = true, solid = true, iconPack = "pack/1")

    @Test fun offlinePlanKeepsAccessibilityAndDoesNotExpandAppAccess() {
        val choices = base.copy(styling = Styling(StyleScope.Selected, setOf("test.files/2")))
        for (preset in listOf("classic", "minimal", "vivid")) for (theme in GlassTheme.entries) {
            val result = plan("$preset, ${theme.label}, midnight, depth clock, hide player", choices, apps)
            assertEquals(preset == "minimal", result.style.minimal)
            assertEquals(choices.styling, result.style.styling)
            assertTrue(result.style.solid && result.style.quiet)
            assertEquals(choices.iconPack, result.style.iconPack)
            assertEquals(ClockFace.Depth, result.style.face)
            assertEquals(theme, result.style.theme)
            assertEquals(Sky.Midnight, result.style.sky)
            assertFalse(result.style.showPlayer)
        }
    }

    @Test fun exactInstalledPackagesAndIndependentPanels() {
        val plan = plan("only Calendar + test.files", base, apps)
        assertEquals(apps, plan.targets)
        assertEquals(StyleScope.Selected, plan.style.styling.scope)
        assertEquals(apps.map { it.installation }.toSet(), plan.style.styling.selected)
        val controls = plan("controls only", plan.style, apps).style
        assertTrue(controls.needsGlass)
        assertFalse(controls.styling.hasGlass)
        assertTrue(controls.glassFor(HomeSurface.Controls))
        assertFalse(controls.glassFor(HomeSurface.Dock))
        assertFalse(controls.glassFor(HomeSurface.Library))
    }

    @Test fun partialOrConflictingRequestsAreRejected() {
        for (invalid in listOf("only Calendar", "only Calendar + missing", "only Files, full launcher",
                "minimal, vivid", "disable lock", "pearl, midnight", "only Files, send a text")) {
            assertThrows(IllegalArgumentException::class.java) {
                plan(invalid, base, apps + Target("Calendar", "test.other/3", true))
            }
        }
        assertEquals(0, homeMorph.first())
        assertTrue(homeMorph.last() >= 997)
        assertTrue(homeMorph.asList().zipWithNext().all { (prev, next) -> next >= prev })
    }
}
