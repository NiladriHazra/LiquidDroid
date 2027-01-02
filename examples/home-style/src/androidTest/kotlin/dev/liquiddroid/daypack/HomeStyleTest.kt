package dev.liquiddroid.daypack

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeStyleTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    private fun resume() {
        ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }

    private fun awaitMode(tag: String) {
        ui.waitUntil(timeoutMillis = 12_000) {
            ui.onAllNodesWithTag(tag).fetchSemanticsNodes().size == 1
        }
    }

    @Test fun installedActivityProvidesSafeAdaptiveAndMonochromeLayers() {
        assertLauncherIcon()
    }

    @Test fun sunsetReachesTheInsideOfGlassButNotTheOpaqueAction() {
        val useGlass = androidx.compose.runtime.mutableStateOf(false)
        ui.setContent { Daypack(useGlass.value) }
        fun action() = ui.onNodeWithTag("tripAction", useUnmergedTree = true)
            .performScrollTo().captureToImage().asAndroidBitmap()
        fun toggle() = ui.onNodeWithText("Return after sunset").performScrollTo().performClick()
        val material = action()
        toggle()
        val opaque = interiorDelta(material, action())
        toggle()
        ui.runOnIdle { useGlass.value = true }
        awaitMode("glass")
        val glass = action()
        toggle()
        val response = interiorDelta(glass, action())
        report("mean absolute RGB change in button interior material=$opaque glass=$response")
        assertTrue("The opaque control changed with the lake", opaque < 1.0)
        assertTrue("Glass lost its live backdrop", response > opaque + 2.0)
    }

    @Test fun directThumbDragCanReverseOrCancelWithoutDoubleTogglingTheRow() {
        ui.setContent { Daypack(true) }
        val row = ui.onNodeWithText("Expect rain").performScrollTo()
        val thumb = ui.onNodeWithTag("thumb:Expect rain", useUnmergedTree = true)
        ui.onAllNodes(isToggleable()).assertCountEquals(2)
        row.assertIsOff()
        thumb.performTouchInput {
            down(centerLeft)
            moveTo(centerRight, 90)
            moveTo(centerLeft, 90)
            up()
        }
        row.assertIsOff()
        thumb.performTouchInput {
            down(centerLeft)
            moveTo(centerRight, 90)
            cancel()
        }
        row.assertIsOff()
        repeat(4) {
            thumb.performTouchInput { swipeRight(durationMillis = 180) }
            row.assertIsOn()
            thumb.performTouchInput { swipeLeft(durationMillis = 180) }
            row.assertIsOff()
        }
        row.performClick().assertIsOn()
        ui.onNodeWithText("View list").performScrollTo().performClick()
        ui.onNodeWithText("Rain jacket").assertExists()
    }

    @Test fun releaseContractRejectsMissingAndMistypedReplies() {
        val context = ui.activity.applicationContext
        val info = context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
        assertTrue(info.metaData.getBoolean("dev.liquiddroid.FOLLOW_HOME_STYLE"))
        val fixture = AppearanceFixture()
        val resolver = ContentResolver.wrap(fixture)
        for (value in listOf(false, true)) {
            fixture.result = Bundle().apply { putBoolean("enabled", value) }
            assertEquals(value, queryHomeGlass(resolver))
        }
        fixture.result = Bundle().apply { putString("enabled", "false") }
        assertNull(queryHomeGlass(resolver))
        fixture.result = Bundle()
        assertNull(queryHomeGlass(resolver))
        fixture.result = null
        assertNull(queryHomeGlass(resolver))
        assertEquals(5, fixture.calls)
    }

    @Test fun switchingBothWaysRetainsDraftSelectionDestinationAndChecklist() {
        val calls = AtomicInteger()
        val requested = AtomicBoolean(false)
        val onMain = AtomicBoolean(false)
        val read: (Context) -> Boolean = {
            if (Looper.myLooper() == Looper.getMainLooper()) onMain.set(true)
            calls.incrementAndGet()
            requested.get()
        }
        ui.setContent { Daypack(followHomeStyle(defaultGlass = false, read = read)) }
        ui.waitUntil(timeoutMillis = 12_000) { calls.get() == 1 }
        awaitMode("material")
        ui.onNodeWithTag("trip").performTextReplacement("Hill walk")
        ui.onNodeWithTag("trip").performTextInputSelection(TextRange(1, 4))
        ui.onNodeWithText("Expect rain").performScrollTo().performClick().assertIsOn()
        fun selection() = ui.onNodeWithTag("trip").fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        val before = selection()
        val materialAction = ui.onNodeWithText("View list").performScrollTo().captureToImage().asAndroidBitmap()
        assertEquals(1, calls.get())

        requested.set(true)
        resume()
        awaitMode("glass")
        ui.onNodeWithTag("trip").assert(hasText("Hill walk"))
        assertEquals(before, selection())
        ui.onNodeWithText("Expect rain").assertIsOn()
        val glassAction = ui.onNodeWithText("View list").performScrollTo().captureToImage().asAndroidBitmap()
        assertFalse("Both styles drew the same action", materialAction.sameAs(glassAction))
        ui.onNodeWithText("View list").performScrollTo().performClick()
        ui.onNodeWithText("Rain jacket").performScrollTo().performClick().assertIsOn()
        assertEquals(2, calls.get())

        requested.set(false)
        resume()
        awaitMode("material")
        ui.onNodeWithText("Hill walk").assertExists()
        ui.onNodeWithText("Rain jacket").assertIsOn()
        ui.onNodeWithText("Edit trip").performScrollTo().performClick()
        ui.onNodeWithTag("trip").assert(hasText("Hill walk"))
        ui.onNodeWithText("Expect rain").assertIsOn()
        assertEquals(3, calls.get())
        assertFalse(onMain.get())
    }

    @Test fun unavailableOrDeniedReadsUseTheAppsOwnDefault() {
        val calls = AtomicInteger()
        val read: (Context) -> Boolean? = {
            when (calls.incrementAndGet()) {
                1, 3 -> false
                2 -> throw SecurityException("Denied")
                else -> null
            }
        }
        ui.setContent { Daypack(followHomeStyle(defaultGlass = true, read = read)) }
        awaitMode("material")
        resume()
        awaitMode("glass")
        resume()
        awaitMode("material")
        resume()
        awaitMode("glass")
        assertEquals(4, calls.get())
    }

    @Test fun anOlderResponseCannotOverrideTheLatestResume() {
        val calls = AtomicInteger()
        val release = CountDownLatch(1)
        val returned = CountDownLatch(1)
        val read: (Context) -> Boolean = {
            if (calls.incrementAndGet() == 1) {
                release.await(20, TimeUnit.SECONDS)
                returned.countDown()
                false
            } else true
        }
        try {
            ui.setContent { Daypack(followHomeStyle(defaultGlass = false, read = read)) }
            ui.waitUntil(timeoutMillis = 12_000) { calls.get() == 1 }
            resume()
            awaitMode("glass")
        } finally {
            release.countDown()
        }
        assertTrue(returned.await(5, TimeUnit.SECONDS))
        ui.waitForIdle()
        ui.onNodeWithTag("glass").assertExists()
        assertEquals(2, calls.get())
    }
}

// An in-process resolver fixture. No test provider is registered under Liquid Home's authority.
private class AppearanceFixture : ContentProvider() {
    var result: Bundle? = null
    var calls = 0

    override fun call(authority: String, method: String, arg: String?, extras: Bundle?): Bundle? {
        assertEquals("dev.liquiddroid.launcher.appearance", authority)
        assertEquals("isGlassEnabled", method)
        assertNull(arg)
        assertNull(extras)
        calls++
        return result
    }
    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, where: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<out String>?) = 0
    override fun query(uri: Uri, projection: Array<out String>?, where: String?,
                       args: Array<out String>?, order: String?): Cursor? = null
}
