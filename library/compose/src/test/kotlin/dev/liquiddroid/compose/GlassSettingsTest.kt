package dev.liquiddroid.compose

import dev.liquiddroid.liquid.GlassAppearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassSettingsTest {
    @Test fun explicitThemeOverridesHostBothWays() {
        val defaults = GlassSettings()
        assertFalse(defaults.dark(false))
        assertTrue(defaults.dark(true))
        assertTrue(defaults.copy(appearance = GlassAppearance.Dark).dark(false))
        assertFalse(defaults.copy(appearance = GlassAppearance.Light).dark(true))
    }

    @Test fun reducedTransparencyBypassesSampling() {
        val options = GlassSettings(reducedTransparency = true, adaptiveColor = true, refraction = false).material()
        assertFalse(options.usesBackdrop)
        assertTrue(options.adaptiveColorScheme)
        assertFalse(options.liquidGlassEnabled)
    }

    @Test fun diffusionFollowsMaterialLimits() {
        fun sample(value: Float) = GlassSettings(diffusion = value).material().resolvedGlassDiffusion
        assertEquals(.5f, sample(Float.NaN), 0f)
        assertEquals(0f, sample(-1f), 0f)
        assertEquals(.73f, sample(.73f), 0f)
        assertEquals(1f, sample(1.01f), 0f)
    }
}
