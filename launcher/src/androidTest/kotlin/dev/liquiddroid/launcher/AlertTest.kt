package dev.liquiddroid.launcher

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The isolated host harness grants and revokes access. This test never changes settings.
 * Interact only with the two synthetic shell notifications, never arbitrary system rows. */
@RunWith(AndroidJUnit4::class)
class AlertTest {
    @Test fun postedAlerts() {
        val device = InstrumentationRegistry.getInstrumentation()
        val context = device.targetContext
        check(context.alertsGranted()) { "Requires the disposable alert fixture" }
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            fun await(label: String, condition: (HomeActivity) -> Boolean) {
                val deadline = SystemClock.elapsedRealtime() + 45_000
                do {
                    var ready = false
                    scenario.onActivity { host ->
                        ready = host.hasWindowFocus() && host.interactive && condition(host)
                    }
                    if (ready) return
                    SystemClock.sleep(200)
                } while (SystemClock.elapsedRealtime() < deadline)
                error("No focused Home with $label")
            }
            fun fixture(title: String) = AlertAccess.connected?.read()?.singleOrNull {
                it.source == "com.android.shell" && it.title == title && it.body == "LiquidHomeFixture"
            }
            await("fixtures") { fixture("HomeLaunch") != null && fixture("HomeDismiss") != null }
            scenario.onActivity { host ->
                check(host.hasWindowFocus())
                val listener = checkNotNull(AlertAccess.connected)
                val item = checkNotNull(fixture("HomeLaunch"))
                assertFalse(listener.act(item.copy(posted = item.posted - 1), false))
                assertTrue(listener.act(item, false))
            }
            await("the posted activity intent") { it.intent.dataString == "liquidhome://fixture/open" }
            scenario.onActivity { host ->
                check(host.hasWindowFocus())
                val listener = checkNotNull(AlertAccess.connected)
                assertTrue(listener.act(checkNotNull(fixture("HomeDismiss")), true))
            }
            await("dismissal") { AlertAccess.connected?.read() != null && fixture("HomeDismiss") == null }
        }
    }
}
