package com.rm.infill.sim

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RubbleTest {
    /** A small town on open grass, grown for a few years: homes north of a main street, shops and industry south. */
    private fun town(): City {
        val c = City(7, 64, 64, TerrainOptions(water = 0, trees = 0, river = false))
        val m = c.map
        assertTrue(c.apply(Action.BuildRoad(Action.roadPath(m, 0, 30, 60, 30, true))).ok)
        assertTrue(c.apply(Action.PlaceZone(5, 28, 40, 29, Zone.RESIDENTIAL)).ok)
        assertTrue(c.apply(Action.PlaceZone(5, 31, 18, 32, Zone.COMMERCIAL)).ok)
        assertTrue(c.apply(Action.PlaceZone(24, 31, 40, 32, Zone.INDUSTRIAL)).ok)
        assertTrue(c.apply(Action.PlaceBuilding(BuildingType.COAL_PLANT, 50, 25)).ok)
        assertTrue(c.apply(Action.BuildPowerLine(Action.roadPath(m, 51, 27, 5, 27, true))).ok)
        assertTrue(c.apply(Action.BuildPowerLine(Action.roadPath(m, 51, 27, 51, 33, true))).ok)
        assertTrue(c.apply(Action.BuildPowerLine(Action.roadPath(m, 50, 33, 5, 33, true))).ok)
        repeat(3 * 365) { c.tick() }
        return c
    }

    /** A home standing on one lot, to pull down or burn, on the first rung if [firstRung]. */
    private fun City.someHome(firstRung: Boolean = false): Building {
        val b = (0 until map.size).mapNotNull { building(map.building[it]) }.firstOrNull {
            it.type.zone == Zone.RESIDENTIAL && it.underway == 0 && it.type.width == 1 && it.type.height == 1 && (!firstRung || it.type.stage == 1)
        }
        return assertNotNull(b, "no home to pull down")
    }

    @Test
    fun aBulldozedStreetLiesClearedAFewDays() {
        val c = town()
        val m = c.map
        // Every home cleared and the street zoned again, so the town wants homes back at once.
        c.sandbox = true
        val plan = c.apply(Action.Bulldoze(5, 28, 40, 29))
        assertTrue(plan.ok, "${plan.problem}")
        assertTrue(c.apply(Action.PlaceZone(5, 28, 40, 29, Zone.RESIDENTIAL)).ok)
        val lots = (5..40).flatMap { x -> (28..29).map { y -> m.index(x, y) } }
        assertTrue(lots.all { m.rubble[it].toInt() == Balance.RUBBLE_DAYS || m.building[it] != 0 })
        repeat(Balance.RUBBLE_DAYS - 1) { day ->
            c.tick()
            assertTrue(lots.none { m.building[it] != 0 }, "the town built on a cleared lot on day ${day + 1}")
        }
        c.tick()
        assertTrue(lots.all { m.rubble[it].toInt() == 0 })
        // Then it grows there again.
        repeat(60) { c.tick() }
        assertTrue(lots.any { m.building[it] != 0 }, "nothing grew back")
    }

    @Test
    fun aBurntOutHomeLeavesItsLotCleared() {
        val c = town()
        val b = c.someHome(firstRung = true)
        val i = c.map.index(b.x, b.y)
        assertTrue(c.startFireAt(b.x, b.y))
        // With no fire hall a first rung is lost.
        var day = 0
        while (c.map.building[i] == b.id && day++ < 60) c.tick()
        assertEquals(0, c.map.building[i])
        assertTrue(c.map.rubble[i].toInt() > 0, "no rubble where it burnt down")
    }

    @Test
    fun thePlayerCanBuildOnRubbleAtOnce() {
        val c = town()
        val b = c.someHome()
        val i = c.map.index(b.x, b.y)
        assertTrue(c.apply(Action.Bulldoze(b.x, b.y, b.x, b.y)).ok)
        assertTrue(c.apply(Action.PlaceBuilding(BuildingType.PARK, b.x, b.y)).ok)
        assertEquals(0, c.map.rubble[i].toInt())
        c.tick()
        assertEquals(0, c.map.rubble[i].toInt())
    }

    @Test
    fun rubbleIsSaved() {
        val c = town()
        val b = c.someHome()
        assertTrue(c.apply(Action.Bulldoze(b.x, b.y, b.x, b.y)).ok)
        c.tick()
        val loaded = SaveGame.read(SaveGame.write(c))
        assertContentEquals(c.map.rubble, loaded.map.rubble)
        repeat(40) { c.tick(); loaded.tick() }
        assertEquals(c.map.hash(), loaded.map.hash())
        assertEquals(c.stats.population, loaded.stats.population)
    }
}
