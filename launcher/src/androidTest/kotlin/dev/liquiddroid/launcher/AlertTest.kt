package dev.liquiddroid.launcher

import android.os.Build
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
        val original = Store(context).alertPolicy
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
                    val reply = checkNotNull(fixture("HomeDismiss"))
                    if (Build.VERSION.SDK_INT >= 31) assertTrue(reply.reply)
                    else assertFalse(reply.reply)
                    val selected = AlertPolicy(selectedOnly = true, compact = true)
                    host.store.configureAlerts(selected)
                    assertTrue(listener.read(host.alertFilter())?.isEmpty() == true)
                    assertTrue(listener.activeCount(host.alertFilter()) == 0)
                    assertTrue(Store(host).alertPolicy == selected)
                    assertFalse(listener.act(host, item, false))
                    assertFalse(listener.act(host, reply, true))
                    assertFalse(listener.reply(host, reply, "Received"))
                    host.store.configureAlerts(AlertPolicy())
                    assertFalse(listener.act(host, checkNotNull(fixture("HomeProgress")), true))
                    assertFalse(listener.act(host, item.copy(posted = item.posted - 1), false))
                    if (Build.VERSION.SDK_INT >= 31) {
                        assertTrue(item.openable)
                        assertTrue(listener.act(host, item, false))
                    } else {
                        assertFalse(item.openable)
                        assertFalse(listener.act(host, item, false))
                    }
                }
                if (Build.VERSION.SDK_INT >= 31) {
                    // send() can return normally even if Android blocks the launch.
                    // Only the posting app's private Activity can replace this row.
                    await("the posted activity intent") {
                        fixture("HomeOpened")?.key == item.key && fixture("HomeLaunch") == null
                    }
                } else {
                    SessionTest().compatibilityAlertRow()
                    scenario.onActivity { host ->
                        assertTrue(fixture("HomeLaunch") == item && fixture("HomeOpened") == null)
                        assertTrue(listener.act(host, item, true))
                    }
                    await("dismissal of the row with an intent") {
                        listener.read() != null && fixture("HomeLaunch") == null
                    }
                }
                val session = SessionTest()
                lateinit var desktop: HomeActivity
                scenario.onActivity { host ->
                    desktop = host
                    if (Build.VERSION.SDK_INT >= 31) check(fixture("HomeOpened")?.ongoing is Ongoing.Clock)
                    else check(fixture("HomeOpened") == null)
                    check(fixture("HomeProgress")?.ongoing == Ongoing.Progress(42, 100))
                    host.store.configureAlerts(AlertPolicy(activities = true))
                }
                if (Build.VERSION.SDK_INT >= 31) session.postedActivities(desktop)
                val reply = checkNotNull(fixture("HomeDismiss"))
                await("probe in the installed apps") { host -> host.apps.orEmpty().any { it.packageName == reply.source } }
                scenario.onActivity { host ->
                    val installation = host.apps.orEmpty().first { it.packageName == reply.source }.installation
                    host.store.configureAlerts(AlertPolicy(activities = true, selectedOnly = true, selected = setOf(installation)))
                    val replies = checkNotNull(listener.read(host.alertFilter())).filter { it.reply }
                    if (Build.VERSION.SDK_INT >= 31) check(replies == listOf(reply))
                    else check(replies.isEmpty())
                }
                if (Build.VERSION.SDK_INT >= 31) {
                    session.cancelPostedDraft(desktop, reply.source)
                    scenario.onActivity { host ->
                        check(host.hasWindowFocus())
                        assertFalse(listener.reply(host, item, "Received"))
                        assertFalse(listener.reply(host, reply.copy(posted = reply.posted - 1), "Received"))
                        assertFalse(listener.reply(host, reply, "   "))
                        assertFalse(listener.reply(host, reply, "a".repeat(1001)))
                        assertTrue(listener.reply(host, reply, "Received"))
                    }
                    await("the posting app's private reply receipt") {
                        fixture("HomeReplied")?.key == reply.key && fixture("HomeDismiss") == null
                    }
                    scenario.onActivity { host ->
                        check(host.hasWindowFocus())
                        assertFalse(listener.reply(host, reply, "Received"))
                        assertFalse(listener.act(host, reply, true))
                        assertTrue(listener.act(host, checkNotNull(fixture("HomeReplied")), true))
                    }
                } else {
                    scenario.onActivity { host ->
                        assertFalse(listener.reply(host, reply, "Received"))
                        assertFalse(listener.act(host, reply, false))
                        assertTrue(listener.act(host, reply, true))
                    }
                }
                await("dismissal") {
                    listener.read() != null && fixture("HomeReplied") == null && fixture("HomeDismiss") == null
                }
                check(acted.createNewFile())
                await("revoked access") { !it.alertsGranted() }
                check(listener.read() == null)
                session.postedActivitiesGone()
                scenario.onActivity { host ->
                    assertFalse(listener.act(host, item, false))
                    assertFalse(listener.reply(host, reply, "Received"))
                }
            }
        } finally {
            ready.delete()
            acted.delete()
            Store(context).configureAlerts(original)
        }
    }
}
