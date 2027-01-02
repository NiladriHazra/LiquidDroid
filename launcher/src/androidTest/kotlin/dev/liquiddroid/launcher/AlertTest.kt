package dev.liquiddroid.launcher

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The hosted fixture manages grants. This test never changes permissions or
 * touches notifications outside the four rows posted by its own probe APK. */
@RunWith(AndroidJUnit4::class)
class AlertTest {
    @Test fun postedAlerts() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(!context.alertsGranted()) { "Requires a fresh disposable alert fixture" }
        val ready = File(context.cacheDir, "alert-ready")
        val acted = File(context.cacheDir, "alert-acted")
        try {
            ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
                fun await(label: String, condition: (HomeActivity) -> Boolean) {
                    val deadline = SystemClock.elapsedRealtime() + 45_000
                    do {
                        var success = false
                        scenario.onActivity { host ->
                            success = host.hasWindowFocus() && host.interactive && condition(host)
                        }
                        if (success) return
                        SystemClock.sleep(200)
                    } while (SystemClock.elapsedRealtime() < deadline)
                    error("No focused Home with $label")
                }
                fun fixture(title: String) = AlertAccess.connected?.read()?.singleOrNull {
                    it.source == "dev.liquiddroid.probe.alerts" && it.title == title && it.body == "LiquidHomeFixture"
                }
                await("access off") { !it.alertsGranted() }
                check(ready.createNewFile())
                await("granted permission") { it.alertsGranted() }
                await("a connected listener") { AlertAccess.connected != null }
                await("an active list") { AlertAccess.connected?.read() != null }
                await("probe alerts") { fixture("HomeLaunch") != null && fixture("HomeDismiss") != null }
                val listener = checkNotNull(AlertAccess.connected)
                val item = checkNotNull(fixture("HomeLaunch"))
                scenario.onActivity { host ->
                    check(host.hasWindowFocus())
                    check(fixture("HomeHidden") == null)
                    assertFalse(listener.act(checkNotNull(fixture("HomeProgress")), true))
                    assertFalse(listener.act(item.copy(posted = item.posted - 1), false))
                    assertTrue(listener.act(item, false))
                }
                await("the posted activity intent") { it.intent.dataString == "liquidhome://fixture/open" }
                scenario.onActivity { host ->
                    check(host.hasWindowFocus())
                    assertTrue(listener.act(checkNotNull(fixture("HomeDismiss")), true))
                }
                await("dismissal") { listener.read() != null && fixture("HomeDismiss") == null }
                check(acted.createNewFile())
                await("revoked access") { !it.alertsGranted() }
                check(listener.read() == null)
                assertFalse(listener.act(item, false))
            }
        } finally {
            ready.delete()
            acted.delete()
        }
    }
}
