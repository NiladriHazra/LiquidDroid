package dev.runedroid.gallery

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.runedroid.gallery.components.Example
import dev.runedroid.gallery.components.directoryColumns
import dev.runedroid.gallery.components.directoryGroups
import dev.liquiddroid.liquid.GalleryExample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Exercise the real launcher and the same retained tabs used by an installed app. */
@RunWith(AndroidJUnit4::class)
class ShowcaseTest {
    @get:Rule val ui = createAndroidComposeRule<GalleryActivity>()

    private fun visible(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        // Tabs can retain off-screen pages. Use the visible instance of a
        // label, never the order of the parked entries in the semantics tree.
        val nodes = ui.onAllNodes(matcher, useUnmergedTree = true)
        var visible: SemanticsNodeInteraction? = null
        ui.waitUntil(timeoutMillis = 15_000) {
            val indices = nodes.fetchSemanticsNodes(atLeastOneRootRequired = false).indices
            visible = indices.firstOrNull { nodes[it].isDisplayed() }?.let { nodes[it] }
            visible != null
        }
        return checkNotNull(visible)
    }

    private fun label(text: String) = visible(hasText(text))
    private fun icon(text: String) = visible(hasContentDescription(text))
    private fun SemanticsNodeInteraction.tap() = performTouchInput { click() }

    @Test fun directoryCoversEveryDemoAndFindsControlsByName() {
        val pages = Page.entries.filter { it != Page.Catalog && it != Page.Search }
        val indexed = Example.entries.mapNotNull { it.page }
        assertEquals(pages.toSet(), indexed.toSet())
        assertEquals(pages.size, indexed.size)
        assertEquals(Example.entries.size, Example.entries.distinctBy { it.title }.size)
        assertEquals(listOf(Example.Rune), Example.matching("nATive   gpu"))
        assertEquals(listOf(Example.Presentations), Example.matching("bottom sheet"))
        assertEquals(listOf(Example.Materials), Example.matching("常规小面板"))
        assertEquals(listOf(Example.Controls), Example.matching("liquid glass switch"))
        assertEquals(listOf(Example.Presentations), Example.matching("录音质量"))
        assertEquals(listOf(Example.Controls), Example.matching("head-tracking"))
        assertEquals(listOf(Example.Lists), Example.matching("pull to refresh"))
        val native = listOf(Example.Buttons, Example.Magnifier, Example.Morphing, Example.Study)
        assertEquals(GalleryExample.entries, Example.entries.mapNotNull { it.demo })
        assertEquals(emptyList<Example>(), Example.matching("!?"))
        assertEquals(Example.Buttons, Example.matching("buttons").first())
        assertEquals(listOf(Example.Settings), Example.matching("fps"))
        assertEquals(Example.Magnifier, Example.matching("magnifier").first())
        assertTrue(Example.matching("rune").containsAll(native))
        for (example in native) {
            assertEquals(example, Example.matching(example.title).first())
            example.open({ error("Native example routed to a tab") }, { assertEquals(example, it) })
        }
        assertEquals(emptyList<Example>(), Example.matching("toggle", titlesOnly = true))
        val browse = directoryGroups.flatMap { it.examples }
        assertEquals(Example.entries.toSet(), browse.toSet())
        assertEquals(Example.entries.size, browse.size)
        assertTrue(label("选择器").fetchSemanticsNode().boundsInRoot.bottom <
            label("实时演示").fetchSemanticsNode().boundsInRoot.top)
        label("Rune 画廊").assertIsDisplayed()
        label("Kotlin 调音台").assertIsDisplayed()
        val field = visible(hasSetTextAction() and hasAnyAncestor(hasTestTag("Component directory")))
        field.tap()
        field.performTextInput("no such example")
        label("无结果").assertIsDisplayed()
        field.performTextReplacement("toggle")
        label("开关、滑杆、分段选择与步进器").tap()
        icon("空间音频").assertIsDisplayed()
        icon("返回").tap()
        visible(hasSetTextAction() and hasText("toggle")).assertIsDisplayed()
        label("开关、滑杆、分段选择与步进器").assertIsDisplayed()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        label("Kotlin 调音台").assertIsDisplayed()
        label("Rune 画廊").assertIsDisplayed()
    }

    @Test fun searchOpensAFocusedPickerAndRestoresItsQueryAndSourceTab() {
        icon("控件").tap()
        icon("空间音频").assertIsDisplayed()
        icon("搜索").tap()
        visible(hasSetTextAction()).performTextInput("time picker")
        visible(hasText(Page.Time.detail) and hasAnyAncestor(hasTestTag("Search results"))).tap()
        visible(hasText("滚轮") or hasContentDescription("滚轮")).assertIsDisplayed()
        icon("返回").tap()
        visible(hasSetTextAction() and hasText("time picker")).assertIsDisplayed()
        label(Page.Time.detail).assertIsDisplayed()
        visible(hasContentDescription("取消") or hasText("取消")).tap()
        icon("空间音频").assertIsDisplayed()
    }

    @Test fun nestedPickerReturnsToTheOverviewBeforeBrowse() {
        openExample("选择器")
        label("日期选择器").tap()
        visible(hasText("内嵌") or hasContentDescription("内嵌")).assertIsDisplayed()
        ui.activityRule.scenario.recreate()
        visible(hasText("内嵌") or hasContentDescription("内嵌")).assertIsDisplayed()
        icon("返回").tap()
        label("拍摄活动").assertIsDisplayed()
        icon("返回").tap()
        visible(hasText(Page.Pickers.label) and hasAnyAncestor(hasTestTag("Component directory"))).assertIsDisplayed()
    }

    @Test fun sidebarRetainsPrimaryAndSecondaryKeywordMatchesExactlyOnce() {
        for (query in listOf("", "slider", "toggle", "blur", "transparency", "audio", "bottom sheet", "xyz")) {
            val (primary, other) = sidebarMatches(query, tabs)
            val found = primary.mapNotNull { tab -> Example.entries.singleOrNull { it.page == tab.key } } + other
            assertEquals(query, Example.matching(query).toSet(), found.toSet())
            assertEquals(query, found.size, found.distinct().size)
        }
        assertEquals(listOf(Page.Catalog), sidebarMatches("browse", tabs).first.map { it.key })
    }

    @Test fun directoryLayoutSurvivesRecreationAndKeepsTheSameDestinations() {
        icon("列表视图").tap()
        try {
            val mixer = label("Kotlin 调音台").fetchSemanticsNode().boundsInRoot
            val gallery = label("Rune 画廊").fetchSemanticsNode().boundsInRoot
            assertTrue("List should put the mixer below the gallery", mixer.top >= gallery.bottom)
            ui.activityRule.scenario.recreate()
            icon("网格视图").assertIsDisplayed()
            label("自适应玻璃").assertIsDisplayed()
        } finally {
            icon("网格视图").tap()
        }
        icon("列表视图").assertIsDisplayed()
        label("体验原生 GPU 渲染器").assertIsDisplayed()
    }

    @Test fun materialButtonReleasesStayOnTheSameBackdrop() {
        icon("材质").tap()
        val list = visible(hasScrollToIndexAction() and hasAnyDescendant(hasText("常规小面板")))
        list.performScrollToIndex(6)
        val origin = label("醒目玻璃").fetchSemanticsNode().boundsInRoot
        // Sample only the exposed margin, away from the toolbar and button glow.
        fun margin(): List<Int> {
            val frame = ui.onRoot().captureToImage().asAndroidBitmap()
            return (1..7).map { frame.getPixel(2, frame.height * (it + 3) / 14) }
        }
        val before = margin()
        for (name in listOf("玻璃", "醒目玻璃")) {
            label(name).performTouchInput {
                down(center)
                advanceEventTime(180)
                up()
            }
            ui.waitForIdle()
            org.junit.Assert.assertEquals(origin, label("醒目玻璃").fetchSemanticsNode().boundsInRoot)
            org.junit.Assert.assertEquals(before, margin())
        }
    }

    private fun openExample(title: String) {
        val directory = hasTestTag("Component directory")
        val list = visible(directory and hasScrollToIndexAction())
        // Scroll by the grid's actual lazy key. Walking a full viewport at a time can
        // skip a short row between sections. Each heading starts a new set of rows.
        val columns = ui.runOnUiThread {
            val config = ui.activity.resources.configuration
            directoryColumns(config.screenWidthDp, config.fontScale)
        }
        val row = directoryGroups.flatMap { it.examples.chunked(columns) }
            .single { entries -> entries.any { it.title == title } }
        list.performScrollToKey(row.first())
        visible(hasText(title) and hasAnyAncestor(directory)).assertIsDisplayed().tap()
    }

    private fun windowGeometry(): String = ui.runOnUiThread {
        val window = ui.activity.window
        val root = window.decorView
        val content = root.findViewById<android.view.View>(android.R.id.content)
        val loc = IntArray(2)
        content.getLocationInWindow(loc)
        "window=${root.width}×${root.height} content=${content.width}×${content.height} " +
            "origin=${loc.contentToString()} insets=${root.rootWindowInsets?.getInsets(android.view.WindowInsets.Type.systemBars())}"
    }

    @Test fun adaptivePaneTracksAndRestoresItsPosition() {
        icon("材质").tap()
        label("自适应玻璃").tap()
        val surface = icon("自适应玻璃表面")
        val start = surface.fetchSemanticsNode().boundsInRoot.center
        surface.performTouchInput { swipe(center, center + Offset(0f, -height * .72f), 360) }
        ui.waitForIdle()
        val finish = surface.fetchSemanticsNode().boundsInRoot.center
        assertTrue("Surface did not follow finger", finish.y < start.y - 30f)
        val geometry = windowGeometry()
        ui.activityRule.scenario.recreate()
        val restored = icon("自适应玻璃表面")
        // Wait for a full-window layout before comparing the displacement.
        android.util.Log.i("RuneParity",
            "before $finish $geometry after ${restored.fetchSemanticsNode().boundsInRoot.center} ${windowGeometry()}")
        ui.waitUntil(timeoutMillis = 5_000) {
            windowGeometry() == geometry &&
                (finish - restored.fetchSemanticsNode().boundsInRoot.center).getDistance() < 4f
        }
        ui.waitForIdle()
        val after = restored.fetchSemanticsNode().boundsInRoot.center
        assertTrue("Pane moved after restoration ($finish -> $after)", (finish - after).getDistance() < 4f)
        org.junit.Assert.assertEquals(geometry, windowGeometry())
        icon("返回").tap()
        label("常规小面板").assertIsDisplayed()
    }

    @Test fun albumPagerSynchronizesTheScrubberAndRestoresSelection() {
        openExample("指示器")
        val track = label("北码头")
        track.performTouchInput {
            val span = ui.density.density * 115f
            swipe(center + Offset(span, 0f), center - Offset(span, 0f), 350)
        }
        label("黄金时刻").assertIsDisplayed()
        val selected = SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.StateDescription,
            "Track 5 of 16, Golden Hour",
        )
        visible(selected)
        ui.activityRule.scenario.recreate()
        label("黄金时刻").assertIsDisplayed()
        visible(selected)
    }

    @Test fun noteTextAndTitleSurviveRecreation() {
        openExample("文字编辑")
        icon("标题").performTextReplacement("Tide log")
        icon("备注").performTextReplacement("Low tide\nHigh tide")
        label("18 characters").assertIsDisplayed()
        ui.activityRule.scenario.recreate()
        icon("标题").assertTextEquals("Tide log")
        icon("备注").assertTextEquals("Low tide\nHigh tide")
    }

    @Test fun messageActionsFollowTheSelectedBubbleAndSurviveRecreation() {
        openExample("消息")
        label("我给你留了靠窗的座位。").performTouchInput { longClick() }
        // The text enters the popup while the menu is still scaling from the bubble.
        // Touch the enabled action row once the window and spring are settled.
        label("置顶").assertIsDisplayed()
        ui.waitForIdle()
        visible(hasClickAction() and isEnabled() and hasAnyDescendant(hasText("置顶"))).tap()
        label("已置顶").assertIsDisplayed()
        icon("新消息").performTextInput("See you there.")
        icon("加入预览").tap()
        label("See you there.").assertIsDisplayed()
        ui.activityRule.scenario.recreate()
        label("已置顶").assertIsDisplayed()
        label("See you there.").assertIsDisplayed()
    }

    @Test fun hiddenPagesKeepValuesAndSearchReturnsToTheActiveTab() {
        icon("控件").tap()
        val switch = icon("空间音频")
        switch.assertIsOn().tap()
        switch.assertIsOff()
        icon("头部追踪").assertIsNotEnabled()
        icon("搜索").tap()
        visible(hasContentDescription("取消") or hasText("取消")).tap()
        icon("空间音频").assertIsOff()
        icon("设置").tap()
        label("降低透明度").assertIsDisplayed()
        icon("控件").tap()
        icon("空间音频").assertIsOff()
    }

    @Test fun fpsSwitchIsOptionalAndSurvivesRecreation() {
        assertEquals(120, sampledFps(60, 500))
        assertEquals(48, sampledFps(36, 750))
        assertEquals(null, sampledFps(0, 500))
        assertEquals(null, sampledFps(10, 0))
        assertEquals(false, GalleryOptions().showFps)
        icon("设置").tap()
        icon("显示帧率").assertIsOff().tap()
        try {
            icon("显示帧率").assertIsOn()
            ui.activityRule.scenario.recreate()
            icon("显示帧率").assertIsOn()
        } finally {
            icon("显示帧率").tap()
        }
        icon("显示帧率").assertIsOff()
    }

    @Test fun gallerySheetAndAlertReturnToTheSamePage() {
        openExample("弹窗展示")
        label("输入").tap()
        label("音频输入").assertIsDisplayed()
        label("USB").tap()
        label("USB").assertIsDisplayed()
        label("重置预设").tap()
        label("重置这个预设？").assertIsDisplayed()
        label("取消").tap()
        label("USB").assertIsDisplayed()
        icon("返回").tap()
        label("弹窗展示").assertIsDisplayed()
    }
}
