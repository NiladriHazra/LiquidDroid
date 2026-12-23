package dev.runedroid.gallery

import dev.runedroid.gallery.components.Example
import dev.runedroid.gallery.components.PickerFocus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryRoutesTest {
    @Test fun aDirectoryResultPushesEvenWhenTheSamePageHasADockButton() {
        val directory = GalleryRoutes()
        for (page in resultRoots) {
            val result = directory.follow(Page.Catalog, page)
            assertEquals(listOf(Page.Catalog, page), result.path)
            assertEquals(directory, result.back())
            assertFalse(changesTab(Page.Catalog, Page.Catalog, page))
            assertFalse(changesTab(Page.Search, Page.Search, page))
            assertEquals(listOf(page), result.select(page).path)
        }
        val settings = directory.follow(Page.Catalog, Page.Settings)
        assertEquals(settings, settings.follow(Page.Settings, Page.About).back())
    }

    @Test fun pickerLinksReturnToTheEntryPoint() {
        val root = GalleryRoutes()
        val overview = root.follow(Page.Catalog, Page.Pickers)
        for (focus in PickerFocus.entries) {
            val page = Page.entries.single { it.picker == focus }
            val entry = Example.entries.single { it.page == page }
            assertEquals(entry, Example.matching(entry.title).first())
            assertEquals(root, root.follow(Page.Catalog, page).back())
            if (focus == PickerFocus.Overview) continue
            val nested = overview.follow(Page.Pickers, page)
            assertEquals(listOf(Page.Catalog, Page.Pickers, page), nested.path)
            assertEquals(overview, nested.back())
            assertEquals(root, nested.backTo(listOf(Page.Catalog)))
            assertEquals(nested, nested.backTo(listOf(Page.Search)))
            assertFalse(changesTab(Page.Pickers, page))
            assertFalse(changesTab(page, Page.Pickers))
        }
    }

    @Test fun searchRemembersItsSourceAndSupportsNestedResults() {
        val source = GalleryRoutes().open(Page.Adaptive)
        val search = source.select(Page.Search)
        val overview = search.follow(Page.Search, Page.Pickers)
        val child = overview.follow(Page.Pickers, Page.Calendar)
        assertEquals(listOf(Page.Search, Page.Pickers, Page.Calendar), child.path)
        assertEquals(overview, child.back())
        assertEquals(search, child.backTo(listOf(Page.Search)))
        assertEquals(search, search.follow(Page.Search, Page.Controls).back())
        assertEquals(source, search.back())
        assertEquals(child, child.follow(Page.Search, Page.Timer))
    }

    @Test fun repeatedTabsKeepTheirDetailsUntilReselected() {
        val details = GalleryRoutes().open(Page.Pickers).follow(Page.Pickers, Page.Date)
        val controls = details.select(Page.Controls)
        assertEquals(details, controls.back())
        assertEquals(details, controls.select(Page.Catalog))
        assertEquals(listOf(Page.Catalog), details.select(Page.Catalog).path)
        assertTrue(changesTab(Page.Date, Page.Controls))
        assertTrue(changesTab(Page.Date, Page.MonthYear))
        assertFalse(changesTab(Page.Glass, Page.Adaptive))
    }

    @Test fun fullNamesAndPickerAliasesOpenTheCorrectScreen() {
        for ((term, entry) in mapOf(
            "date picker" to Example.Date, "time picker" to Example.Time,
            "colour picker" to Example.Color, "eyedropper" to Example.Color,
            "calendar" to Example.Calendar, "countdown" to Example.Countdown,
            "timer" to Example.Timer, "wheels" to Example.Wheels,
        )) {
            assertEquals(term, entry, Example.submitted(term, Example.matching(term)))
        }
    }

    @Test fun aboutStaysUnderSettingsAndRestoresThePreviousTab() {
        val details = GalleryRoutes().open(Page.Pickers).follow(Page.Pickers, Page.Time)
        val settings = details.select(Page.Settings)
        val about = settings.follow(Page.Settings, Page.About)
        assertEquals(listOf(Page.Settings, Page.About), about.path)
        assertEquals(settings, about.select(Page.Settings))
        assertEquals(settings, about.back())
        assertEquals(details, about.back().back())
        assertEquals(about, about.select(Page.Controls).select(Page.Settings))
        assertEquals(about, about.follow(Page.Settings, Page.About))
        assertFalse(changesTab(Page.Settings, Page.About))
        assertFalse(changesTab(Page.About, Page.Settings))
        assertTrue(changesTab(Page.Catalog, Page.About))
        assertEquals(about, details.open(Page.About))
    }

    @Test fun aboutFromSearchKeepsTheQueryStackAndTheLaunchingDetail() {
        val source = GalleryRoutes().open(Page.Adaptive)
        val search = source.select(Page.Search)
        val result = search.follow(Page.Search, Page.About)
        assertEquals(listOf(Page.Search, Page.About), result.path)
        assertEquals(search, result.back())
        assertEquals(source, result.back().back())
        val settings = search.follow(Page.Search, Page.Settings)
        assertEquals(settings, settings.follow(Page.Settings, Page.About).back())
        assertEquals(search, settings.follow(Page.Settings, Page.About).backTo(listOf(Page.Search)))
        for (term in listOf("About", "GitHub", "Apache", "version", "notices")) {
            assertEquals(term, Example.About, Example.submitted(term, Example.matching(term)))
        }
    }
}
