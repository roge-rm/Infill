package com.rm.infill.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WayInTest {
    /** Homes and shops along a street, out to the edge of the map or stopping short of it. */
    private fun town(toEdge: Boolean, island: Boolean = false): City {
        val c = City(5, 64, 64, TerrainOptions(water = 0, trees = 0, river = false)).also { it.disasterLevel = 0 }
        val m = c.map
        if (island) {
            for (i in 0 until m.size) if (i % m.width < 4 || i % m.width >= 60 || i / m.width < 4 || i / m.width >= 60) m.terrain[i] = Terrain.WATER
        }
        c.apply(Action.BuildRoad(Action.roadPath(m, if (toEdge) 0 else 10, 30, 50, 30, true)))
        c.apply(Action.PlaceZone(12, 27, 48, 29, Zone.RESIDENTIAL))
        c.apply(Action.PlaceZone(12, 31, 30, 33, Zone.COMMERCIAL))
        repeat(12) { repeat(31) { c.tick() } }
        return c
    }

    @Test
    fun nobodyMovesInWithoutAWayIn() {
        val shut = town(toEdge = false)
        assertEquals(0, shut.stats.population)
        assertTrue(shut.advice.any { it.kind == AdviceKind.NO_WAY_IN })
        val open = town(toEdge = true)
        assertTrue(open.stats.population > 0)
        assertTrue(open.advice.none { it.kind == AdviceKind.NO_WAY_IN })
    }

    @Test
    fun anIslandWithNoLandAtTheEdgeStillGrows() {
        val c = town(toEdge = false, island = true)
        assertTrue(c.stats.population > 0)
    }

    @Test
    fun aPausedTownKnowsItsWayInAtOnce() {
        val c = City(5, 64, 64, TerrainOptions(water = 0, trees = 0, river = false))
        assertTrue(!c.hasWayIn())
        val street = Action.BuildRoad(Action.roadPath(c.map, 0, 30, 20, 30, true))
        assertTrue(c.apply(street).ok)
        assertTrue(c.hasWayIn() && c.wayInNow)
        c.undo()
        assertTrue(!c.hasWayIn() && !c.wayInNow)
        c.redo()
        assertTrue(c.hasWayIn() && c.wayInNow)
        // Kept in town, and led out again.
        val edge = c.map.index(0, 30)
        assertTrue(c.apply(Action.LinkOut(edge, false)).ok)
        assertTrue(!c.hasWayIn() && !c.wayInNow)
        assertTrue(c.apply(Action.LinkOut(edge, true)).ok)
        assertTrue(c.hasWayIn() && c.wayInNow)
    }

    @Test
    fun workingOutTheWayInEarlyChangesNothing() {
        // The same town twice, with and without it, changed between days, saved at the end.
        fun grow(atOnce: Boolean): ByteArray {
            val c = City(5, 64, 64, TerrainOptions(water = 0, trees = 0, river = false))
            c.wayInAtOnce = atOnce
            fun days(n: Int) = repeat(n) { c.tick() }
            fun path(x0: Int, y0: Int, x1: Int, y1: Int) = Action.roadPath(c.map, x0, y0, x1, y1, true)
            c.apply(Action.BuildRoad(path(10, 30, 50, 30)))
            c.apply(Action.PlaceZone(12, 27, 48, 29, Zone.RESIDENTIAL))
            days(40)
            c.apply(Action.BuildRail(path(0, 40, 40, 40)))
            c.apply(Action.PlaceBuilding(BuildingType.STATION, 20, 41))
            assertEquals(atOnce, c.hasWayIn())
            days(40)
            c.apply(Action.BuildRoad(path(0, 30, 10, 30)))
            c.undo()
            c.redo()
            days(90)
            assertTrue(c.stats.population > 0)
            return SaveGame.write(c)
        }
        assertTrue(grow(true).contentEquals(grow(false)))
    }

    @Test
    fun aLinkedTownLeavesItsRailwayForTheNextDay() {
        fun grow(atOnce: Boolean): List<ByteArray> {
            val c = City(5, 64, 64, TerrainOptions(water = 0, trees = 0, river = false))
            c.wayInAtOnce = atOnce
            val saves = ArrayList<ByteArray>()
            fun days(n: Int) {
                repeat(n) { c.tick() }
                saves += SaveGame.write(c)
            }
            fun path(x0: Int, y0: Int, x1: Int, y1: Int) = Action.roadPath(c.map, x0, y0, x1, y1, true)
            assertTrue(c.apply(Action.BuildRoad(path(0, 30, 50, 30))).ok)
            assertTrue(c.apply(Action.PlaceZone(12, 27, 48, 29, Zone.RESIDENTIAL)).ok)
            assertTrue(c.apply(Action.BuildRail(path(0, 32, 40, 32))).ok)
            assertTrue(c.apply(Action.PlaceBuilding(BuildingType.STATION, 20, 33)).ok)
            assertEquals(atOnce, c.hasWayIn())
            days(1)
            assertTrue(c.hasWayIn())
            assertTrue(c.railLinked(c.buildingAt(20, 33)!!))
            days(60)
            // The road shut and the station's line cut in one sitting: each answer is right at once.
            val edge = c.map.index(0, 30)
            assertTrue(c.apply(Action.Bulldoze(5, 32, 5, 32)).ok)
            assertTrue(c.hasWayIn())
            assertTrue(c.apply(Action.LinkOut(edge, false)).ok)
            assertEquals(!atOnce, c.hasWayIn())
            c.undo()
            c.undo()
            assertTrue(c.apply(Action.LinkOut(edge, false)).ok)
            assertTrue(c.hasWayIn())
            days(1)
            days(60)
            return saves
        }
        val early = grow(true)
        val late = grow(false)
        for (k in early.indices) assertTrue(early[k].contentEquals(late[k]), "save $k")
    }

    @Test
    fun aChangeMadeDuringTheMonthsTurnCountsWhenTheDayEnds() {
        fun grow(atOnce: Boolean): ByteArray {
            val c = City(5, 64, 64, TerrainOptions(water = 0, trees = 0, river = false))
            c.wayInAtOnce = atOnce
            c.apply(Action.BuildRoad(Action.roadPath(c.map, 10, 30, 50, 30, true)))
            c.apply(Action.PlaceZone(12, 27, 48, 29, Zone.RESIDENTIAL))
            var built = false
            c.between = {
                if (!built) {
                    built = true
                    assertTrue(c.apply(Action.BuildRoad(Action.roadPath(c.map, 0, 30, 10, 30, true))).ok)
                }
            }
            while (!built) c.tick()
            assertEquals(atOnce, c.hasWayIn())
            assertEquals(atOnce, c.wayInNow)
            repeat(90) { c.tick() }
            assertTrue(c.stats.population > 0)
            return SaveGame.write(c)
        }
        assertTrue(grow(true).contentEquals(grow(false)))
    }

    @Test
    fun aNewTownCanStartInMay() {
        val c = City(5, 64, 64, TerrainOptions(water = 0, trees = 0, river = false))
        assertEquals(0, c.month)
        c.startInMonth(City.NEW_TOWN_MONTH)
        assertEquals(4, c.month)
        assertEquals(c.climate.temperature[4], c.weather.temperature)
        assertEquals(0, c.weather.snowCover)
        repeat(31) { c.tick() }
        assertEquals(5, c.month)
        val back = SaveGame.read(SaveGame.write(c))
        assertEquals(1900 to 5, back.year to back.month)
    }
}
