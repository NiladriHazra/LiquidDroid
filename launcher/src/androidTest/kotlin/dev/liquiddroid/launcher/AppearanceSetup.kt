package dev.liquiddroid.launcher

import android.content.pm.LauncherApps
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Only the disposable fixture runner invokes these setup steps. The provider has no write API. */
@RunWith(AndroidJUnit4::class)
class AppearanceSetup {
    @Test fun configure() {
        val args = InstrumentationRegistry.getArguments()
        org.junit.Assume.assumeTrue(args.containsKey("scope"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = Store(context)
        val apps = readApps(context, context.getSystemService(LauncherApps::class.java))
        val first = apps.first { it.packageName == "dev.liquiddroid.probe.first" }
        assertTrue(first.followsHome)
        assertFalse(apps.first { it.packageName == "dev.liquiddroid.probe.plain" }.followsHome)
        assertFalse(apps.any { it.packageName == "dev.liquiddroid.probe.hidden" })
        val original = store.style
        val next = when (args.getString("scope")) {
            "full" -> {
                val defaults = Preferences()
                assertEquals("Unexpected initial scope", defaults.styling, original.styling)
                assertEquals("Unexpected initial icon finish", defaults.finish, original.finish)
                val info = installedPacks(context.packageManager).single { it.name == first.packageName }
                assertEquals("Pack choice persisted after restart", info.key, original.iconPack)
                original.copy(finish = Finish.Original)
            }
            "selected" -> original.copy(styling = Styling(StyleScope.Selected, setOf(first.installation)))
            "restore" -> {
                val fresh = installedPacks(context.packageManager).single { it.name == first.packageName }
                assertNotEquals("A reinstall needs a new pack choice", original.iconPack, fresh.key)
                original.copy(styling = Styling(), finish = Preferences().finish, iconPack = null)
            }
            else -> error("Run with the disposable appearance probes")
        }
        store.customize(next)
        // Make the preference edit durable before instrumentation exits this process.
        assertTrue(context.homePreferences().edit().commit())
        assertEquals(next, Store(context).style)
    }
}
