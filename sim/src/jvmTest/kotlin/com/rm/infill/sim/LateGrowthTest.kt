package com.rm.infill.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Works held to the workers there are, homes over shops in a town with too much of one, and why towers and dry homes don't grow. */
class LateGrowthTest {
    private fun City.set(name: String, value: Any) = City::class.java.getDeclaredField(name).apply { isAccessible = true }.set(this, value)

    private fun City.demandNow() {
        City::class.java.getDeclaredMethod("demand").apply { isAccessible = true }.invoke(this)
    }

    private fun City.quotaOf(zone: Byte): Int = (City::class.java.getDeclaredField("quota").apply { isAccessible = true }.get(this) as IntArray)[zone.toInt()]

    private fun City.add(type: BuildingType, x: Int, y: Int) = City::class.java
        .getDeclaredMethod("addBuilding", BuildingType::class.java, Int::class.java, Int::class.java, Int::class.java, Int::class.java)
        .apply { isAccessible = true }.invoke(this, type, x, y, 0, 0) as Building

    /** A street of empty land zoned for works, in a town counted as having [people], [workers] and [jobs]. */
    private fun worksTown(people: Int, workers: Int, jobs: Int): City {
        val c = City(61, 64, 64, TerrainOptions(water = 0, trees = 0, river = false)).also { it.disasterLevel = 0 }
        c.set("funds", 5_000_000L)
        c.set("year", 1930)
        val m = c.map
        assertTrue(c.apply(Action.BuildRoad(Action.roadPath(m, 0, 20, 63, 20, true), RoadType.STREET)).ok)
        repeat(31) { c.tick() }
        assertTrue(c.apply(Action.PlaceZone(10, 21, 39, 22, Zone.INDUSTRIAL, Density.LOW)).ok)
        val s = c.stats
        s.population = people
        s.workers = workers
        s.officeJobs = jobs
        c.demandNow()
        c.updateAdvice()
        return c
    }

    /** Works started in the days before demand's worked out again. */
    private fun started(c: City): Int {
        repeat(5) { c.tick() }
        return c.allBuildings.count { it.type.zone == Zone.INDUSTRIAL }
    }

    @Test
    fun noWorksGoUpWithNobodyToWorkInThemAndItSaysSo() {
        val c = worksTown(people = 20_000, workers = 8_000, jobs = 9_000)
        assertTrue(c.stats.industryDemand > 1_000, "${c.stats.industryDemand}")
        assertEquals(AdviceKind.FEW_WORKERS, c.whyNotAt(c.map.index(10, 21)))
        assertEquals(AdviceKind.FEW_WORKERS, c.advice.single { it.zone == Zone.INDUSTRIAL }.kind)
        assertEquals(0, started(c))
    }

    @Test
    fun itSaysSoEvenWhenAFewWorksHaveGoneUpThisMonth() {
        val c = worksTown(people = 20_000, workers = 8_000, jobs = 9_000)
        (City::class.java.getDeclaredField("grown").apply { isAccessible = true }.get(c) as IntArray)[Zone.INDUSTRIAL.toInt()] = 1
        c.updateAdvice()
        assertEquals(AdviceKind.FEW_WORKERS, c.advice.single { it.zone == Zone.INDUSTRIAL }.kind)
    }

    @Test
    fun brownfieldIsntToldOfWithNobodyToWorkOnIt() {
        // Half the lots, then all of them.
        for (last in listOf(24, 39)) {
            val short = worksTown(people = 20_000, workers = 8_000, jobs = 9_000)
            val spare = worksTown(people = 20_000, workers = 8_000, jobs = 7_000)
            for (c in listOf(short, spare)) {
                for (y in 21..22) for (x in 10..last) c.map.brownfield[c.map.index(x, y)] = 1
                c.updateAdvice()
                // Inspect still says what's wrong with the lot.
                assertEquals(AdviceKind.BROWNFIELD, c.whyNotAt(c.map.index(10, 21)))
            }
            assertEquals(AdviceKind.FEW_WORKERS, short.advice.single { it.zone == Zone.INDUSTRIAL }.kind)
            assertEquals(AdviceKind.BROWNFIELD, spare.advice.single { it.zone == Zone.INDUSTRIAL }.kind)
        }
    }

    @Test
    fun tooFewWorkersIsSaidOnceForWorksAndFarms() {
        val c = worksTown(people = 20_000, workers = 8_000, jobs = 9_000)
        c.stats.farmDemand = 500
        c.updateAdvice()
        assertTrue(c.stats.residentialDemand > 0, "${c.stats.residentialDemand}")
        assertEquals(Zone.INDUSTRIAL, c.advice.single { it.kind == AdviceKind.FEW_WORKERS }.zone)
        assertTrue(c.advice.none { it.zone == Zone.FARMLAND })
        // Farms alone say it for themselves.
        c.stats.industryDemand = 0
        c.updateAdvice()
        assertEquals(Zone.FARMLAND, c.advice.single { it.kind == AdviceKind.FEW_WORKERS }.zone)
    }

    @Test
    fun itDoesntAskForHomesNobodyWants() {
        val c = worksTown(people = 20_000, workers = 8_000, jobs = 9_000)
        c.stats.farmDemand = 500
        for (demand in listOf(0, -500)) {
            c.stats.residentialDemand = demand
            c.updateAdvice()
            // Nor does it give another reason in its place.
            assertTrue(c.advice.none { it.zone == Zone.INDUSTRIAL || it.zone == Zone.FARMLAND }, "${c.advice.map { it.kind }}")
            assertEquals(AdviceKind.FEW_WORKERS, c.whyNotAt(c.map.index(10, 21)))
        }
    }

    @Test
    fun worksGoUpWithWorkersToSpare() {
        val c = worksTown(people = 20_000, workers = 8_000, jobs = 7_000)
        assertNull(c.whyNotAt(c.map.index(10, 21)))
        assertTrue(c.advice.none { it.kind == AdviceKind.FEW_WORKERS })
        assertTrue(started(c) > 0)
    }

    private fun City.wanted(zone: Byte) = demandParts().first { it.zone == zone }

    @Test
    fun onlyTheWorksThereAreWorkersForShowAsWanted() {
        val none = worksTown(people = 20_000, workers = 8_000, jobs = 9_000)
        assertEquals(0, none.worksWanted)
        assertEquals(0, none.farmsWanted)
        val some = worksTown(people = 20_000, workers = 8_000, jobs = 8_000)
        assertTrue(some.worksWanted > 0 && some.farmsWanted > 0, "${some.worksWanted}, ${some.farmsWanted}")
        // Works and farms share the same workers.
        assertTrue(some.worksWanted + some.farmsWanted in some.hands - 1..some.hands, "${some.hands}")
        for (c in listOf(none, some)) for ((zone, shown) in listOf(Zone.INDUSTRIAL to c.worksWanted, Zone.FARMLAND to c.farmsWanted)) {
            val z = c.wanted(zone)
            assertEquals(shown, z.total)
            assertEquals(z.total, z.parts.sumOf { it.amount })
            assertTrue(z.parts.any { it.source == DemandSource.FEW_WORKERS && it.amount < 0 })
        }
    }

    @Test
    fun aSmallTownShowsAllTheMarketWants() {
        val c = worksTown(people = 4_000, workers = 1_600, jobs = 3_000)
        assertEquals(c.stats.industryDemand, c.worksWanted)
        assertTrue(c.wanted(Zone.INDUSTRIAL).parts.none { it.source == DemandSource.FEW_WORKERS })
    }

    @Test
    fun inASmallTownTheJobsComeFirst() {
        val c = worksTown(people = 4_000, workers = 1_600, jobs = 3_000)
        assertNull(c.whyNotAt(c.map.index(10, 21)))
        assertTrue(started(c) > 0)
    }

    @Test
    fun theWorkersToSpareAreTheSameAfterALoad() {
        val c = worksTown(people = 20_000, workers = 8_000, jobs = 8_750)
        assertTrue(c.hands in 1..100, "${c.hands}")
        assertEquals(c.hands, SaveGame.read(SaveGame.write(c)).hands)
    }

    /** Blocks between streets with power everywhere, and mains and sewers from pumps on the east side, in 1950. */
    private fun town(): City {
        val c = City(43, 64, 64, TerrainOptions(water = 0, trees = 0, river = false)).also { it.disasterLevel = 0 }
        c.set("funds", 50_000_000L)
        c.set("year", 1950)
        c.set("era", Era.MOTOR)
        val m = c.map
        for (y in 0 until 64) for (x in 60..63) m.terrain[m.index(x, y)] = Terrain.WATER
        fun road(x0: Int, y0: Int, x1: Int, y1: Int) = c.apply(Action.BuildRoad(Action.roadPath(m, x0, y0, x1, y1, y0 == y1), RoadType.STREET, pipes = true))
        for (y in listOf(10, 20)) road(0, y, 56, y)
        for (x in listOf(10, 20, 30, 40, 50)) road(x, 10, x, 20)
        assertTrue(c.apply(Action.PlaceBuilding(BuildingType.PUMPING_STATION, 58, 12)).ok)
        c.apply(Action.BuildPipe(Action.roadPath(m, 57, 12, 56, 10, true), Pipe.WATER))
        assertTrue(c.apply(Action.PlaceBuilding(BuildingType.OUTFALL, 59, 18)).ok)
        c.apply(Action.BuildPipe(Action.roadPath(m, 58, 18, 56, 20, true), Pipe.SEWER))
        c.everything = true
        c.apply(Action.PlaceBuilding(BuildingType.COAL_PLANT, 2, 25))
        c.apply(Action.BuildPowerLine(Action.roadPath(m, 4, 25, 4, 9, false)))
        c.apply(Action.BuildPowerLine(Action.roadPath(m, 4, 9, 55, 9, true)))
        for (x in listOf(15, 25, 35, 45)) c.apply(Action.BuildPowerLine(Action.roadPath(m, x, 9, x, 21, false)))
        c.everything = false
        return c
    }

    /** What homes were left to grow or shrink by the last [mixedQuota]. */
    private var quotaBefore = 0

    /** What mixed use may grow or shrink in a town of 10,000, one in 20 of them over shops, with [shopJobs] and [officeJobs]. */
    private fun mixedQuota(shopJobs: Int, officeJobs: Int): Int {
        val c = town()
        assertTrue(c.apply(Action.PlaceZone(11, 11, 19, 19, Zone.MIXED, Density.HIGH)).ok)
        c.tick()
        c.add(BuildingType.MIXED_BLOCK, 12, 11).people = Household(100, 350, 50, 50)
        val s = c.stats
        s.population = 10_000
        s.workers = 4_500
        s.spending = 0
        s.shopJobs = shopJobs
        s.officeJobs = officeJobs
        c.demandNow()
        assertTrue(c.quotaOf(Zone.COMMERCIAL) < 0, "shops ${c.quotaOf(Zone.COMMERCIAL)}")
        assertEquals(officeJobs == 0, c.quotaOf(Zone.RESIDENTIAL) < 0, "homes ${c.quotaOf(Zone.RESIDENTIAL)}")
        quotaBefore = c.quotaOf(Zone.RESIDENTIAL)
        return c.quotaOf(Zone.MIXED)
    }

    @Test
    fun homesOverShopsStayWhenOnlyTheShopsAreTooMany() = assertEquals(0, mixedQuota(shopJobs = 1_000, officeJobs = 6_000))

    @Test
    fun homesOverShopsTakeOnlyTheirShareWhenThereAreTooManyOfBoth() {
        val q = mixedQuota(shopJobs = 1_000, officeJobs = 0)
        val over = quotaBefore
        assertTrue(q < 0 && q >= over / 10, "$q of $over")
    }

    @Test
    fun aHomeTooFarAlongTheMainsAsksForAWaterTower() {
        val c = town()
        val m = c.map
        assertTrue(c.apply(Action.PlaceZone(11, 11, 19, 12, Zone.RESIDENTIAL, Density.LOW)).ok)
        c.add(BuildingType.HOUSE, 12, 11)
        c.tick()
        val i = m.index(12, 11)
        assertTrue(m.powered[i] && !m.watered[i], "power ${m.powered[i]}, water ${m.watered[i]}")
        assertEquals(AdviceKind.NO_PRESSURE, c.whyNotAt(i))
        // The same after a load.
        assertEquals(AdviceKind.NO_PRESSURE, SaveGame.read(SaveGame.write(c)).whyNotAt(i))
        assertTrue(c.apply(Action.PlaceBuilding(BuildingType.WATER_TOWER, 32, 11)).ok)
        c.tick()
        assertTrue(m.watered[i])
        assertTrue(c.whyNotAt(i) != AdviceKind.NO_PRESSURE)
    }

    @Test
    fun aHomeOnMainsWithNoPumpsJustHasNoWater() {
        val c = town()
        val m = c.map
        assertTrue(c.apply(Action.PlaceZone(11, 11, 19, 12, Zone.RESIDENTIAL, Density.LOW)).ok)
        c.add(BuildingType.HOUSE, 12, 11)
        assertTrue(c.apply(Action.Bulldoze(58, 12, 58, 12)).ok)
        c.tick()
        assertEquals(AdviceKind.NO_WATER, c.whyNotAt(m.index(12, 11)))
    }

    @Test
    fun aTowerSaysWhenItsOnlyWaitingForLadders() {
        val c = town()
        val m = c.map
        assertTrue(c.apply(Action.PlaceZone(41, 11, 49, 19, Zone.RESIDENTIAL, Density.TOWER)).ok)
        val b = c.add(BuildingType.APARTMENT_COURT, 41, 11)
        c.tick()
        val i = m.index(b.x, b.y)
        // The next tower comes in 2000. Dear land for it, and nothing near to put people off.
        c.set("year", 2005)
        m.landValue.fill(-1)
        assertEquals(AdviceKind.NO_LADDERS, c.whyNotAt(i))
        m.ladderCover.fill(100)
        assertTrue(c.whyNotAt(i) != AdviceKind.NO_LADDERS, "${c.whyNotAt(i)}")
        // With part of its block zoned for less, ladders wouldn't get it built.
        m.ladderCover.fill(0)
        for (x in 41..42) m.density[m.index(x, 12)] = Density.HIGH
        assertEquals(AdviceKind.ZONE_MORE, c.whyNotAt(i))
        for (x in 41..42) m.density[m.index(x, 12)] = Density.TOWER
        assertEquals(AdviceKind.NO_LADDERS, c.whyNotAt(i))
        // On cheap land it's not the ladders.
        m.ladderCover.fill(0)
        m.landValue.fill(20)
        assertTrue(c.whyNotAt(i) != AdviceKind.NO_LADDERS)
    }
}
