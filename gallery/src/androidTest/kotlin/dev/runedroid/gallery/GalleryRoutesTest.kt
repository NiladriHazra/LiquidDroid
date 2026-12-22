package dev.runedroid.gallery

import dev.runedroid.gallery.components.Example
import dev.runedroid.gallery.components.PickerFocus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryRoutesTest {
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
}
