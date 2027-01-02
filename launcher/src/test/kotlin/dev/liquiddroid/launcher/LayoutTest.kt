package dev.liquiddroid.launcher

import org.junit.Assert.*
import org.junit.Test

class LayoutTest {
    private val ids = (1..55).map { "org.app$it/org.app$it.Main" }
    private val initial = Layout.initial(ids, listOf(ids[2], ids[5], ids[3], ids[1]))

    @Test fun foldersRoundTripAndFollowAnchorAcrossPagesAndDock() {
        val root = initial.cells.getValue(2)
        val child = initial.cells.getValue(4)
        val paired = initial.group(child, 2)
        assertNull(paired.slotOf(child))
        assertEquals(listOf(child), paired.folders[root])
        val moved = paired.move(root, -4).move(root, 17)
        assertEquals(moved, Layout.restore(moved.encode()))
        assertEquals(17, moved.slotOf(root))
        assertEquals(child, moved.unpin(root).cells[17])
        assertEquals(initial, paired.split(root))
        assertEquals(initial, paired.move(child, 4))
    }

    @Test fun foldersNeverDuplicatePinsOrNestAndRejectInvalidDestinations() {
        val group = Layout.initial(listOf("a", "b", "c", "d", "e"), emptyList())
            .group("b", 0).group("c", 0).group("d", 0)
        assertSame(group, group.group("a", 4))
        assertSame(group, group.group("e", 0))
        assertSame(group, group.group("e", 17))
        val promoted = group.unpin("a")
        assertEquals(listOf("c", "d"), promoted.folders["b"])
        val restored = Layout.restore("0:a\tb\tc\tc\n1:b\n2:x\ta\tc")
        assertEquals(mapOf("a" to listOf("c")), restored.folders)
        assertEquals(mapOf(0 to "a", 1 to "b", 2 to "x"), restored.cells)
    }

    @Test fun iconPreloadIsBoundedToNeighborPagesAndSkipsHolesAndDock() {
        val all = (0..140).map { "pkg/$it" }
        val layout = Layout.initial(all, all.take(4)).unpin(all[25])
        assertEquals((20..43).filter { it != 25 }.map(all::get), layout.neighborIcons(0))
        assertEquals(((44..67) + (4..19)).map(all::get), layout.neighborIcons(1))
        assertEquals(48, layout.neighborIcons(3).size)
        assertEquals(24, layout.neighborIcons(layout.pageCount - 1).size)
        assertTrue(layout.neighborIcons(layout.pageCount).isEmpty())
        assertTrue(layout.neighborIcons(-1).isEmpty())
        assertTrue(Layout(emptyMap()).neighborIcons(0).isEmpty())
    }

    @Test fun returningFromSettingsWarmsJustTheRelevantPageAndDock() {
        val cells = Layout(mapOf(-4 to "dock", -1 to "last", 0 to "first", 15 to "end",
            16 to "next", 38 to "hole", 40 to "third"))
        assertEquals(listOf("dock", "last", "first", "end"), cells.pageIcons(0, true).toList())
        assertEquals(listOf("dock", "last", "next", "hole"), cells.pageIcons(1, true).toList())
        assertEquals(setOf("dock", "last"), cells.pageIcons(1, false))
        assertEquals(setOf("dock", "last"), cells.pageIcons(cells.pageCount, true))
        assertTrue(Layout(emptyMap()).pageIcons(0, true).isEmpty())
    }

    @Test fun favoritesHaveStableOrderAndAreNotDuplicated() {
        val layout = Layout.initial(ids, listOf(ids[4], ids[4], "missing", ids[0]))
        assertEquals(ids[4], layout.cells[-4])
        assertEquals(ids[0], layout.cells[-3])
        assertEquals(-2, layout.vacantDock())
        assertEquals(ids[1], layout.cells[0])
        assertEquals(ids.size, layout.cells.size)
        assertEquals(ids.toSet(), layout.cells.values.toSet())
    }

    @Test fun pageBoundariesRespectTwoWidgetRows() {
        assertEquals(1, Layout(emptyMap()).pageCount)
        assertEquals(0, pageOf(-2))
        assertEquals(0, pageOf(15))
        assertEquals(1, pageOf(16))
        assertEquals(1, pageOf(39))
        assertEquals(2, pageOf(40))
        assertEquals(3, initial.pageCount)
        repeat(100) { page ->
            assertEquals(page, pageOf(pageStart(page)))
            assertEquals(page, pageOf(pageStart(page + 1) - 1))
        }
    }

    @Test fun controlsSettleByTravelWithFastReversalAndSafeFallback() {
        assertFalse(keepControlsOpen(.24f, 60f, false))
        assertTrue(keepControlsOpen(.31f, 0f, false))
        assertTrue(keepControlsOpen(.83f, -90f, true))
        assertFalse(keepControlsOpen(.69f, 0f, true))
        assertFalse(keepControlsOpen(.86f, -910f, false))
        assertTrue(keepControlsOpen(.16f, 920f, true))
        assertFalse(keepControlsOpen(.1f, Float.NaN, false))
    }

    @Test fun pagingOnlyAtPhysicalEdgesAndMirrorsInRtl() {
        assertEquals(-1, pageEdge(8f, 400, false))
        assertEquals(0, pageEdge(32f, 400, false))
        assertEquals(1, pageEdge(395f, 400, false))
        assertEquals(-1, pageEdge(395f, 400, true))
        assertEquals(0, pageEdge(Float.NaN, 400, true))
        assertEquals(0, pageEdge(0f, 0, false))
    }

    @Test fun swapAcrossDockAndPageIsReversible() {
        assertNull(initial.vacantDock())
        val favorite = initial.cells.getValue(-4)
        val desktop = initial.cells.getValue(16)
        val moved = initial.move(desktop, -4)
        assertEquals(favorite, moved.cells[16])
        assertEquals(initial, moved.move(desktop, 16))
        assertSame(moved, moved.move(desktop, -4))
    }

    @Test fun movingToNewPagePreservesHolesThroughRestart() {
        val id = initial.cells.getValue(6)
        val moved = initial.move(id, pageStart(3))
        assertEquals(4, moved.pageCount)
        val loaded = Layout.restore(moved.encode())
        assertEquals(moved, loaded)
        assertEquals(6, loaded.vacantHome())
        assertEquals(3, loaded.unpin(id).pageCount)
        assertNull(loaded.unpin(id).slotOf(id))
    }

    @Test fun addingLibraryAppOverOccupiedSlotPreservesDisplacedApp() {
        val fresh = "org.other/org.other.Main"
        val slot = initial.vacantHome()
        val updated = initial.move(fresh, -1)
        assertEquals(initial.cells[-1], updated.cells[slot])
        assertEquals(fresh, updated.cells[-1])
        assertEquals(initial.cells.size + 1, updated.cells.size)
    }

    @Test fun invalidRowsAndDuplicateAppsCannotCorruptLayout() {
        assertEquals(Layout(emptyMap()), Layout.restore(""))
        val result = Layout.restore("-8:bad\n6:ok\n5:ok\n2:\n7:other\n6:duplicate\nhi\n99")
        assertEquals(mapOf(6 to "ok", 7 to "other"), result.cells)
    }

    @Test fun manyMovesNeverLoseOrDuplicateAnActivity() {
        var layout = initial
        val random = java.util.Random(27)
        repeat(500) {
            layout = layout.move(ids[random.nextInt(ids.size)], random.nextInt(88) - 4)
            assertEquals(ids.size, layout.cells.size)
            assertEquals(ids.toSet(), layout.cells.values.toSet())
            assertEquals(layout, Layout.restore(layout.encode()))
        }
    }

    @Test fun controlReorderingMovesWithoutDiscardingNeighbors() {
        val tools = listOf(Tool.Alarm, Tool.Camera, Tool.Battery, Tool.Home)
        val moved = tools.reorder(0, 2)
        assertEquals(listOf(Tool.Camera, Tool.Battery, Tool.Alarm, Tool.Home), moved)
        assertEquals(tools, moved.reorder(2, 0))
        assertSame(tools, tools.reorder(-1, 3))
        assertSame(tools, tools.reorder(2, 4))
    }
}
