package dev.liquiddroid.launcher

import android.content.pm.LauncherApps
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Test-only transitions for the disposable Daypack emulator. Never expose a provider write method. */
@RunWith(AndroidJUnit4::class)
class DaypackSetup {
    @Test fun configure() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.containsKey("daypackScope"))
        check(Build.HARDWARE == "ranchu" && Build.VERSION.SDK_INT == 35)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val apps = readApps(context, context.getSystemService(LauncherApps::class.java))
        val daypack = apps.first { it.packageName == "dev.liquiddroid.daypack" }
        assertTrue(daypack.followsHome)
        val store = Store(context)
        val plain = Styling(StyleScope.Selected)
        val selected = plain.select(daypack.installation, true)
        val (expected, next) = when (args.getString("daypackScope")) {
            "plain" -> Styling() to plain
            "selected" -> plain to selected
            "restore" -> selected to Styling()
            else -> error("Unexpected Daypack scope")
        }
        assertEquals(expected, store.style.styling)
        store.styleApps(next)
        assertTrue(context.homePreferences().edit().commit())
        assertEquals(next, Store(context).style.styling)
    }
}
