package com.rm.infill.ui

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WindowLayoutTest {
    @Test
    fun menuTakesTwoColumnsWhenOneDoesNotFit() {
        assertEquals(MenuShape(2, tight = true), menuShape(860.dp, 390.dp, 11))
        assertEquals(MenuShape(2, tight = false), menuShape(620.dp, 540.dp, 11))
        assertEquals(MenuShape(1, tight = false), menuShape(400.dp, 860.dp, 11))
        assertEquals(MenuShape(1, tight = false), menuShape(1280.dp, 800.dp, 11))
        assertEquals(MenuShape(1, tight = false), menuShape(1920.dp, 1080.dp, 11))
    }

    @Test
    fun graphGoesBesideItsButtonsInAShortWideWindow() {
        assertTrue(graphBeside(860.dp, 390.dp))
        assertTrue(graphBeside(620.dp, 540.dp))
        assertFalse(graphBeside(400.dp, 860.dp))
        assertFalse(graphBeside(1280.dp, 800.dp))
        assertFalse(graphBeside(1920.dp, 1080.dp))
    }

    @Test
    fun firstScreenPutsItsTitleBesideTheButtonsOnAPhoneOnItsSide() {
        assertTrue(startBeside(860.dp, 390.dp))
        assertFalse(startBeside(620.dp, 540.dp))
        assertFalse(startBeside(400.dp, 860.dp))
    }

    @Test
    fun chartLabelGoesLeftWhereThereIsNoRoomOnTheRight() {
        assertEquals(103f, chartLabelX(x = 100f, label = 40f, width = 300f, pad = 3f))
        assertEquals(247f, chartLabelX(x = 290f, label = 40f, width = 300f, pad = 3f))
        assertEquals(0f, chartLabelX(x = 20f, label = 40f, width = 50f, pad = 3f))
    }

    @Test
    fun windowsGetMoreColumnsOnWiderScreens() {
        assertEquals(3, windowColumns(1920.dp))
        assertEquals(3, windowColumns(1280.dp))
        assertEquals(2, windowColumns(800.dp))
        assertEquals(2, windowColumns(860.dp))
        assertEquals(1, windowColumns(620.dp))
        assertEquals(1, windowColumns(400.dp))
        // A window docked at one side.
        assertEquals(1, windowColumns(380.dp))
    }

    @Test
    fun newTownsHoldElectionsUnlessSandboxOrSwitched() {
        assertTrue(electionsDefault(picked = null, sandbox = false))
        assertFalse(electionsDefault(picked = null, sandbox = true))
        // Switched by hand, it stays as it was put.
        assertTrue(electionsDefault(picked = true, sandbox = true))
        assertFalse(electionsDefault(picked = false, sandbox = false))
    }

    private fun split(columns: Int, vararg heights: Int) = splitColumns(heights.toList(), columns, gap = 10).toList()

    @Test
    fun columnsComeOutLevelInOrder() {
        assertEquals(listOf(0), split(1, 100, 100, 100))
        assertEquals(listOf(0, 2), split(2, 100, 100, 100, 100))
        // On a tie the first column is the taller.
        assertEquals(listOf(0, 2), split(2, 100, 100, 100))
        assertEquals(listOf(0, 2, 3), split(3, 100, 100, 300, 200))
        // A tall section has a column to itself, and the rest stay even.
        assertEquals(listOf(0, 1, 2), split(3, 100, 500, 100, 100, 100))
        assertEquals(listOf(0, 2, 4), split(3, 100, 100, 100, 100, 100, 100))
    }

    @Test
    fun noColumnIsEmpty() {
        assertEquals(listOf(0, 1), split(3, 100, 100))
        assertEquals(listOf(0), split(3, 100))
        assertEquals(listOf(0), split(3))
        assertEquals(listOf(0, 1, 2), split(3, 900, 10, 10))
    }

    @Test
    fun theSplitStaysUntilItIsWellOut() {
        val last = intArrayOf(0, 2)
        val best = intArrayOf(0, 1)
        assertEquals(last.toList(), keepSplit(listOf(100, 110, 120), last, best, gap = 10, slack = 48).toList())
        assertEquals(best.toList(), keepSplit(listOf(100, 110, 20), last, best, gap = 10, slack = 0).toList())
        assertEquals(best.toList(), keepSplit(listOf(300, 100, 120), last, best, gap = 10, slack = 48).toList())
        assertEquals(best.toList(), keepSplit(listOf(100, 110), last, best, gap = 10, slack = 500).toList())
    }

    @Test
    fun graphsTakeTheRoomOnALargeScreen() {
        assertEquals(GraphShape(true, 1100.dp, 540.dp), graphShape(1920.dp, 1080.dp))
        assertEquals(GraphShape(true, 1100.dp, 400.dp), graphShape(1280.dp, 800.dp))
        assertEquals(GraphShape(true, GRAPHS_WIDE, 180.dp), graphShape(860.dp, 390.dp))
        assertEquals(GraphShape(false, WINDOW_WIDTH, 180.dp), graphShape(800.dp, 1280.dp))
        assertEquals(GraphShape(false, WINDOW_WIDTH, 180.dp), graphShape(400.dp, 860.dp))
    }

    @Test
    fun windowsDockOnlyOnLargeWideScreens() {
        assertTrue(windowsDock(1920.dp, 1080.dp))
        assertTrue(windowsDock(1280.dp, 800.dp))
        assertTrue(windowsDock(1100.dp, 600.dp))
        assertFalse(windowsDock(1099.dp, 800.dp))
        assertFalse(windowsDock(1200.dp, 599.dp))
        assertFalse(windowsDock(800.dp, 1280.dp))
        assertFalse(windowsDock(860.dp, 390.dp))
        assertFalse(windowsDock(620.dp, 540.dp))
        assertFalse(windowsDock(400.dp, 860.dp))
        // One column, and the graph under its buttons.
        assertEquals(1, windowColumns(DOCK_WIDTH))
        assertEquals(GraphShape(false, DOCK_WIDTH, 300.dp), graphShape(1920.dp, 1080.dp, docked = true))
    }

    @Test
    fun onePanelDocksAtATime() {
        val p = SidePanels()
        p.show(SidePanel.Budget, docks = true)
        p.show(SidePanel.People, docks = true)
        assertEquals(setOf(SidePanel.People), p.open)
        p.inspect(3, 4, docks = true)
        assertEquals(emptySet(), p.open)
        assertEquals(3 to 4, p.inspected)
        p.show(SidePanel.Graphs, docks = true)
        assertEquals(setOf(SidePanel.Graphs), p.open)
        assertEquals(null, p.inspected)
    }

    @Test
    fun windowsStackOnSmallScreensAndSettleOnLargeOnes() {
        val p = SidePanels()
        p.inspect(3, 4, docks = false)
        p.show(SidePanel.People, docks = false)
        p.show(SidePanel.Budget, docks = false)
        assertEquals(setOf(SidePanel.People, SidePanel.Budget), p.open)
        assertEquals(3 to 4, p.inspected)
        p.settle()
        assertEquals(setOf(SidePanel.Budget), p.open)
        assertEquals(null, p.inspected)
        p.close(SidePanel.Budget)
        p.inspect(5, 6, docks = false)
        p.settle()
        assertEquals(5 to 6, p.inspected)
    }

    @Test
    fun theKeysFollowFromOnePanelToTheNextOnce() {
        val p = SidePanels()
        p.show(SidePanel.People, docks = true)
        assertFalse(p.takeKeys())
        p.show(SidePanel.Opinion, docks = true, keys = true)
        assertTrue(p.takeKeys())
        assertFalse(p.takeKeys())
    }

    @Test
    fun aDockedWindowKeepsItsHeightThroughSmallChanges() {
        assertEquals(300, dockHeight(300, last = 0, slack = 72, room = 600))
        assertEquals(300, dockHeight(260, last = 300, slack = 72, room = 600))
        assertEquals(320, dockHeight(320, last = 300, slack = 72, room = 600))
        assertEquals(200, dockHeight(200, last = 300, slack = 72, room = 600))
        // Never past the bottom, even when the screen shrinks.
        assertEquals(600, dockHeight(900, last = 0, slack = 72, room = 600))
        assertEquals(250, dockHeight(260, last = 300, slack = 72, room = 250))
    }

    @Test
    fun namedTilesGoInTheFewestLevelRows() {
        fun tiles(count: Int, width: Int = 800, room: Int = 180) = trayTiles(width, room, count, gap = 4, least = 116, most = 220) { 50 }
        // All in one row, no wider than the most.
        assertEquals(TrayTiles(3, 220, 50), tiles(3))
        // Six would fit across, but four and three is more even.
        assertEquals(TrayTiles(4, 197, 50), tiles(7))
        assertEquals(TrayTiles(5, 156, 50), tiles(10))
        // Four rows don't fit the height, so it's only pictures.
        assertEquals(3, (18 + tiles(18)!!.across - 1) / tiles(18)!!.across)
        assertEquals(null, tiles(19))
        assertEquals(null, tiles(0))
    }

    @Test
    fun namedTilesAreWideEnoughForTheirNames() {
        // Two lines under 180, and none under 150.
        val high = { w: Int -> if (w < 150) null else if (w < 180) 60 else 50 }
        assertEquals(TrayTiles(5, 156, 60), trayTiles(800, 200, 10, 4, 116, 220, high))
        assertEquals(null, trayTiles(140, 200, 2, 4, 116, 220, high))
    }

    @Test
    fun theTrayGoesBetweenAPanelAndTheTools() {
        assertEquals(520.dp, trayWidth(large = false))
        assertEquals(900.dp, trayWidth(large = true))
        assertTrue(trayClearsRail(1920.dp - DOCK_WIDTH - DOCK_GAP))
        assertTrue(trayClearsRail(1280.dp))
        assertFalse(trayClearsRail(1280.dp - DOCK_WIDTH - DOCK_GAP))
        assertFalse(trayClearsRail(800.dp))
    }

    @Test
    fun namesKeepToTheirShareAndPicturesTakeTheRest() {
        // 200 of a 600 screen, with 80 gone on the tabs and the line.
        assertEquals(120, namedRoom(share = 200, total = 560, left = 480))
        assertEquals(0, namedRoom(share = 60, total = 560, left = 480))
        // Never more than there is.
        assertEquals(100, namedRoom(share = 400, total = 150, left = 100))
    }

    @Test
    fun eraTilesStayFourAcrossOnPhones() {
        // The room in the window is 56 dp less than the screen.
        for (screen in 368..399) {
            val tiles = eraTiles(screen.dp - 56.dp)
            assertTrue(tiles.width * 4 + tiles.gap * 3 <= screen.dp - 56.dp, "$screen")
            assertTrue(tiles.width >= 77.dp, "$screen")
        }
        assertEquals(EraTiles(80.dp, 8.dp), eraTiles(400.dp))
        assertEquals(EraTiles(80.dp, 8.dp), eraTiles(280.dp))
    }
}
