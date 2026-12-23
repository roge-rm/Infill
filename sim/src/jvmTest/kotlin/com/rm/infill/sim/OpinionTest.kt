package com.rm.infill.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OpinionTest {
    /** Homes north of a main street, shops and works south, a power station wired in, grown for [years]. A [big] one has a second street of denser homes, enough people for an election. */
    private fun town(years: Int = 2, year: Int = 1900, big: Boolean = false): City {
        val c = City(7, 64, 64, TerrainOptions(water = 0, trees = 0, river = false))
        c.everything = true
        City::class.java.getDeclaredField("year").apply { isAccessible = true }.setInt(c, year)
        City::class.java.getDeclaredField("funds").apply { isAccessible = true }.setLong(c, 5_000_000L)
        val m = c.map
        assertTrue(c.apply(Action.BuildRoad(Action.roadPath(m, 0, 30, 60, 30, true))).ok)
        assertTrue(c.apply(Action.PlaceZone(5, 28, 40, 29, Zone.RESIDENTIAL, if (big) Density.HIGH else Density.LOW)).ok)
        if (big) {
            assertTrue(c.apply(Action.BuildRoad(Action.roadPath(m, 2, 22, 2, 30, false))).ok)
            assertTrue(c.apply(Action.BuildRoad(Action.roadPath(m, 2, 22, 48, 22, true))).ok)
            assertTrue(c.apply(Action.PlaceZone(5, 20, 48, 21, Zone.RESIDENTIAL, Density.HIGH)).ok)
            assertTrue(c.apply(Action.PlaceZone(5, 23, 48, 24, Zone.RESIDENTIAL, Density.HIGH)).ok)
        }
        assertTrue(c.apply(Action.PlaceZone(5, 31, 18, 32, Zone.COMMERCIAL)).ok)
        assertTrue(c.apply(Action.PlaceZone(24, 31, 40, 32, Zone.INDUSTRIAL)).ok)
        assertTrue(c.apply(Action.PlaceBuilding(BuildingType.COAL_PLANT, 50, 25)).ok)
        assertTrue(c.apply(Action.BuildPowerLine(Action.roadPath(m, 51, 27, 5, 27, true))).ok)
        assertTrue(c.apply(Action.BuildPowerLine(Action.roadPath(m, 51, 27, 51, 33, true))).ok)
        assertTrue(c.apply(Action.BuildPowerLine(Action.roadPath(m, 50, 33, 5, 33, true))).ok)
        if (big) {
            assertTrue(c.apply(Action.BuildPowerLine(Action.roadPath(m, 49, 27, 49, 19, true))).ok)
            assertTrue(c.apply(Action.BuildPowerLine(Action.roadPath(m, 49, 19, 5, 19, true))).ok)
            assertTrue(c.apply(Action.BuildPowerLine(Action.roadPath(m, 49, 25, 5, 25, true))).ok)
        }
        c.run(years)
        return c
    }

    private fun City.run(years: Int) = repeat(years * 365) { tick() }
    private fun City.runMonths(months: Int) = repeat(months * 31) { tick() }

    private fun homeTile(c: City): Int = (0 until c.map.size).first { c.moodAt(it) >= 0 }

    @Test
    fun eachEraWeighsItsConcernsToAHundred() {
        for (era in Era.entries) assertEquals(100, Opinion.weights(era).sum(), "$era")
    }

    @Test
    fun highTaxesWearApprovalDownSlowly() {
        val low = town()
        val high = town()
        high.residentialTax = 20; high.commercialTax = 20; high.industrialTax = 20
        val start = high.approval
        high.runMonths(1)
        // It moves a step, not all the way.
        assertTrue(high.approval in start - 15 until start, "${high.approval} from $start")
        high.runMonths(11)
        low.runMonths(12)
        assertTrue(high.approval + 5 < low.approval, "${high.approval} at 20% against ${low.approval} at 7%")
        assertEquals(Concern.TAXES, high.worstConcern())
    }

    @Test
    fun anAnsweredPetitionPleasesAndALapsedOneDoesnt() {
        val c = town()
        val i = homeTile(c)
        val x = i % c.map.width
        val y = i / c.map.width
        c.petitions.clear()
        c.petitions += Petition(Want.POLICE, x, y, c.monthNow + 12)
        // On a back street, so its staff can get to it.
        assertTrue(c.apply(Action.BuildRoad(Action.roadPath(c.map, 4, 30, 4, y - 3, true))).ok)
        assertTrue(c.apply(Action.BuildRoad(Action.roadPath(c.map, 4, y - 3, 45, y - 3, true))).ok)
        assertTrue(c.apply(Action.PlaceBuilding(BuildingType.POLICE_STATION, x, y - 4)).ok)
        c.takeEvents { }
        val before = c.approval
        c.runMonths(2)
        val told = ArrayList<EventKind>()
        c.takeEvents { told += it.kind }
        assertTrue(EventKind.PetitionMet in told)
        assertTrue(c.petitions.none { it.x == x && it.y == y })
        assertTrue(c.approval >= before, "${c.approval} from $before")

        c.petitions.clear()
        c.petitions += Petition(Want.SEWER, x, y, c.monthNow)
        c.runMonths(1)
        told.clear()
        c.takeEvents { told += it.kind }
        assertTrue(EventKind.PetitionLapsed in told)
    }

    @Test
    fun aGrantIsPaidWhenItsGoalIsMet() {
        val c = town()
        val field = City::class.java.getDeclaredField("grant").apply { isAccessible = true }
        field.set(c, Grant(GrantKind.HIGHWAYS, 12_345L, c.grantFigure(GrantKind.HIGHWAYS) + 5, c.monthNow + 36))
        assertTrue(c.apply(Action.BuildRoad(Action.roadPath(c.map, 0, 10, 20, 10, true), RoadType.HIGHWAY)).ok)
        c.takeEvents { }
        c.runMonths(1)
        val told = ArrayList<EventKind>()
        c.takeEvents { told += it.kind }
        assertTrue(EventKind.GrantPaid in told)
        assertNull(c.grant)
    }

    @Test
    fun clearingHomesBringsProtestsFromRenewalOn() {
        val c = town(year = 1965)
        City::class.java.getDeclaredField("era").apply { isAccessible = true }.set(c, Era.RENEWAL)
        val homes = (0 until c.map.size).filter { c.moodAt(it) >= 0 && it / c.map.width == 29 }
        assertTrue(homes.size >= Balance.PROTEST_HOMES)
        val x0 = homes.first() % c.map.width
        val x1 = homes.last() % c.map.width
        // Thought poorly of, the protesters stop it.
        c.approval = Balance.PROTEST_BELOW - 5
        assertEquals(Problem.Protest, c.plan(Action.Bulldoze(x0, 29, x1, 29)).problem)
        // Well enough thought of, it goes ahead, but it costs.
        c.approval = 70
        c.takeEvents { }
        assertTrue(c.apply(Action.Bulldoze(x0, 29, x1, 29)).ok)
        assertEquals(70 - Balance.PROTEST_COST, c.approval)
        val told = ArrayList<EventKind>()
        c.takeEvents { told += it.kind }
        assertTrue(EventKind.Protest in told)
    }

    @Test
    fun aLostElectionCapsTaxesForATerm() {
        val c = town(years = 1, year = 1903, big = true)
        c.elections = true
        c.residentialTax = 15
        while (c.month != City.ELECTION_MONTH - 1) c.tick()
        // Thought poorly of on the eve of the vote.
        c.approval = 10
        c.runMonths(1)
        assertTrue(c.taxCapUntil > c.monthNow)
        assertEquals(7, c.maxTax())
        assertFalse(c.residentialTax > Balance.CAPPED_TAX)
    }

    private fun City.offer(g: Grant?) = City::class.java.getDeclaredField("grant").apply { isAccessible = true }.set(this, g)

    /** A town grown to 1904, just before the November election. */
    private fun electionEve(): City {
        val c = town(years = 1, year = 1903, big = true)
        c.elections = true
        while (c.month != City.ELECTION_MONTH - 1) c.tick()
        assertTrue(c.stats.population >= Balance.ELECTION_PEOPLE, "${c.stats.population}")
        return c
    }

    @Test
    fun aPaidGrantPleasesAndCountsAtThePolls() {
        val c = electionEve()
        c.offer(Grant(GrantKind.HIGHWAYS, 12_345L, 0, c.monthNow + 36))
        // Short of winning on approval alone, and the grant tips it.
        c.approval = Balance.ELECTION_WIN - Balance.GRANT_VOTE + 1
        c.takeEvents { }
        c.runMonths(1)
        val told = ArrayList<EventKind>()
        c.takeEvents { told += it.kind }
        assertTrue(EventKind.GrantPaid in told)
        assertTrue(EventKind.ElectionWon in told, "$told")
        assertEquals(0, c.grantsThisTerm)
    }

    @Test
    fun aLostElectionLetsTheGrantGo() {
        val c = electionEve()
        c.offer(Grant(GrantKind.HIGHWAYS, 12_345L, 1_000_000, c.monthNow + 36))
        c.approval = 10
        c.takeEvents { }
        c.runMonths(1)
        val told = ArrayList<EventKind>()
        c.takeEvents { told += it.kind }
        assertTrue(EventKind.ElectionLost in told)
        assertTrue(EventKind.GrantLapsed in told)
        assertNull(c.grant)
    }

    @Test
    fun aReturnedCouncilIsOfferedAGrantAtOnce() {
        val c = town(years = 1, year = 1951, big = true)
        c.elections = true
        // Past every grant of the Township era, into the highways' years, on the eve of the 1952 vote.
        while (c.month != City.ELECTION_MONTH - 1) c.tick()
        c.offer(null)
        City::class.java.getDeclaredField("grantsOffered").apply { isAccessible = true }.setInt(c, 0)
        c.approval = 90
        c.runMonths(2)
        assertEquals(GrantKind.HIGHWAYS, c.grant?.kind)
    }

    private fun City.reach(year: Int, month: Int) {
        while (this.year < year || this.month < month) tick()
    }

    private fun City.told(): List<CityEvent> = ArrayList<CityEvent>().also { all -> takeEvents { all += it } }

    @Test
    fun theFirstElectionIsFourYearsInAndNeedsPeople() {
        val young = town(years = 0)
        young.elections = true
        assertEquals(1904, young.nextElection())
        // 1900 is a year they'd be held in, but the town's just begun.
        young.reach(1900, 11)
        assertTrue(young.told().none { it.kind == EventKind.ElectionWon || it.kind == EventKind.ElectionLost })
        // One street of homes has too few people.
        val small = City(7, 64, 64, TerrainOptions(water = 0, trees = 0, river = false))
        City::class.java.getDeclaredField("year").apply { isAccessible = true }.setInt(small, 1903)
        small.elections = true
        small.reach(1904, 11)
        assertTrue(small.stats.population < Balance.ELECTION_PEOPLE)
        assertTrue(small.told().none { it.kind == EventKind.ElectionNear || it.kind == EventKind.ElectionLost })
        assertEquals(1908, small.nextElection())
    }

    @Test
    fun fiftyWinsAndFortyNineLoses() {
        for ((vote, kind) in listOf(52 to EventKind.ElectionWon, 47 to EventKind.ElectionLost)) {
            val c = electionEve()
            // Within the point or two it moves in the month.
            c.approval = vote
            c.told()
            c.runMonths(1)
            val e = c.told().single { it.kind == EventKind.ElectionWon || it.kind == EventKind.ElectionLost }
            assertEquals(e.count >= 50, e.kind == EventKind.ElectionWon)
            assertEquals(kind, e.kind, "a vote of ${e.count}")
        }
    }

    @Test
    fun aLossHoldsBondsAndRepealsTheDearestOrdinance() {
        val c = electionEve()
        assertTrue(c.canSellBond(1))
        for (o in listOf(Ordinance.BUILDING_CODE, Ordinance.PUBLIC_HEALTH_ACT, Ordinance.LIQUOR_LICENCES, Ordinance.SUNDAY_CLOSING)) c.setOrdinance(o, true)
        c.approval = 10
        c.told()
        c.runMonths(1)
        val e = c.told().single { it.kind == EventKind.ElectionLost }
        assertEquals(Balance.CAPPED_TAX, e.election?.cap)
        assertEquals(Ordinance.PUBLIC_HEALTH_ACT, e.election?.repealed)
        assertFalse(c.passed(Ordinance.PUBLIC_HEALTH_ACT))
        assertTrue(c.passed(Ordinance.BUILDING_CODE) && c.passed(Ordinance.LIQUOR_LICENCES) && c.passed(Ordinance.SUNDAY_CLOSING))
        assertFalse(c.canSellBond(1))
        assertFalse(c.sellBond(1))
        // Turning elections off doesn't lift it early.
        c.elections = false
        assertEquals(Balance.CAPPED_TAX, c.maxTax())
        assertTrue(c.bondsHeld())
        c.reach(1908, City.ELECTION_MONTH)
        assertEquals(City.MAX_TAX, c.maxTax())
        assertFalse(c.bondsHeld())
    }

    @Test
    fun theRepealedOrdinanceIsHeldOutForTheTerm() {
        var c = electionEve()
        c.setOrdinance(Ordinance.BUILDING_CODE, true)
        c.setOrdinance(Ordinance.PUBLIC_HEALTH_ACT, true)
        assertNull(c.heldOrdinance())
        c.approval = 10
        c.runMonths(1)
        // Through a save, so it's still held after a load.
        c = SaveGame.read(SaveGame.write(c)).also { it.everything = true }
        assertEquals(Ordinance.PUBLIC_HEALTH_ACT, c.heldOrdinance())
        assertFalse(c.allows(Ordinance.PUBLIC_HEALTH_ACT))
        c.setOrdinance(Ordinance.PUBLIC_HEALTH_ACT, true)
        assertFalse(c.passed(Ordinance.PUBLIC_HEALTH_ACT))
        // The rest are the council's to repeal and pass.
        c.setOrdinance(Ordinance.BUILDING_CODE, false)
        c.setOrdinance(Ordinance.BUILDING_CODE, true)
        assertTrue(c.passed(Ordinance.BUILDING_CODE))
        c.reach(1908, City.ELECTION_MONTH - 1)
        assertEquals(Ordinance.PUBLIC_HEALTH_ACT, c.heldOrdinance())
        c.approval = 90
        c.runMonths(1)
        assertNull(c.heldOrdinance())
        c.setOrdinance(Ordinance.PUBLIC_HEALTH_ACT, true)
        assertTrue(c.passed(Ordinance.PUBLIC_HEALTH_ACT))
    }

    @Test
    fun aLossWithNoOrdinanceRepealsNone() {
        val c = electionEve()
        c.setOrdinance(Ordinance.SUNDAY_CLOSING, true)
        c.approval = 10
        c.told()
        c.runMonths(1)
        assertNull(c.told().single { it.kind == EventKind.ElectionLost }.election?.repealed)
        assertTrue(c.passed(Ordinance.SUNDAY_CLOSING))
    }

    @Test
    fun aSecondLossInARowCapsTaxesLower() {
        var c = electionEve()
        c.approval = 10
        c.runMonths(1)
        assertEquals(Balance.CAPPED_TAX, c.maxTax())
        // Through a save, so what it takes to tell is kept.
        c = SaveGame.read(SaveGame.write(c))
        assertEquals(Balance.CAPPED_TAX, c.maxTax())
        c.reach(1908, City.ELECTION_MONTH - 1)
        c.approval = 10
        c.runMonths(1)
        assertEquals(Balance.CAPPED_TAX_AGAIN, c.maxTax())
        val back = SaveGame.read(SaveGame.write(c))
        assertEquals(Balance.CAPPED_TAX_AGAIN, back.maxTax())
        assertTrue(back.bondsHeld())
        val e = back.chronicle.last { it.event.kind == EventKind.ElectionLost }.event
        assertEquals(Balance.CAPPED_TAX_AGAIN, e.election?.cap)
        // A win clears it, and the next loss is a first again.
        c.reach(1912, City.ELECTION_MONTH - 1)
        c.approval = 90
        c.runMonths(1)
        assertEquals(City.MAX_TAX, c.maxTax())
        c.reach(1916, City.ELECTION_MONTH - 1)
        c.approval = 10
        c.runMonths(1)
        assertEquals(Balance.CAPPED_TAX, c.maxTax())
    }

    @Test
    fun anElectionIsToldOfAYearAheadOnce() {
        var c = town(years = 0, year = 1901, big = true)
        c.elections = true
        c.reach(1903, City.ELECTION_MONTH - 1)
        assertTrue(c.told().none { it.kind == EventKind.ElectionNear })
        c.runMonths(1)
        val e = c.told().single { it.kind == EventKind.ElectionNear }
        assertEquals(c.vote(), e.count)
        assertNotNull(e.election?.concern)
        // Only advice when it'd be lost.
        c.approval = 20
        c.updateAdvice()
        val a = c.advice.single { it.kind == AdviceKind.ELECTION }
        assertEquals(20, a.count)
        assertEquals(c.worstConcern(), a.concern)
        c.approval = 80
        c.updateAdvice()
        assertTrue(c.advice.none { it.kind == AdviceKind.ELECTION })
        // Not told again, after a save either.
        c = SaveGame.read(SaveGame.write(c))
        c.reach(1904, City.ELECTION_MONTH - 1)
        assertTrue(c.told().none { it.kind == EventKind.ElectionNear })
    }

    /** [c] saved as version 55 or 56 would have: without what came after. */
    private fun older(c: City, version: Int): ByteArray {
        c.chronicle.clear()
        val b = SaveGame.write(c)
        // 57 ends with the cap, the last election told of and the ordinance repealed, none here, 56 with the airport's tier and the noise, an empty layer's runs.
        val noise = SaveWriter().also { it.layer(c.map.noise) }.bytes().size
        val out = b.copyOf(b.size - 9 - if (version < 56) noise + 4 else 0)
        for (k in 0..3) out[4 + k] = (version shr (24 - k * 8)).toByte()
        return out
    }

    @Test
    fun savesFromBeforeElectionsHadTeethStillLoad() {
        for (version in listOf(55, 56)) {
            val c = electionEve()
            c.approval = 10
            c.runMonths(1)
            val back = SaveGame.read(older(c, version))
            assertEquals(c.funds, back.funds)
            assertEquals(c.stats.population, back.stats.population)
            assertTrue(back.elections)
            // Under way already: the cap stays as it was, and bonds can still be sold.
            assertEquals(Balance.CAPPED_TAX_OLD, back.maxTax(), "version $version")
            assertFalse(back.bondsHeld())
            back.runMonths(1)
        }
    }

    @Test
    fun opinionIsSaved() {
        val c = town()
        c.elections = true
        c.petitions += Petition(Want.PARK, 10, 28, c.monthNow + 5)
        val field = City::class.java.getDeclaredField("grant").apply { isAccessible = true }
        field.set(c, Grant(GrantKind.SEWERS, 9_000L, 80, c.monthNow + 20))
        val back = SaveGame.read(SaveGame.write(c))
        assertEquals(c.approval, back.approval)
        assertEquals(c.concerns.toList(), back.concerns.toList())
        assertTrue(back.elections)
        assertEquals(Want.PARK, back.petitions.last().want)
        val g = assertNotNull(back.grant)
        assertEquals(GrantKind.SEWERS, g.kind)
        assertEquals(9_000L, g.amount)
    }

    private fun City.setFunds(v: Long) = City::class.java.getDeclaredField("funds").apply { isAccessible = true }.setLong(this, v)

    private fun City.setTax(v: Int) {
        residentialTax = v
        commercialTax = v
        industrialTax = v
    }

    @Test
    fun aHoardCostsApprovalPastAFairReserve() {
        val upkeep = 10_000L
        val free = upkeep * Balance.HOARD_FREE
        fun cost(funds: Long, tax: Int, up: Long = upkeep) = Opinion.hoard(funds, up, tax, tax, tax)
        assertEquals(0, cost(free, 10))
        assertEquals(Balance.HOARD_COST / 2, cost(free * 3, 10))
        assertEquals(Balance.HOARD_COST, cost(free * Balance.HOARD_FULL, 10))
        assertEquals(Balance.HOARD_COST, cost(Long.MAX_VALUE / 4, 20))
        // Lower taxes ease it, and nobody minds at a low rate.
        assertTrue(cost(free * 5, 5) in 1 until cost(free * 5, 6))
        for (tax in 0..Balance.HOARD_LOW_TAX) assertEquals(0, cost(free * 100, tax))
        // A small town, or one in debt, can save up for its first big things.
        assertEquals(0, cost(Balance.HOARD_FLOOR, 12, up = 200))
        assertEquals(0, cost(-50_000, 12))
    }

    @Test
    fun aHoardWearsApprovalDownUntilItsSpentOrTaxesCome() {
        val c = town()
        c.setTax(10)
        c.setFunds(20_000)
        val i = homeTile(c)
        val mood = c.moodAt(i)
        c.updateAdvice()
        assertEquals(0, c.hoard())
        assertTrue(c.advice.none { it.kind == AdviceKind.HOARD })
        c.setFunds(50_000_000)
        c.updateAdvice()
        assertEquals(Balance.HOARD_COST, c.hoard())
        assertEquals(mood - Balance.HOARD_COST, c.moodAt(i))
        assertEquals(Concern.TAXES, c.worstConcern())
        assertTrue(c.advice.any { it.kind == AdviceKind.HOARD })
        val spent = SaveGame.read(SaveGame.write(c))
        val low = SaveGame.read(SaveGame.write(c))
        // Nothing of it is saved: it's worked out again from the funds and taxes.
        assertEquals(c.hoard(), low.hoard())
        spent.setFunds(20_000)
        low.setTax(Balance.HOARD_LOW_TAX)
        for (t in listOf(c, spent, low)) t.runMonths(12)
        assertTrue(c.approval + 10 < spent.approval, "${c.approval} hoarding, ${spent.approval} spent")
        assertTrue(c.approval + 10 < low.approval, "${c.approval} hoarding, ${low.approval} at low taxes")
    }

    @Test
    fun aSandboxHasNoHoard() {
        val c = town()
        c.setTax(12)
        c.setFunds(50_000_000)
        assertTrue(c.hoard() > 0)
        c.sandbox = true
        assertEquals(0, c.hoard())
    }
}
