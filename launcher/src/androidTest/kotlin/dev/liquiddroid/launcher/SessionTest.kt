package dev.liquiddroid.launcher

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.runners.MethodSorters
import org.junit.Test
import org.junit.runner.RunWith

/** Instrumentation APK only. No audio, notification access, global media keys or production fixtures. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class SessionTest {
    private val device = InstrumentationRegistry.getInstrumentation()
    private fun node(
        name: String, accepts: (AccessibilityNodeInfo) -> Boolean = { true }
    ): AccessibilityNodeInfo? {
        fun search(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            val description = n.contentDescription?.toString()
            val match = description == name || n.text?.toString() == name ||
                (name == "Search App Library" && description?.startsWith("Search App Library,") == true)
            if (match && accepts(n)) return n
            for (i in 0 until n.childCount) search(n.getChild(i) ?: continue)?.let { return it }
            return null
        }
        // A fast play/pause can reuse the same virtual node across two accessibility
        // events. Query the live semantics tree instead of a cached transport label.
        val automation = device.uiAutomation
        if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
        return automation.rootInActiveWindow?.takeIf {
            it.packageName == device.targetContext.packageName
        }?.let(::search)
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("capture") != "true") return
        SystemClock.sleep(950)
        if (device.uiAutomation.rootInActiveWindow?.packageName != device.targetContext.packageName) return
        val image = device.uiAutomation.takeScreenshot() ?: return
        java.io.File(device.targetContext.cacheDir, "$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        image.recycle()
    }

    private fun await(label: String, ui: Boolean = false, check: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + if (ui) 45_000L else 15_000L
        do {
            if (check()) return
            SystemClock.sleep(180)
        } while (SystemClock.elapsedRealtime() < end)
        val foreground = if (ui) device.uiAutomation.rootInActiveWindow?.packageName else null
        if (ui && foreground != device.targetContext.packageName) {
            fail("Focus blocked before $label. Foreground package = $foreground. No external UI action sent.")
        }
        fail("Timed out waiting for $label")
    }

    private fun visible(name: String): AccessibilityNodeInfo {
        var result: AccessibilityNodeInfo? = null
        await(name, ui = true) {
            result = node(name)
            result != null
        }
        return requireNotNull(result)
    }

    // Compose exposes a label as an accessibility child when the parent merges content.
    // Resolve actions against their owner, including SeekBar and launcher custom actions.
    private fun actionOwner(label: String, accepts: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        var owner: AccessibilityNodeInfo? = null
        // A state write can precede recomposition. A selected radio button, for
        // example, is not clickable again until Android sees the new selection.
        await("action on $label", ui = true) {
            // A heading, outgoing animation and live button may share a name.
            // Keep looking until the matching label has the requested action.
            node(label) { candidate ->
                var current: AccessibilityNodeInfo? = candidate
                while (current != null && current.packageName == device.targetContext.packageName) {
                    if (accepts(current)) {
                        owner = current
                        break
                    }
                    current = current.parent
                }
                owner != null
            } != null
        }
        return requireNotNull(owner)
    }

    private fun checked(node: AccessibilityNodeInfo): Boolean {
        if (Build.VERSION.SDK_INT >= 36) return node.getChecked() == AccessibilityNodeInfo.CHECKED_STATE_TRUE
        @Suppress("DEPRECATION")
        return node.isChecked
    }

    private fun click(name: String) {
        // Wait for a current, visible target. A newly laid out panel can
        // still expose the previous frame's detached virtual node. Only
        // a refused action may be retried, never a successful dispatch.
        repeat(3) {
            val target = actionOwner(name) { it.isClickable && it.isEnabled && it.isVisibleToUser }
            if (target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
            SystemClock.sleep(150)
        }
        fail("Cannot click $name")
    }

    // Deliver the gesture to this Activity only. A system dialog cannot receive any event.
    private fun swipe(
        activity: HomeActivity, x: Float, y: Float, endX: Float, endY: Float,
        duration: Long = 360, hold: Long = 0, cancel: Boolean = false, reverse: Boolean = false,
        coalesced: Boolean = false, beforeLift: (() -> Unit)? = null
    ) {
        val start = SystemClock.uptimeMillis()
        fun send(action: Int, t: Float) {
            device.runOnMainSync {
                check(activity.hasWindowFocus()) { "Launcher lost focus during a gesture" }
                val motion = android.view.MotionEvent.obtain(start, SystemClock.uptimeMillis(), action,
                    x + t * (endX - x), y + t * (endY - y), 0)
                motion.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                try { activity.dispatchTouchEvent(motion) } finally { motion.recycle() }
            }
        }
        send(android.view.MotionEvent.ACTION_DOWN, 0f)
        if (hold > 0) SystemClock.sleep(hold)
        if (!coalesced) repeat(15) {
            SystemClock.sleep(duration / 15)
            send(android.view.MotionEvent.ACTION_MOVE, (it + 1) / 15f)
        }
        if (reverse) repeat(15) {
            SystemClock.sleep(duration / 15)
            send(android.view.MotionEvent.ACTION_MOVE, (14 - it) / 15f)
        }
        SystemClock.sleep(80)
        try {
            beforeLift?.invoke()
        } finally {
            send(if (cancel) android.view.MotionEvent.ACTION_CANCEL else android.view.MotionEvent.ACTION_UP,
                if (reverse) 0f else 1f)
        }
        SystemClock.sleep(650)
    }

    private fun bounds(label: String) = android.graphics.Rect().also { visible(label).getBoundsInScreen(it) }

    @Test fun gestures() {
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            lateinit var host: HomeActivity
            scenario.onActivity { host = it }
            visible("Search App Library")
            val dm = host.resources.displayMetrics
            val x = dm.widthPixels * .78f
            val top = dm.heightPixels * .13f
            capture("verified-home")
            // A delayed Android input queue can report only DOWN and UP.
            // Do not launch the Calendar widget underneath a real long pull.
            swipe(host, x, top, x, top + 240 * dm.density, coalesced = true)
            visible("Close Control Center")
            click("Close Control Center")
            visible("Search App Library")
            // Cancel well past the settle threshold. Neither the panel nor search may open.
            swipe(host, x, top, x, top + 220 * dm.density, cancel = true)
            visible("Search App Library")
            assertNull(node("Close Control Center"))
            swipe(host, x * .6f, top, x * .6f, top + 130 * dm.density, cancel = true)
            visible("Search App Library")
            swipe(host, x, top, x, top + 230 * dm.density, reverse = true)
            visible("Search App Library")
            assertNull(node("Close Control Center"))
            swipe(host, x, top, x, top + 48 * dm.density)
            visible("Search App Library")
            assertNull(node("Close Control Center"))
            swipe(host, x, top, x, top + 240 * dm.density)
            report("drag after cancel and reversal: player=${node("Not Playing") != null}, " +
                "Home=${node("Search App Library") != null}, controls=${node("Close Control Center") != null}")
            visible("Close Control Center")
            visible("Not Playing")
            assertNull("No empty artwork to expand", node("Expand player"))
            assertFalse(host.sessions.granted)
            click("Connect")
            visible("Show Now Playing")
            visible("Open Android settings")
            click("Not now")
            visible("Close Control Center")
            await("permission alert dismissed") { node("Not now") == null }
            assertFalse("A preview must never change access", host.sessions.granted)
            val level = bounds("Home brightness")
            assertFalse(host.overridesBrightness)
            swipe(host, level.exactCenterX(), level.exactCenterY(), level.exactCenterX(),
                level.exactCenterY() - 58 * dm.density)
            assertFalse("Vertical scroll changed the slider", host.overridesBrightness)
            val bar = bounds("Home brightness")
            swipe(host, bar.exactCenterX(), bar.exactCenterY(),
                bar.left + bar.width() * .76f, bar.exactCenterY())
            assertTrue(host.overridesBrightness)
            assertEquals(.76f, host.brightness, .06f)
            capture("verified-controls")
            click("Reset")
            await("brightness override reset") { !host.overridesBrightness }
            click("Edit")
            visible("Edit controls")
            SystemClock.sleep(450)
            capture("edit-initial")
            val beforeEdit = host.store.style
            val tools = beforeEdit.tools
            require(tools.size >= 2)
            try {
                val edited = beforeEdit.copy(controls = ControlLayout.Compact, showPlayer = !beforeEdit.showPlayer)
                scenario.onActivity { it.store.customize(edited) }
                val first = bounds(tools[0].title)
                val second = bounds(tools[1].title)
                assertTrue("Unexpected edit targets $first $second", !first.isEmpty && !second.isEmpty)
                swipe(host, first.exactCenterX(), first.exactCenterY(), second.exactCenterX(),
                    second.exactCenterY(), hold = 890)
                capture("drag-result")
                await("reordered controls from $first to $second") { host.store.style.tools == tools.reorder(0, 1) }
                assertEquals("Drag lost panel edits", edited.copy(tools = tools.reorder(0, 1)), Store(host).style)
                capture("verified-edit")
                click(tools[1].title)
                click(tools[0].title)
                await("tap to move controls back") { host.store.style.tools == tools }
                assertEquals("Tap lost panel edits", edited, Store(host).style)
            } finally {
                scenario.onActivity { it.store.customize(beforeEdit) }
            }
            click("Done")
            visible("Home brightness")
            val originalPanel = host.store.style
            try {
                scenario.onActivity {
                    it.store.customize(originalPanel.copy(tools = listOf(Tool.Notifications), showPlayer = false))
                }
                await("single notification shortcut") { node("Not Playing") == null && node("Internet") == null }
                click("Notifications")
                visible("System settings")
                click("Connect Alerts")
                visible("Show alerts in Home")
                click("Not now")
                visible("Connect Alerts")
                assertFalse(host.alertsGranted())
                visible("Done")
                capture("notification-settings")
                click("Done")
                visible("Close Control Center")
            } finally {
                scenario.onActivity { it.store.customize(originalPanel) }
            }
            val before = bounds("Dismiss controls")
            swipe(host, before.exactCenterX(), before.exactCenterY(), before.exactCenterX(),
                before.exactCenterY() - 220 * dm.density, cancel = true)
            visible("Close Control Center")
            val handle = bounds("Dismiss controls")
            swipe(host, handle.exactCenterX(), handle.exactCenterY(), handle.exactCenterX(),
                handle.exactCenterY() - 220 * dm.density)
            visible("Search App Library")
        }
    }

    // Measure only the visible Search lens on the disposable emulator. Exclude
    // status/navigation bars and keep screenshot bytes entirely in this process.
    private fun searchPixels(): IntArray {
        val area = bounds("Search App Library")
        require(device.uiAutomation.rootInActiveWindow?.packageName == device.targetContext.packageName)
        val frame = requireNotNull(device.uiAutomation.takeScreenshot())
        val image = if (frame.config == Bitmap.Config.HARDWARE) {
            requireNotNull(frame.copy(Bitmap.Config.ARGB_8888, false)).also { frame.recycle() }
        } else frame
        val w = area.width() * 3 / 4
        val h = area.height() / 2
        val pixels = IntArray(w * h)
        image.getPixels(pixels, 0, w, area.centerX() - w / 2, area.centerY() - h / 2, w, h)
        image.recycle()
        return pixels
    }

    private fun checkWallpaper(scenario: ActivityScenario<HomeActivity>, original: Preferences) {
        fun delta(a: IntArray, b: IntArray): Double {
            assertEquals(a.size, b.size)
            var total = 0L
            for (i in a.indices) for (shift in 0..16 step 8) {
                total += kotlin.math.abs(((a[i] ushr shift) and 255) - ((b[i] ushr shift) and 255))
            }
            return total.toDouble() / (3 * a.size)
        }
        val light = original.copy(sky = Sky.Pearl, theme = GlassTheme.Crystal, styling = Styling())
        val dark = light.copy(sky = Sky.Midnight)
        scenario.onActivity { it.store.customize(light) }
        SystemClock.sleep(1100)
        val pearl = searchPixels()
        repeat(11) { index ->
            scenario.onActivity { it.store.customize(if (index % 2 == 0) dark else light) }
            SystemClock.sleep(42)
        }
        var contrast = 0.0
        await("visible Pearl to Midnight change", ui = true) {
            contrast = delta(pearl, searchPixels())
            contrast > 10
        }
        scenario.onActivity { assertEquals(Sky.Midnight, Store(it).style.sky); it.store.customize(light) }
        var restored = 0.0
        await("restored Search lens", ui = true) {
            restored = delta(pearl, searchPixels())
            restored < 3
        }
        report("pixel visible Search lens after 12 changes, mean RGB delta=$contrast, restored=$restored")
    }

    @Test fun styleChoices() {
        if (Build.VERSION.SDK_INT >= 33) {
            // Exercise the actual shader without the renderer's fallback. A
            // malformed AGSL program must fail rather than pass as a gradient.
            val sample = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
            val glass = Lenses(sample, androidx.compose.ui.unit.IntSize(128, 128))
            val node = android.graphics.RenderNode("Liquid Home lens")
            val canvas = node.beginRecording(96, 96)
            try {
                for (theme in GlassTheme.entries) {
                    glass.render(canvas, androidx.compose.ui.geometry.Offset.Zero, 96f, 96f, 24f,
                        .55f, Illumination(), 1f, .36f, theme)
                }
            } finally {
                node.endRecording()
            }
            assertTrue(node.hasDisplayList())
            checkLensReadback()
        }
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            lateinit var host: HomeActivity
            scenario.onActivity { host = it }
            visible("Search App Library")
            val original = host.store.style.styling
            val layout = requireNotNull(host.store.layout)
            val apps = requireNotNull(host.apps)
            // Open a genuine pinned activity's sheet, then leave without launching
            // or changing the selection. Send no global event to the system.
            val slot = (0 until pageStart(1)).first { layout.cells[it] != null }
            val pinned = apps.first { it.id == layout.cells[slot] }
            val label = "${pinned.name}, Page 1, position ${slot + 1}"
            val cell = actionOwner(label) { it.isLongClickable }
            assertTrue(cell.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
            visible("Move to a position")
            visible("App info")
            click("Close")
            visible("Search App Library")
            assertEquals(layout, host.store.layout)
            assertEquals(original, host.store.style.styling)
            report("app sheet dismissed without changing pins or style")
            fun editIcon(look: String, commit: Boolean) {
                val target = actionOwner(label) { it.isLongClickable && it.isVisibleToUser }
                assertTrue(target.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
                click("Edit icon")
                click(look)
                actionOwner(look) { it.isCheckable && checked(it) }
                click(if (commit) "Done" else "Cancel")
                visible("Search App Library")
                assertEquals(layout, host.store.layout)
            }
            try {
                scenario.onActivity { it.store.styleApps(Styling()) }
                editIcon("Iris", false)
                assertEquals(Styling(), Store(host).style.styling)
                editIcon("Ocean", true)
                assertEquals(mapOf(pinned.installation to IconLook.Ocean), Store(host).style.styling.looks)
                editIcon("Default", true)
                assertEquals(Styling(), Store(host).style.styling)
            } finally {
                scenario.onActivity { it.store.styleApps(original) }
            }
            report("icon picker cancelled, saved and reset for one installed app")
            val first = apps.first()
            val other = apps.first { it.packageName != first.packageName }
            assertTrue(apps.all { it.info.user == android.os.Process.myUserHandle() })
            assertTrue(apps.any {
                it.info.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0
            })
            val native = requireNotNull(kotlinx.coroutines.runBlocking { host.icons.load(other, true) })
            val expected = Bitmap.createBitmap(native.full.width, native.full.height, Bitmap.Config.ARGB_8888)
            other.info.getBadgedIcon(0).apply {
                setBounds(0, 0, expected.width, expected.height)
                draw(Canvas(expected))
            }
            assertTrue("Native icon mask and pixels", expected.sameAs(native.full.asAndroidBitmap()))
            assertTrue(host.assets.open("lagoon.jpg").use { android.graphics.BitmapFactory.decodeStream(it) } != null)
            try {
                scenario.onActivity { it.store.styleApps(Styling()) }
                val search = actionOwner("Search App Library") { node ->
                    node.actionList.any { it.label?.toString() == "Home settings" }
                }
                val action = search.actionList.first { it.label?.toString() == "Home settings" }
                assertTrue(search.performAction(action.id))
                click("Selected apps only")
                click("Choose apps")
                val item = actionOwner(first.packageName) { it.isCheckable }
                assertFalse(checked(item))
                assertTrue(item.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                await("saved selection") { host.store.style.styling.selected == setOf(first.installation) }
                val restored = Store(host).style.styling
                assertEquals(StyleScope.Selected, restored.scope)
                assertEquals(IconTreatment.Clear, restored.icon(first.installation, Finish.Clear))
                assertEquals(IconTreatment.Android, restored.icon(other.installation, Finish.Clear))
                actionOwner(first.packageName) { it.isCheckable && checked(it) }
                capture("selected-apps")
                click("Selected")
                actionOwner(first.packageName) { it.isCheckable && checked(it) }
                click("Follows Home")
                if (apps.none { it.followsHome }) {
                    visible("No installed apps support Follows Home. You can still style their icons.")
                }
                click("All apps")
                click("Done")
                click("Full launcher")
                await("restore full scope") { host.store.style.styling.full }
                click("Selected apps only")
                await("remember chosen app") { host.store.style.styling == restored }
                click("Reset app choices")
                visible("Reset app choices?")
                click("Cancel")
                await("cancel reset") { node("Reset app choices?") == null }
                assertEquals(restored, Store(host).style.styling)
                click("Reset app choices")
                visible("Reset app choices?")
                click("Reset choices")
                await("reset selection") { host.store.style.styling == Styling() }
                assertEquals(layout, host.store.layout)
                click("Done")
                visible("Search App Library")
                val appearance = host.store.style
                try {
                    if (!appearance.solid) checkWallpaper(scenario, appearance)
                    if (!appearance.solid && !appearance.quiet) checkRest(scenario, host, appearance)
                    scenario.onActivity {
                        it.store.customize(appearance.copy(theme = GlassTheme.Iris, dock = DockShape.Capsule,
                            controls = ControlLayout.Compact, showPlayer = false, finish = Finish.ColorGlass))
                    }
                    assertEquals(GlassTheme.Iris, Store(host).style.theme)
                    assertEquals(DockShape.Capsule, Store(host).style.dock)
                    assertEquals(ControlLayout.Compact, Store(host).style.controls)
                    assertEquals(Finish.ColorGlass, Store(host).style.finish)
                    assertFalse(Store(host).style.showPlayer)
                    assertEquals(layout, host.store.layout)
                    capture("color-glass")
                } finally {
                    scenario.onActivity { it.store.customize(appearance) }
                }
            } finally {
                scenario.onActivity { it.store.styleApps(original) }
            }
        }
    }

    @Test fun symbolTint() {
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            lateinit var host: HomeActivity
            scenario.onActivity { host = it }
            visible("Search App Library")
            val original = host.store.style
            val layout = host.store.layout
            try {
                click("Home settings")
                click("Icons and dock")
                visible("Large icons")
                await("icon finish options", ui = true) {
                    node("Tinted") != null || node("Choose icon finish") != null
                }
                if (node("Tinted") == null) click("Choose icon finish")
                click("Tinted")
                await("tinted finish") { host.store.style.finish == Finish.Tinted }
                click("Choose symbol color")
                visible("Spectrum")
                // AndroidX maps selected to isChecked for a swatch. Only a
                // Role.Tab exposes this state through AccessibilityNodeInfo.isSelected.
                assertFalse(checked(visible("#3A87FD")))
                click("#3A87FD")
                await("picked swatch") { node("#3A87FD")?.let(::checked) == true }
                click("Close")
                await("symbol color persisted") { host.store.style.symbolTint == 0xff3a87fd.toInt() }
                assertEquals(host.store.style.symbolTint, Store(host).style.symbolTint)
                click("Use theme color")
                await("symbol color reset") { host.store.style.symbolTint == null }
                assertEquals(original.styling, Store(host).style.styling)
                assertEquals(layout, host.store.layout)
                click("Back to Home settings")
                click("Done")
                visible("Search App Library")
                report("gallery color selection, persistence and reset preserved app choices and pins")
            } finally {
                scenario.onActivity { it.store.customize(original) }
            }
        }
    }

    // Target the launcher's editable accessibility node, never an IME or
    // system window. Write text without sending Enter or launching any app.
    private fun setSearchText(term: String) {
        fun field(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (n.isVisibleToUser && n.isEnabled && n.isEditable &&
                n.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }) return n
            for (i in 0 until n.childCount) field(n.getChild(i) ?: continue)?.let { return it }
            return null
        }
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, term)
        }
        await("edit search", ui = true) {
            val automation = device.uiAutomation
            if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
            val root = automation.rootInActiveWindow?.takeIf { it.packageName == device.targetContext.packageName }
            root?.let(::field)?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) == true
        }
    }

    // Called only by the hosted posting fixture. Never click a generic
    // Dismiss button. The test dismisses the probe's verified key directly.
    internal fun compatibilityAlertRow() {
        click("Control Center")
        click("Notifications")
        visible("Open alerts from the Android notification shade.")
        setSearchText("HomeLaunch")
        visible("HomeLaunch")
        visible("LiquidHomeFixture")
        visible("Dismiss")
        assertNull("Unverifiable action exposed on older Android", node("Open"))
        click("Done")
        visible("Close Control Center")
        click("Close Control Center")
        visible("Search App Library")
        report("API ${Build.VERSION.SDK_INT} retained a posted activity row with Dismiss and delegated opening")
    }

    @Test fun pageNavigation() {
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            lateinit var host: HomeActivity
            scenario.onActivity { host = it }
            visible("Search App Library")
            val saved = host.store.style
            val layout = requireNotNull(host.store.layout)
            val pages = if (layout.pageCount > 1) layout else
                layout.move(layout.cells.entries.first { it.key >= 0 }.value, pageStart(1))
            try {
                scenario.onActivity {
                    it.store.arrange(pages)
                    it.store.customize(saved.copy(pageDots = true))
                }
                val id = AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id
                for (page in listOf(1, 0)) {
                    val control = actionOwner("Home pages") { n ->
                        n.isVisibleToUser && n.actionList.any { it.id == id }
                    }
                    assertTrue(control.performAction(id, android.os.Bundle().apply {
                        putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, page.toFloat())
                    }))
                    val label = "Search App Library, page ${page + 1} of ${pages.pageCount}"
                    visible(label)
                    if (page == 1) {
                        click("Home settings")
                        visible("Plan Home")
                        visible("Full launcher")
                        click("Done")
                        visible(label)
                    }
                }
                assertEquals(pages, host.store.layout)
                assertTrue(Store(host).style.pageDots)
                click("Search App Library")
                visible("App Library")
                setSearchText("no.such.app.liquid.home.search")
                visible("No matching apps")
                val app = requireNotNull(host.apps).first()
                setSearchText(app.packageName)
                visible("Options for ${app.name}")
                click("Home settings")
                visible("Plan Home")
                visible("Full launcher")
                click("Done")
                visible("App Library")
                visible(app.packageName)
                visible("Options for ${app.name}")
                click("Return home")
                visible("Search App Library")
                assertEquals(pages, host.store.layout)
                report("page control restored page two and filtered library through settings without changing pins")
            } finally {
                scenario.onActivity {
                    it.store.arrange(layout)
                    it.store.customize(saved)
                }
            }
        }
    }

    @Test fun lockPreview() {
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            lateinit var host: HomeActivity
            scenario.onActivity { host = it }
            visible("Search App Library")
            val saved = host.store.lockStyle
            val initial = LockStyle()
            try {
                verifyPrivateWallpaper(host)
                scenario.onActivity { it.store.saveLock(initial) }
                click("Home settings")
                click("Lock preview")
                visible("Edit date")
                visible("Edit widgets")
                visible("Edit left shortcut")
                visible("Edit right shortcut")
                visible("Edit notification privacy")
                val clock = bounds("Edit time")
                assertTrue("Time is too small to edit", clock.width() >= host.resources.displayMetrics.widthPixels / 2)
                click("Edit time")
                click("Serif")
                visible("Undo")
                capture("lock-editor")
                click("Preview")
                visible("Liquid Home preview")
                assertNull("Hidden editor was actionable", node("Done"))
                val dm = host.resources.displayMetrics
                val x = dm.widthPixels * .45f
                // Exceed the commit threshold, then interrupt. No close on MOVE.
                swipe(host, x, dm.heightPixels * .76f, x, dm.heightPixels * .12f, cancel = true)
                visible("Liquid Home preview")
                click("Edit")
                click("Undo")
                click("Mono")
                fun actionBounds(name: String) = android.graphics.Rect().also { area ->
                    actionOwner(name) { it.isVisibleToUser && it.isClickable && it.isEnabled }.getBoundsInScreen(area)
                }
                val cancel = actionBounds("Cancel")
                val done = actionBounds("Done")
                assertFalse("Lock actions overlap", android.graphics.Rect.intersects(cancel, done))
                click("Cancel")
                visible("Plan Home")
                assertEquals(initial, Store(host).lockStyle)
                click("Lock preview")
                actionBounds("Cancel")
                click("Edit time")
                // Do not wait for another frame or the Undo button. This
                // pair must commit the final choice even on a busy renderer.
                click("Serif")
                click("Done")
                val changed = initial.copy(font = ClockFont.Serif)
                visible("Plan Home")
                await("saved lock design") { host.store.lockStyle == changed }
                assertEquals("Last clock choice before Done", changed, host.store.lockStyle)
                assertEquals("Saved lock design", changed, Store(host).lockStyle)
                scenario.recreate()
                scenario.onActivity { host = it }
                assertEquals(changed, host.store.lockStyle)
                assertEquals(changed, Store(host).lockStyle)
                report("Home lock preview, interrupted pull, undo, cancel and save across recreation passed")
                visible("Plan Home")
                click("Lock preview")
                click("Looks")
                click("Tide")
                click("Close controls")
                click("Edit date")
                click("Numeric")
                click("Edit left shortcut")
                click("Calculator")
                click("Edit right shortcut")
                click("Files")
                click("Edit widgets")
                click("Week")
                click("Edit notification privacy")
                click("Show notification count")
                click("Done")
                val scene = LockLook.Tide.applyTo(changed).copy(date = LockDate.Numeric,
                    left = Tool.Calculator, right = Tool.Files, widgets = GlanceWidget.Week, counts = true)
                visible("Plan Home")
                await("saved preset and personal controls") { host.store.lockStyle == scene }
                assertEquals(scene, Store(host).lockStyle)
                scenario.recreate()
                scenario.onActivity { host = it }
                assertEquals(scene, host.store.lockStyle)
                assertFalse("No automatic display opt-in", host.store.lockStyle.afterUnlock)
                report("Full-size scene, type, date, widgets, both shortcuts and count persisted")
            } finally {
                scenario.onActivity { it.store.saveLock(saved) }
            }
        }
        verifyClock()
    }

    private fun verifyClock() {
        // ActivityScenario observes lifecycle events only for the launch intent's
        // action and categories. HomeActivity retains each new intent. Start the
        // explicit component as HOME so a second HOME stays in this scenario.
        val launch = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .setClass(device.targetContext, HomeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val clock = ActivityScenario.launch<HomeActivity>(launch)
        clock.use { scenario ->
            visible("Search App Library")
            val widths = ClockWidths()
            scenario.onActivity { widths.install(it) }
            await("clock and date layout", ui = true) { widths.ready() }
            widths.check()

            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            await("focused landscape Home", ui = true) {
                var ready = false
                scenario.onActivity { host ->
                    val decor = host.window.decorView
                    ready = host.hasWindowFocus() && host.interactive && host.unlocked() &&
                        decor.width > decor.height && decor.height > 0 &&
                        host.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                }
                ready
            }
            val charge = ChargeCheck()
            lateinit var previous: LockStyle
            scenario.onActivity { previous = it.store.lockStyle }
            try {
                scenario.onActivity {
                    it.store.saveLock(LockStyle(bedside = true))
                    charge.install(it)
                }
                fun staysHome() {
                    visible("Test Home")
                    scenario.onActivity { charge.redraw() }
                    await("next Home frame", ui = true) { charge.settled() }
                    scenario.onActivity { charge.verifyHome(it) }
                    assertNull(node("Liquid Home · Unlocked"))
                }
                fun wake() {
                    scenario.onActivity { charge.wake++ }
                    visible("Liquid Home · Unlocked")
                    fun button(label: String) = android.graphics.Rect().also { box ->
                        actionOwner(label) { it.isClickable && it.isVisibleToUser && it.isEnabled }
                            .getBoundsInScreen(box)
                    }
                    val battery = button("Battery")
                    val home = button("Home")
                    val alarm = button("Alarms")
                    scenario.onActivity { host ->
                        val screen = host.window.decorView
                        val minimum = (47 * host.resources.displayMetrics.density).toInt()
                        for (box in listOf(battery, alarm, home)) {
                            assertTrue("Clipped landscape target $box", box.width() >= minimum &&
                                box.height() >= minimum && box.top >= 0 && box.bottom <= screen.height)
                        }
                    }
                    assertFalse("Battery overlaps alarm", android.graphics.Rect.intersects(battery, alarm))
                    assertFalse("Alarm overlaps Home", android.graphics.Rect.intersects(alarm, home))
                }
                staysHome()
                wake()
                capture("clock-landscape")
                click("Home")
                staysHome()
                scenario.onActivity { charge.shortWindow = true }
                wake()
                capture("clock-compact")
                scenario.onActivity { charge.pressHome(it) }
                staysHome()
                wake()
                scenario.onActivity { charge.charging = false }
                visible("Test Home")
                scenario.onActivity { charge.charging = true }
                staysHome()
                wake()
                scenario.onActivity { charge.defaultHome = false }
                visible("Test Home")
                scenario.onActivity { charge.summary(it) }
            } finally {
                scenario.onActivity {
                    it.store.saveLock(previous)
                    assertEquals(previous, Store(it).lockStyle)
                }
            }
        }
        assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED, clock.state)
        report("Landscape Home closed and previous scene restored")
    }

    @Test fun alertChoices() {
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            lateinit var host: HomeActivity
            scenario.onActivity { host = it }
            visible("Search App Library")
            val original = host.store.alertPolicy
            val access = host.alertsGranted()
            try {
                click("Home settings")
                click("Alerts and activities")
                click("Compact alerts")
                click("Show ongoing activities")
                click("Show Now Playing on Home")
                val next = original.copy(compact = !original.compact, activities = !original.activities,
                    playback = !original.playback)
                await("independent alert preferences") { host.store.alertPolicy == next }
                assertEquals(next, Store(host).alertPolicy)
                click("Done")
                visible("Plan Home")
                scenario.recreate()
                scenario.onActivity { host = it }
                assertEquals(next, host.store.alertPolicy)
                assertEquals(access, host.alertsGranted())
                report("independent alert, media and activity choices survived recreation without a grant change")
            } finally {
                scenario.onActivity { it.store.configureAlerts(original) }
            }
        }
    }

    @Test fun planHome() {
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            lateinit var host: HomeActivity
            scenario.onActivity { host = it }
            visible("Search App Library")
            val mark = host.applicationInfo.loadIcon(host.packageManager)
            assertTrue(mark is android.graphics.drawable.AdaptiveIconDrawable)
            if (Build.VERSION.SDK_INT >= 33) {
                assertNotNull((mark as android.graphics.drawable.AdaptiveIconDrawable).monochrome)
            }
            val provider = host.packageManager.resolveContentProvider("${host.packageName}.wallpaper", 0)
            assertFalse(requireNotNull(provider).exported)
            for (sky in listOf(Sky.Pearl, Sky.Midnight)) {
                val uri = pearlUri(host, sky)
                assertEquals("image/png", host.contentResolver.getType(uri))
                host.contentResolver.openInputStream(uri)!!.use { input ->
                    host.assets.open(sky.file).use { assertArrayEquals(it.readBytes(), input.readBytes()) }
                }
            }
            assertTrue(runCatching { pearlUri(host, Sky.Lagoon) }.isFailure)
            val previous = host.store.snapshot.preferences
            val oldQuiet = host.store.systemQuiet
            val oldSolid = host.store.systemSolid
            // Simulate observer updates on the Store. Leave Android's actual
            // power and accessibility settings untouched.
            fun constraints(enabled: Boolean) = scenario.onActivity {
                it.store.systemQuiet = enabled
                it.store.systemSolid = enabled
                if (enabled) assertTrue(it.store.style.quiet && it.store.style.solid)
            }
            val positions = host.store.layout
            try {
                click("Home settings")
                click("Plan Home")
                click("Options")
                visible("Separate choices with commas.")
                click("Done")
                visible("Try a look")
                click("Minimal")
                visible("Apply plan")
                click("View Home")
                visible("Back to plan")
                assertNull("Home preview leaked an action", node("Home settings"))
                click("See controls")
                visible("See Home")
                SystemClock.sleep(720)
                assertNull("Control preview leaked a slider", node("Home brightness"))
                click("Back to plan")
                visible("Apply plan")
                assertEquals("Preview mutated preferences", previous, Store(host).style)
                assertEquals("Preview changed pins", positions, host.store.layout)
                constraints(true)
                click("Apply plan")
                await("minimal plan saved") { host.store.style.minimal }
                visible("Search App Library")
                val minimal = Store(host).style
                assertEquals(Sky.Midnight, minimal.sky)
                assertEquals(ClockFace.Digital, minimal.face)
                assertEquals(previous.styling, minimal.styling)
                assertEquals(previous.quiet, minimal.quiet)
                assertEquals(previous.solid, minimal.solid)
                constraints(false)
                assertEquals(positions, host.store.layout)
                click("Home settings")
                click("Plan Home")
                // Both pages offer Undo. Resolve the planner's action only
                // once the overview has left the accessibility tree.
                visible("Try a look")
                assertNull("Outgoing settings actions still visible", node("Lock preview"))
                assertNotNull(host.store.snapshot.undo)
                click("Undo plan")
                await("undo") { host.store.style == previous }
                visible("Search App Library")
                assertEquals(previous, Store(host).style)
                click("Home settings")
                click("Plan Home")
                click("Vivid")
                visible("Review changes")
                click("Edit plan")
                click("Preview plan")
                visible("Review changes")
                click("Apply plan")
                await("depth face saved") { host.store.style.face == ClockFace.Depth }
                visible("Search App Library")
                constraints(true)
                click("Home settings")
                visible("Lock preview")
                assertNull("Planner still visible in settings", node("Try a look"))
                click("Undo plan")
                await("settings undo during forced effects") { host.store.snapshot.preferences == previous }
                assertTrue(host.store.style.quiet && host.store.style.solid)
                assertEquals(previous, Store(host).style)
                constraints(false)
                assertEquals(previous, host.store.style)
                click("Plan Home")
                click("Vivid")
                click("Apply plan")
                visible("Search App Library")
                scenario.recreate()
                scenario.onActivity { host = it }
                visible("Search App Library")
                assertEquals(ClockFace.Depth, host.store.style.face)
                assertEquals(positions, host.store.layout)
                report("plan preview, apply, undo, depth clock, activity recreation and pin preservation passed")
            } finally {
                scenario.onActivity {
                    it.store.systemQuiet = false
                    it.store.systemSolid = false
                    it.store.customize(previous)
                    it.store.systemQuiet = oldQuiet
                    it.store.systemSolid = oldSolid
                }
            }
        }
    }

    @Test fun installedPack() {
        val owner = "dev.liquiddroid.probe.first"
        val pm = device.targetContext.packageManager
        val info = installedPacks(pm).singleOrNull { it.name == owner }
        org.junit.Assume.assumeNotNull(info)
        val selected = requireNotNull(info)
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            lateinit var host: HomeActivity
            scenario.onActivity { host = it }
            visible("Search App Library")
            click("Home settings")
            click("Icon source · App icons")
            click(owner)
            await("pack selection") { host.store.style.iconPack == selected.key }
            visible("2 matching shortcuts. Unsupported artwork keeps the app icon.")
            click("Done")
            visible("Search App Library")
            val apps = requireNotNull(host.apps)
            val pack = requireNotNull(IconPack.open(pm, selected, apps.map { it.id }.toSet()))
            val first = apps.single { it.packageName == owner }
            val second = apps.single { it.packageName == "dev.liquiddroid.probe.second" }
            val plain = apps.single { it.packageName == "dev.liquiddroid.probe.plain" }
            assertTrue(pack.maps(first.id))
            assertFalse(pack.maps(plain.id))
            assertNull("No XML drawable inflation", pack.image(second.id, 96))
            assertNull("No foreign resource references", pack.image(plain.id, 96))
            val cache = IconCache(96)
            kotlinx.coroutines.runBlocking {
                fun pixels(art: Artwork?) = requireNotNull(art).full.asAndroidBitmap()
                val native = pixels(cache.load(first, true))
                val fallback = pixels(cache.load(second, false))
                repeat(8) {
                    val packed = pixels(cache.load(first, false, pack = pack))
                    assertEquals(Color.rgb(16, 152, 136), packed.getPixel(48, 48))
                    assertTrue(native.sameAs(pixels(cache.load(first, true, pack = pack))))
                    assertTrue(fallback.sameAs(pixels(cache.load(second, false, pack = pack))))
                    assertFalse(packed.sameAs(pixels(cache.load(first, false))))
                }
            }
            report("pack installed, selected and decoded. Native and unsupported fallbacks preserved over 8 cycles.")
        }
    }

    private fun expandActivity(name: String) {
        val activity = actionOwner("Live activity, $name") { it.isLongClickable && it.isVisibleToUser }
        assertTrue("Expand activity", activity.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
        visible("Collapse activity")
    }

    // AlertTest supplies two real posted rows. All input is scoped to this
    // focused Home window. The ongoing sources must survive a cancelled swipe.
    internal fun postedActivities(host: HomeActivity) {
        val clock = "Live activity, HomeOpened"
        val progress = "Live activity, HomeProgress"
        val area = bounds(clock)
        val x = area.exactCenterX()
        val y = area.exactCenterY()
        val left = x - area.width() * .55f
        swipe(host, x, y, left, y, cancel = true)
        visible(clock)
        swipe(host, x, y, left, y, reverse = true)
        visible(clock)
        swipe(host, x, y, left, y)
        visible(progress)
        expandActivity("HomeProgress")
        visible("42%")
        click("Next activity")
        visible("HomeOpened")
        device.runOnMainSync { host.onBackPressedDispatcher.onBackPressed() }
        visible(clock)
        assertNull(node("Collapse activity"))
        report("two posted activities, cancelled and reversed swipes, progress, switching and Back passed")
    }

    // A single, selected fixture app exposes one reply. Enter a synthetic
    // draft, then cancel it. Never click a generic Send or Dismiss target.
    internal fun cancelPostedDraft(host: HomeActivity, source: String) {
        check(host.alertFilter().accepts(source) && host.store.alertPolicy.selectedOnly)
        click("Control Center")
        visible("Home brightness")
        if (node("Notifications") { it.isVisibleToUser } == null) {
            val page = actionOwner("Home brightness") { it.isScrollable && it.rangeInfo == null }
            check(page.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD))
        }
        click("Notifications")
        visible("Manage alert access")
        setSearchText("HomeDismiss")
        visible("HomeDismiss")
        visible("LiquidHomeFixture")
        click("Reply")
        var editor: android.widget.EditText? = null
        await("focused private reply field", ui = true) {
            device.runOnMainSync {
                val field = host.currentFocus as? android.widget.EditText
                if (host.hasWindowFocus() && field != null && field.hint?.startsWith("Reply to ") == true) {
                    check(host.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE != 0)
                    check(!field.isSaveEnabled && !field.isSaveFromParentEnabled)
                    check(field.imeOptions and android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
                    check(field.importantForAutofill == android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS)
                    if (Build.VERSION.SDK_INT >= 30) {
                        check(field.importantForContentCapture ==
                            android.view.View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS)
                    }
                    editor = field
                }
            }
            editor != null
        }
        val input = requireNotNull(editor)
        device.runOnMainSync {
            check(input.isFocused && input.text.isEmpty())
            input.setText("Cancel this fixture draft")
            host.onBackPressedDispatcher.onBackPressed()
        }
        visible("Reply")
        await("discarded reply draft") {
            var cleared = false
            device.runOnMainSync { cleared = !input.isAttachedToWindow && input.text.isEmpty() }
            cleared
        }
        click("Done")
        click("Close Control Center")
        visible("Search App Library")
        report("isolated reply field received focus and cleared its unsent draft on Back")
    }

    internal fun postedActivitiesGone() {
        await("cleared activity after access revocation", ui = true) {
            node("Search App Library") != null && node("Live activity, HomeOpened") == null &&
                node("Live activity, HomeProgress") == null && node("Collapse activity") == null
        }
        report("activity capsule cleared on revocation")
    }

    @Test fun homeCountdown() {
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            lateinit var host: HomeActivity
            scenario.onActivity { host = it }
            visible("Search App Library")
            check(host.store.countdown == null) { "A countdown is already active" }
            val permission = host.countdownAccess()
            val manager = host.getSystemService(android.app.NotificationManager::class.java)
            val posted = manager.activeNotifications.map { it.key }.toSet()
            try {
                click("Home settings")
                click("Alerts and activities")
                click("Home countdown")
                click("Start countdown")
                visible("Live activity, Home countdown")
                val timer = requireNotNull(host.store.countdown)
                assertEquals(5, timer.minutes)
                assertEquals(timer, Store(host).countdown)
                assertEquals(posted, manager.activeNotifications.map { it.key }.toSet())
                assertEquals(permission, host.countdownAccess())
                val notification = host.countdownNotification(60_000, false)
                assertTrue(notification.flags and android.app.Notification.FLAG_ONGOING_EVENT != 0)
                assertTrue(notification.extras.getBoolean(android.app.Notification.EXTRA_SHOW_CHRONOMETER))
                assertTrue(notification.extras.getBoolean(android.app.Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
                assertEquals(60_000L, notification.timeoutAfter)
                assertEquals(android.app.Notification.VISIBILITY_PRIVATE, notification.visibility)
                assertNotNull(notification.contentIntent)
                if (Build.VERSION.SDK_INT >= 31) {
                    assertTrue(notification.contentIntent.isActivity && notification.contentIntent.isImmutable)
                }
                if (Build.VERSION.SDK_INT >= 36) {
                    val candidate = host.countdownNotification(60_000, true)
                    // Android's direct getter requires 36.1. AndroidX reads the
                    // request extra on all versions, including the first 36 image.
                    assertFalse(NotificationCompat.isRequestPromotedOngoing(notification))
                    assertTrue(NotificationCompat.isRequestPromotedOngoing(candidate))
                    val eligible = candidate.hasPromotableCharacteristics()
                    if (Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1) {
                        assertTrue("Android should recognize the countdown template", eligible)
                    }
                    report("Android countdown SDK=${Build.VERSION.SDK_INT_FULL} eligible=$eligible")
                }
                scenario.recreate()
                scenario.onActivity { host = it }
                visible("Live activity, Home countdown")
                assertEquals(timer, host.store.countdown)
                expandActivity("Home countdown")
                click("Stop countdown")
                await("countdown removed", ui = true) {
                    host.store.countdown == null && node("Live activity, Home countdown") == null &&
                        node("Search App Library") != null
                }
                assertNull(Store(host).countdown)
                assertEquals(posted, manager.activeNotifications.map { it.key }.toSet())
                assertEquals(permission, host.countdownAccess())
                report("silent countdown, recreation, stop and unchanged notification access passed")
            } finally {
                scenario.onActivity { current -> current.store.countdown?.let(current::stopCountdown) }
            }
        }
    }

    // Only the disposable CI fixture grants or revokes this permission, and
    // always between instrumentation processes. No system dialog is touched.
    @Test fun countdownPostingOff() {
        val context = device.targetContext
        assertTrue(Build.VERSION.SDK_INT >= 33)
        assertEquals(Posting.Ask, context.countdownAccess())
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        assertTrue(manager.activeNotifications.isEmpty())
        assertNull(Store(context).countdown)
    }

    @Test fun countdownPosting() {
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            lateinit var host: HomeActivity
            scenario.onActivity { host = it }
            visible("Search App Library")
            check(host.store.countdown == null)
            val manager = host.getSystemService(android.app.NotificationManager::class.java)
            check(manager.activeNotifications.isEmpty())
            await("posting permission") { host.countdownAccess() == Posting.Allowed }
            try {
                click("Home settings")
                click("Alerts and activities")
                click("Home countdown")
                click("Show outside Home")
                click("Start countdown")
                visible("Live activity, Home countdown")
                await("system countdown") { manager.activeNotifications.size == 1 }
                val row = manager.activeNotifications.single()
                val posted = row.notification
                assertTrue(row.isOngoing)
                assertEquals("Home countdown", posted.extras.getCharSequence(android.app.Notification.EXTRA_TITLE))
                assertTrue(posted.extras.getBoolean(android.app.Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
                assertTrue(posted.timeoutAfter in 1L..300_000L)
                assertEquals(android.app.Notification.VISIBILITY_PRIVATE, posted.visibility)
                if (Build.VERSION.SDK_INT >= 31) {
                    assertTrue(posted.contentIntent.isActivity && posted.contentIntent.isImmutable)
                }
                if (Build.VERSION.SDK_INT >= 36) {
                    val allowed = manager.canPostPromotedNotifications()
                    val promoted = posted.flags and android.app.Notification.FLAG_PROMOTED_ONGOING != 0
                    val requested = NotificationCompat.isRequestPromotedOngoing(posted)
                    val eligible = host.countdownNotification(60_000, true).hasPromotableCharacteristics()
                    assertEquals(allowed && eligible, requested)
                    if (requested) assertTrue(posted.hasPromotableCharacteristics())
                    if (promoted) assertTrue("Only promote after a request", requested)
                    report("Android countdown allowed=$allowed eligible=$eligible " +
                        "requested=$requested promoted=$promoted")
                }
                // Simulate removal of the launcher's own row. Keep the
                // in-app timer but do not post it again on return.
                manager.cancel(row.id)
                await("removed system countdown") { manager.activeNotifications.isEmpty() }
                val timer = requireNotNull(host.store.countdown)
                scenario.recreate()
                scenario.onActivity { host = it }
                visible("Live activity, Home countdown")
                assertEquals(timer, host.store.countdown)
                assertTrue(manager.activeNotifications.isEmpty())
                expandActivity("Home countdown")
                click("Stop countdown")
                await("stopped countdown") { host.store.countdown == null }
                assertNull(Store(host).countdown)
                assertTrue(manager.activeNotifications.isEmpty())
                report("Android countdown notification, removal, no repost and stop passed")
            } finally {
                scenario.onActivity { current -> current.store.countdown?.let(current::stopCountdown) }
            }
        }
    }

    @Test fun controllerCallbacks() = exercise(ui = false)
    @Test fun silentSession() = exercise(ui = true)

    // The Android slider and a Text node can expose distinct accessibility
    // descriptions. Check the visible elapsed label against the synthetic
    // three-minute track. Do not depend on a platform-generated percentage.
    private fun elapsedPreview(before: String, seconds: IntRange) {
        val clock = Regex("[0-3]:[0-5][0-9]")
        var reported = listOf<String>()
        try {
            await("held thumb updates the elapsed time") {
                val values = mutableListOf<String>()
                fun read(n: AccessibilityNodeInfo) {
                    if (n.packageName != device.targetContext.packageName) return
                    n.text?.toString()?.takeIf { it.matches(clock) && n.isVisibleToUser }?.let(values::add)
                    for (i in 0 until n.childCount) n.getChild(i)?.let(::read)
                }
                val automation = device.uiAutomation
                if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
                automation.rootInActiveWindow?.let(::read)
                reported = values
                before !in values && "3:00" in values && values.any { value ->
                    value[0].digitToInt() * 60 + value.takeLast(2).toInt() in seconds
                }
            }
        } finally {
            report("synthetic track displayed times=$reported")
        }
    }

    private fun plainSeek(
        activity: ActivityScenario<HomeActivity>, media: Sessions, seeks: java.util.concurrent.atomic.AtomicInteger
    ) {
        lateinit var host: HomeActivity
        activity.onActivity { host = it }
        val initial = host.store.style
        val original = visible("Playback position")
        val count = seeks.get()
        try {
            activity.onActivity { it.store.customize(initial.copy(styling = Styling(StyleScope.Selected), surfaces = emptySet())) }
            await("plain player slider", ui = true) {
                node("Playback position")?.let { it != original && it.isVisibleToUser } == true
            }
            val bar = bounds("Playback position")
            val x = bar.exactCenterX()
            val y = bar.exactCenterY()
            visible("1:30")
            swipe(host, x, y, bar.left + bar.width() * .2f, y, cancel = true) {
                elapsedPreview("1:30", 1..85)
            }
            visible("1:30")
            assertEquals("Cancelled plain scrub", count, seeks.get())
            swipe(host, x, y, bar.left + bar.width() * .2f, y)
            await("plain seek callback") { (media.track?.transport?.position ?: -1L) in 1L..89000L }
            assertEquals("One plain release", count + 1, seeks.get())
            report("plain seek preview, cancellation and single release passed")
        } finally {
            activity.onActivity { it.store.customize(initial) }
        }
    }

    private fun exercise(ui: Boolean) {
        val session = MediaSession(device.targetContext, "Liquid Home transport test")
        val artwork = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(artwork)
        canvas.drawColor(Color.rgb(29, 28, 43))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(16) { i ->
            paint.color = Color.rgb(231 + i, 88 + 8 * i, 69 + 3 * i)
            canvas.drawCircle(32f + 13f * i, 75f + 6f * i, 51f - 1.5f * i, paint)
        }
        val actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SEEK_TO
        val seeks = java.util.concurrent.atomic.AtomicInteger()
        fun update(state: Int, position: Long) {
            session.setPlaybackState(PlaybackState.Builder().setState(state, position,
                if (state == PlaybackState.STATE_PLAYING) 1f else 0f).setActions(actions).build())
        }
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = update(PlaybackState.STATE_PLAYING, 18000)
            override fun onPause() = update(PlaybackState.STATE_PAUSED, 20000)
            override fun onSeekTo(pos: Long) {
                seeks.incrementAndGet()
                update(PlaybackState.STATE_PAUSED, pos)
            }
            override fun onSkipToNext() {
                session.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Live input").build())
                update(PlaybackState.STATE_BUFFERING, -1)
            }
        }, Handler(Looper.getMainLooper()))
        session.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Glass Current")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Session test")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 180000L)
            .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork).build())
        update(PlaybackState.STATE_PAUSED, 18000)
        val saved = Store(device.targetContext).alertPolicy
        try {
            if (ui) Store(device.targetContext).configureAlerts(AlertPolicy(playback = true))
            val activity = if (ui) ActivityScenario.launch(HomeActivity::class.java) else null
            activity.use { scenario ->
                if (ui) {
                    // Only this in-process silent MediaSession is provided. No
                    // MediaSessionManager grant or external media key is used.
                    visible("Search App Library")
                    val host = requireNotNull(scenario)
                    update(PlaybackState.STATE_PLAYING, 18000)
                    host.onActivity { it.sessions.connect(listOf(session.controller)) }
                    expandActivity("Glass Current")
                    click("Pause")
                    visible("Play")
                    click("Play")
                    visible("Pause")
                    click("Collapse activity")
                    visible("Live activity, Glass Current")
                    update(PlaybackState.STATE_PAUSED, 18000)
                    host.onActivity {
                        it.sessions.stop()
                        it.store.configureAlerts(saved)
                    }
                    await("quiet Home after session", ui = true) {
                        node("Search App Library") != null && node("Live activity, Glass Current") == null
                    }
                    report("live media capsule, expansion, play, pause, collapse and release passed")
                    val search = actionOwner("Search App Library") { node ->
                        node.actionList.any { it.label?.toString() == "Control Center" }
                    }
                    val action = search.actionList.first { it.label?.toString() == "Control Center" }
                    assertTrue("Open Control Center", search.performAction(action.id))
                    visible("Not Playing")
                }
                lateinit var media: Sessions
                if (scenario != null) scenario.onActivity { media = it.sessions }
                else media = Sessions(device.targetContext)
                device.runOnMainSync { media.connect(listOf(session.controller)) }
                try {
                    if (ui) {
                        visible("Glass Current")
                        val previous = visible("Previous track")
                        assertFalse("Unavailable previous action must be disabled", previous.isEnabled)
                        assertFalse("Unavailable previous action cannot be invoked", previous.actionList.any {
                            it.id == AccessibilityNodeInfo.ACTION_CLICK
                        })
                        click("Play")
                    } else device.runOnMainSync { media.toggle(requireNotNull(media.track)) }
                    await("play callback") { media.track?.transport?.playing == true }
                    if (ui) {
                        capture("now-playing")
                        click("Pause")
                    } else device.runOnMainSync { media.toggle(requireNotNull(media.track)) }
                    await("pause callback") { media.track?.transport?.status == PlaybackState.STATE_PAUSED }
                    if (ui) {
                        visible("Play")
                        lateinit var player: HomeActivity
                        requireNotNull(scenario).onActivity { player = it }
                        visible("0:20")
                        val bar = bounds("Playback position")
                        val end = bar.left + bar.width() * .75f
                        swipe(player, bar.exactCenterX(), bar.exactCenterY(),
                            end, bar.exactCenterY(), cancel = true) {
                            elapsedPreview("0:20", 105..170)
                            assertEquals("Preview sent an early seek", 0, seeks.get())
                        }
                        visible("0:20")
                        assertEquals("Cancelled scrub committed a seek", 20000L, requireNotNull(media.track).transport.position)
                        swipe(player, bar.exactCenterX(), bar.exactCenterY(), end, bar.exactCenterY())
                        await("single release seek") { (media.track?.transport?.position ?: 0L) > 90000L }
                        assertEquals("Released drag sent multiple seeks", 1, seeks.get())
                        report("live seek preview, cancellation and single release passed")
                        val progressId = AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id
                        val scrub = actionOwner("Playback position") { node ->
                            node.actionList.any { it.id == progressId }
                        }
                        val args = android.os.Bundle().apply {
                            putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, 0.5f)
                        }
                        assertTrue("Seek failed for ${scrub.className}, actions = ${scrub.actionList.map { it.id }}",
                            scrub.performAction(progressId, args))
                    } else device.runOnMainSync { media.seek(requireNotNull(media.track), 90000L) }
                    await("seek callback") { media.track?.transport?.position == 90000L }
                    assertEquals("One seek per completed action", if (ui) 2 else 1, seeks.get())
                    if (ui && !PortableLenses) plainSeek(requireNotNull(scenario), media, seeks)
                    val earlier = requireNotNull(media.track)
                    val sameTitle = MediaMetadata.Builder(requireNotNull(session.controller.metadata))
                        .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "next-edition").build()
                    session.setMetadata(sameTitle)
                    await("changed media ID") { media.track?.mediaId == "next-edition" }
                    // A main-loop idle marker cannot drain Android's media service.
                    // Follow the stale command with a valid seek on the same controller.
                    val beforeStale = seeks.get()
                    device.runOnMainSync {
                        media.seek(earlier, 27000L)
                        media.seek(requireNotNull(media.track), 72000L)
                    }
                    await("new edition seek") { media.track?.transport?.position == 72000L }
                    assertEquals("A stale drag reached a new track", beforeStale + 1, seeks.get())
                    if (ui) {
                        click("Expand player")
                        click("Collapse player")
                        click("Expand player")
                        visible("Collapse player")
                        capture("expanded")
                        click("Next track")
                    } else device.runOnMainSync { media.skip(requireNotNull(media.track), true) }
                    await("new live item without artwork") {
                        media.track?.transport?.loading == true && media.track?.cover == null
                    }
                    assertEquals("Delayed stale seek", beforeStale + 1, seeks.get())
                    assertFalse(requireNotNull(media.track).transport.canSeek)
                    session.release()
                    await("session release") { media.track == null }
                    if (ui) visible("Not Playing")
                } finally {
                    device.runOnMainSync { media.stop() }
                }
            }
        } finally {
            if (ui) Store(device.targetContext).configureAlerts(saved)
            session.release()
        }
    }
}
