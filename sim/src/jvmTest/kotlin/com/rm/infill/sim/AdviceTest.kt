package com.rm.infill.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AdviceTest {
    private fun town(year: Int = 1930): City {
        val c = City(61, 64, 64, TerrainOptions(water = 0, trees = 0, river = false)).also { it.disasterLevel = 0 }
        City::class.java.getDeclaredField("funds").apply { isAccessible = true }.setLong(c, 5_000_000L)
        City::class.java.getDeclaredField("year").apply { isAccessible = true }.setInt(c, year)
        return c
    }

    private fun City.months(n: Int) = repeat(n) { repeat(31) { tick() } }

    private fun City.kinds() = advice.map { it.kind to it.zone }

    @Test
    fun homesWantedAndNowhereToBuildThem() {
        val c = town()
        c.months(2)
        assertTrue(c.stats.residentialDemand >= Balance.ADVICE_DEMAND, "${c.stats.residentialDemand}")
        assertTrue((AdviceKind.ZONE_MORE to Zone.RESIDENTIAL) in c.kinds(), "${c.kinds()}")
    }

    @Test
    fun zonedLandOffTheRoadIsToldOf() {
        val c = town()
        assertTrue(c.apply(Action.PlaceZone(10, 10, 20, 20, Zone.RESIDENTIAL, Density.LOW)).ok)
        c.months(2)
        val a = c.advice.first { it.zone == Zone.RESIDENTIAL }
        assertEquals(AdviceKind.NO_ROAD, a.kind)
        assertTrue(a.x in 10..20 && a.y in 10..20)
    }

    @Test
    fun homesThatCantGrowForWantOfPower() {
        // By 1950 a cottage is no longer enough and the house above it needs power.
        val c = town(1950)
        val m = c.map
        assertTrue(c.apply(Action.BuildRoad(Action.roadPath(m, 0, 20, 60, 20, true), RoadType.STREET)).ok)
        assertTrue(c.apply(Action.PlaceZone(5, 21, 55, 21, Zone.RESIDENTIAL, Density.LOW)).ok)
        assertTrue(c.apply(Action.PlaceZone(5, 17, 55, 19, Zone.INDUSTRIAL, Density.LOW)).ok)
        c.months(21)
        // The advice comes and goes week to week as lots change, so it's looked for over a few months.
        val seen = ArrayList<List<AdviceKind>>()
        repeat(3) {
            c.months(1)
            seen += c.kinds().filter { it.second == Zone.RESIDENTIAL }.map { it.first }
        }
        assertTrue(listOf(AdviceKind.NO_POWER) in seen, "$seen demand ${c.stats.residentialDemand}")
        assertTrue(seen.all { it.isEmpty() || it == listOf(AdviceKind.NO_POWER) }, "$seen")
    }

    @Test
    fun homesAsBuiltAsTheyMayBeAskForMoreLand() {
        // Rural lots in 1905 go no further than their first homes: the country house doesn't come till 1920.
        val c = town(1905)
        val m = c.map
        assertTrue(c.apply(Action.BuildRoad(Action.roadPath(m, 0, 20, 63, 20, true), RoadType.STREET)).ok)
        assertTrue(c.apply(Action.PlaceZone(20, 21, 27, 22, Zone.RESIDENTIAL, Density.RURAL)).ok)
        // Works across the road, so the town wants the people to staff them.
        assertTrue(c.apply(Action.PlaceZone(10, 17, 50, 19, Zone.INDUSTRIAL, Density.MEDIUM)).ok)
        c.months(36)
        val lots = (0 until m.size).filter { m.zone[it] == Zone.RESIDENTIAL }
        assertTrue(lots.all { m.building[it] != 0 }, "${lots.count { m.building[it] == 0 }} of ${lots.size} lots empty, demand ${c.stats.residentialDemand}, ${c.kinds()}, ${c.allBuildings.filter { it.type.zone == Zone.RESIDENTIAL }.map { "${it.type}@${it.x},${it.y}" }}")
        assertTrue(c.stats.residentialDemand >= Balance.ADVICE_DEMAND, "${c.stats.residentialDemand}")
        assertTrue((AdviceKind.ZONE_MORE to Zone.RESIDENTIAL) in c.kinds(), "${c.kinds()}")
    }

    /** Works zoned along a street, with every lot in the first [fouled] columns brownfield. */
    private fun worksOnBrownfield(fouled: Int): City {
        val c = town()
        val m = c.map
        assertTrue(c.apply(Action.BuildRoad(Action.roadPath(m, 0, 20, 63, 20, true), RoadType.STREET)).ok)
        assertTrue(c.apply(Action.PlaceZone(10, 21, 39, 22, Zone.INDUSTRIAL, Density.LOW)).ok)
        for (y in 21..22) for (x in 10 until 10 + fouled) m.brownfield[m.index(x, y)] = 1
        return c
    }

    @Test
    fun aFouledLotSaysItsBrownfieldTillItsCleaned() {
        val c = worksOnBrownfield(1)
        c.months(1)
        val i = c.map.index(10, 21)
        assertEquals(AdviceKind.BROWNFIELD, c.whyNotAt(i))
        assertTrue(c.apply(Action.Bulldoze(10, 21, 10, 21)).ok)
        assertTrue(c.apply(Action.PlaceZone(10, 21, 10, 21, Zone.INDUSTRIAL, Density.LOW)).ok)
        assertTrue(c.whyNotAt(i) != AdviceKind.BROWNFIELD)
    }

    @Test
    fun aLotOfBrownfieldIsToldOfWhileTheRestCanGrow() {
        val c = worksOnBrownfield(10)
        c.months(1)
        c.stats.industryDemand = 200
        c.updateAdvice()
        val m = c.map
        assertTrue((0 until m.size).any { m.zone[it] == Zone.INDUSTRIAL && c.whyNotAt(it) == null }, "nothing can grow")
        val a = c.advice.single { it.kind == AdviceKind.BROWNFIELD }
        assertEquals(Zone.INDUSTRIAL, a.zone)
        assertEquals(1, m.brownfield[m.index(a.x, a.y)].toInt())
    }

    @Test
    fun aFewFouledLotsArentToldOf() {
        val c = worksOnBrownfield(5)
        c.months(1)
        c.stats.industryDemand = 200
        c.updateAdvice()
        assertTrue(c.advice.none { it.kind == AdviceKind.BROWNFIELD }, "${c.kinds()}")
    }

    @Test
    fun inDebt() {
        val c = town()
        City::class.java.getDeclaredField("funds").apply { isAccessible = true }.setLong(c, -100L)
        c.updateAdvice()
        assertEquals(AdviceKind.DEBT, c.advice.first().kind)
    }

    @Test
    fun workedOutAgainOnLoading() {
        val c = town()
        c.months(2)
        val back = SaveGame.read(SaveGame.write(c))
        assertEquals(c.kinds(), back.kinds())
    }
}
