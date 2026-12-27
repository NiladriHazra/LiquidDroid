package dev.runedroid.gallery

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AboutScreenTest {
    @get:Rule val ui = createAndroidComposeRule<GalleryActivity>()

    private fun visible(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        val nodes = ui.onAllNodes(matcher, useUnmergedTree = true)
        var result: SemanticsNodeInteraction? = null
        ui.waitUntil(timeoutMillis = 15_000) {
            result = nodes.fetchSemanticsNodes(atLeastOneRootRequired = false).indices
                .firstOrNull { nodes[it].isDisplayed() }?.let { nodes[it] }
            result != null
        }
        return checkNotNull(result)
    }

    private fun tap(matcher: SemanticsMatcher) = visible(matcher).performTouchInput { click() }

    // The unmerged tree also contains the alphabetic directory behind the results.
    private fun tapResult(page: Page) =
        tap(hasText(page.detail) and hasAnyAncestor(hasTestTag("Search results")))

    private fun checkAbout() {
        visible(hasText("版本 ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")).assertIsDisplayed()
        visible(hasText("源代码")).assertIsDisplayed()
    }

    @Test fun settingsOpensAboutAndBackRestoresItsScroll() {
        tap(hasContentDescription("设置"))
        visible(hasTestTag("Settings groups")).performScrollToNode(hasText(Page.About.detail))
        tap(hasText(Page.About.detail))
        checkAbout()
        ui.activityRule.scenario.recreate()
        checkAbout()
        tap(hasContentDescription("返回"))
        visible(hasText(Page.About.detail)).assertIsDisplayed()
    }

    @Test fun aboutSearchRestoresItsQueryThenReturnsToControls() {
        tap(hasContentDescription("控件"))
        visible(hasContentDescription("空间音频")).assertIsDisplayed()
        tap(hasContentDescription("搜索"))
        visible(hasSetTextAction()).performTextInput("github")
        tapResult(Page.About)
        checkAbout()
        tap(hasContentDescription("返回"))
        visible(hasSetTextAction() and hasText("github")).assertIsDisplayed()
        tap(hasContentDescription("取消") or hasText("取消"))
        visible(hasContentDescription("空间音频")).assertIsDisplayed()
    }

    @Test fun settingsInsideSearchDoesNotMoveTheOriginalSettingsTab() {
        tap(hasContentDescription("设置"))
        visible(hasText("降低透明度")).assertIsDisplayed()
        tap(hasContentDescription("搜索"))
        visible(hasSetTextAction()).performTextInput("settings")
        tapResult(Page.Settings)
        visible(hasTestTag("Settings groups")).performScrollToNode(hasText(Page.About.detail))
        tap(hasText(Page.About.detail))
        checkAbout()
        tap(hasContentDescription("返回"))
        visible(hasText(Page.About.detail)).assertIsDisplayed()
        tap(hasContentDescription("返回"))
        visible(hasSetTextAction() and hasText("settings")).assertIsDisplayed()
        tap(hasContentDescription("取消") or hasText("取消"))
        visible(hasText("降低透明度")).assertIsDisplayed()
    }
}
