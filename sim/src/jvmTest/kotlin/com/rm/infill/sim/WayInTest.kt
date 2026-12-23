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

    /** A town of [year] with the money for an airport. */
    private fun airTown(year: Int = 1925): City {
        val c = City(5, 64, 64, TerrainOptions(water = 0, trees = 0, river = false)).also { it.everything = true; it.disasterLevel = 0 }
        City::class.java.getDeclaredField("funds").apply { isAccessible = true }.setLong(c, 5_000_000L)
        City::class.java.getDeclaredField("year").apply { isAccessible = true }.setInt(c, year)
        return c
    }

    @Test
    fun aPausedTownKnowsItsAirportAtOnce() {
        val c = airTown()
        fun open(want: Boolean, what: String) {
            assertEquals(want, c.hasWayIn(), what)
            assertEquals(want, c.wayInNow, what)
        }
        repeat(3) { c.tick() }
        assertTrue(c.apply(Action.PlaceBuilding(BuildingType.AIRFIELD, 40, 40)).ok)
        open(false, "no road")
        // Out of reach by a tile, then in reach.
        val y = 40 - Balance.ROAD_REACH
        assertTrue(c.apply(Action.BuildRoad(Action.roadPath(c.map, 20, y - 1, 45, y - 1, true))).ok)
        open(false, "road too far")
        assertTrue(c.apply(Action.BuildRoad(Action.roadPath(c.map, 41, y - 1, 41, y, true))).ok)
        open(true, "road in reach")
        c.undo()
        open(false, "undone")
        c.redo()
        open(true, "redone")
        // The day finds the same, looking from the roads out.
        c.tick()
        open(true, "a day on")
        assertTrue(c.apply(Action.Bulldoze(41, y, 41, y)).ok)
        open(false, "road gone")
        c.tick()
        open(false, "road gone, a day on")
    }

    @Test
    fun anAirportWithoutWhatItNeedsIsNoWayIn() {
        // From 1950 an airport needs power, water and a phone.
        val c = airTown(1960)
        assertTrue(c.apply(Action.BuildRoad(Action.roadPath(c.map, 20, 39, 50, 39, true))).ok)
        assertTrue(c.apply(Action.PlaceBuilding(BuildingType.AIRPORT, 40, 40)).ok)
        assertTrue(!c.hasWayIn() && !c.wayInNow)
        c.tick()
        assertTrue(!c.hasWayIn() && !c.wayInNow)
    }

    @Test
    fun lookingAtTheAirportEarlyChangesNothing() {
        fun grow(atOnce: Boolean): List<ByteArray> {
            val c = airTown()
            c.wayInAtOnce = atOnce
            val saves = ArrayList<ByteArray>()
            fun days(n: Int) = repeat(n) {
                c.tick()
                saves += SaveGame.write(c)
            }
            fun path(x0: Int, y0: Int, x1: Int, y1: Int) = Action.roadPath(c.map, x0, y0, x1, y1, true)
            assertTrue(c.apply(Action.BuildRoad(path(10, 30, 50, 30))).ok)
            assertTrue(c.apply(Action.PlaceZone(12, 27, 48, 29, Zone.RESIDENTIAL)).ok)
            days(40)
            // The airport and its road in one sitting.
            assertTrue(c.apply(Action.PlaceBuilding(BuildingType.AIRFIELD, 40, 45)).ok)
            assertTrue(c.apply(Action.BuildRoad(path(50, 30, 50, 44))).ok)
            assertTrue(c.apply(Action.BuildRoad(path(40, 44, 50, 44))).ok)
            assertEquals(atOnce, c.hasWayIn())
            // A look at the airport works the roads out before the day does.
            assertTrue(c.reachable(c.buildingAt(40, 45)!!))
            assertEquals(atOnce, c.hasWayIn())
            days(60)
            assertTrue(c.hasWayIn())
            assertTrue(c.stats.population > 0)
            // Its road cut, and joined again a few days on.
            assertTrue(c.apply(Action.Bulldoze(38, 41, 52, 44)).ok)
            assertEquals(!atOnce, c.hasWayIn())
            days(10)
            assertTrue(!c.hasWayIn())
            assertTrue(c.apply(Action.BuildRoad(path(50, 40, 50, 44))).ok)
            assertTrue(c.apply(Action.BuildRoad(path(40, 44, 50, 44))).ok)
            assertEquals(atOnce, c.hasWayIn())
            days(60)
            return saves
        }
        val early = grow(true)
        val late = grow(false)
        for (k in early.indices) assertTrue(early[k].contentEquals(late[k]), "day $k")
    }

    /** A paused town with homes zoned, just joined to an airport by road, its only way in. */
    private fun joinedToAnAirport(): City {
        val c = airTown()
        fun path(x0: Int, y0: Int, x1: Int, y1: Int) = Action.roadPath(c.map, x0, y0, x1, y1, true)
        assertTrue(c.apply(Action.BuildRoad(path(10, 30, 50, 30))).ok)
        assertTrue(c.apply(Action.PlaceZone(12, 27, 48, 29, Zone.RESIDENTIAL)).ok)
        repeat(40) { c.tick() }
        assertTrue(c.allBuildings.none { it.type.zone == Zone.RESIDENTIAL }, "homes with no way in")
        assertTrue(c.apply(Action.PlaceBuilding(BuildingType.AIRFIELD, 40, 45)).ok)
        assertTrue(c.apply(Action.BuildRoad(path(50, 30, 50, 44))).ok)
        assertTrue(c.apply(Action.BuildRoad(path(40, 44, 50, 44))).ok)
        return c
    }

    /** Runs both towns [days] days, the same each day: what's built, then all that's saved. */
    private fun runTheSame(a: City, b: City, days: Int) {
        fun built(c: City) = c.allBuildings.sortedBy { it.id }.map { "${it.id} ${it.type} ${it.x},${it.y} ${it.underway}" }
        for (day in 1..days) {
            a.tick()
            b.tick()
            assertEquals(built(a), built(b), "day $day")
        }
        assertTrue(a.allBuildings.any { it.type.zone == Zone.RESIDENTIAL }, "no homes")
        assertTrue(SaveGame.write(a).contentEquals(SaveGame.write(b)), "saves differ after $days days")
    }

    @Test
    fun savingATownJustJoinedToAnAirportChangesNothing() {
        // Loaded for a run with no screen, then as the game does, with what the screen reads worked out.
        for (screen in listOf(false, true)) {
            val c = joinedToAnAirport()
            val back = SaveGame.read(SaveGame.write(c))
            // Test settings that aren't saved.
            back.everything = true
            back.disasterLevel = 0
            if (screen) back.refreshViews()
            assertEquals(c.airTier, back.airTier)
            runTheSame(c, back, 40)
        }
    }

    @Test
    fun lookingAtTheAirportBetweenChangesChangesNothing() {
        val plain = joinedToAnAirport()
        val looked = joinedToAnAirport()
        assertTrue(looked.reachable(looked.buildingAt(40, 45)!!))
        // Another change after the look, away from the airport.
        for (c in listOf(plain, looked)) assertTrue(c.apply(Action.BuildRoad(Action.roadPath(c.map, 10, 20, 10, 30, false))).ok)
        runTheSame(plain, looked, 40)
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
