package com.rm.infill.sim

import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The challenge towns the app carries, saved by older versions, still load and run. */
class ChallengeFilesTest {
    @Test
    fun theBundledTownsLoadAndRun() {
        val dir = listOf("../shared/src/commonMain/composeResources/files/challenges", "shared/src/commonMain/composeResources/files/challenges")
            .map { File(it) }.first { it.isDirectory }
        val files = dir.listFiles { f -> f.name.endsWith(".infill") }.orEmpty()
        assertTrue(files.size == Challenge.entries.size, "${files.size} files")
        for (f in files) {
            val c = SaveGame.read(f.readBytes())
            repeat(40) { c.tick() }
            assertTrue(c.stats.population > 1000, "${f.name}: ${c.stats.population}")
        }
    }

    @Test
    fun aChallengeStartsWithItsOwnFiguresAndFunds() {
        val dir = listOf("../shared/src/commonMain/composeResources/files/challenges", "shared/src/commonMain/composeResources/files/challenges")
            .map { File(it) }.first { it.isDirectory }
        for (ch in Challenge.entries) {
            val bytes = File(dir, "${ch.id}.infill").readBytes()
            val c = SaveGame.read(bytes)
            val funds = c.funds
            val approval = c.approval
            c.startChallenge(ch)
            assertEquals(ch.funds ?: funds, c.funds, ch.id)
            assertEquals(approval, c.approval, ch.id)
            assertEquals(Opinion.taxes(c.residentialTax, c.commercialTax, c.industrialTax), c.concerns[Concern.TAXES.ordinal], ch.id)
            assertEquals(c.funds, c.history.values(Series.Funds).last(), ch.id)
            // The budget's month and the trips are the town's now, near what the first month comes to.
            val income = c.stats.income
            val green = c.stats.greenTrips
            assertTrue(green > 0, ch.id)
            repeat(31) { c.tick() }
            assertTrue(abs(c.stats.income - income) * 20 < income, "${ch.id}: $income, then ${c.stats.income}")
        }
        assertEquals(100_000L, Challenge.RENEWAL.funds)
    }

    @Test
    fun intoTheRedStartsWithTheOverseerIn() {
        val dir = listOf("../shared/src/commonMain/composeResources/files/challenges", "shared/src/commonMain/composeResources/files/challenges")
            .map { File(it) }.first { it.isDirectory }
        for (ch in Challenge.entries) {
            val c = SaveGame.read(File(dir, "${ch.id}.infill").readBytes())
            val told = ArrayList<EventKind>()
            fun listen() = c.takeEvents { told += it.kind }
            listen()
            told.clear()
            c.startChallenge(ch)
            listen()
            if (ch != Challenge.INTO_THE_RED) {
                assertTrue(!c.overseen && EventKind.OverseerIn !in told, ch.id)
                continue
            }
            // In, told of once, with its limits, and the advice line says so.
            assertTrue(c.overseen)
            assertEquals(listOf(EventKind.OverseerIn), told)
            assertEquals(1, c.chronicle.count { it.event.kind == EventKind.OverseerIn })
            assertTrue(c.advice.any { it.kind == AdviceKind.OVERSEEN })
            assertEquals(Bonds.RATINGS.size - 1, c.rating)
            assertTrue(!c.canSellBond(1))
            for (f in listOf(c.policeFunding, c.fireFunding, c.parkFunding, c.schoolFunding, c.healthFunding)) assertTrue(f <= Balance.OVERSEER_FUNDING)
            assertTrue((0 until c.map.size).any { c.plan(Action.PlaceBuilding(BuildingType.PARK, it % c.map.width, it / c.map.width)).problem == Problem.Overseen })
            assertEquals(0, c.challengeHave(ChallengeGoal(ChallengeMeasure.OUT_OF_DEBT, 1)))
            // The first month's budget is near what it says at the start, cuts and all.
            val upkeep = c.stats.upkeep
            val month = c.month
            while (c.month == month) c.tick()
            assertTrue(abs(c.stats.upkeep - upkeep) * 10 < upkeep, "$upkeep, then ${c.stats.upkeep}")
            // It stays, with nothing more said of it or the rating, also in a save.
            repeat(31 * 4) { c.tick() }
            listen()
            assertTrue(c.overseen)
            assertEquals(1, told.count { it == EventKind.OverseerIn })
            assertTrue(EventKind.RatingDown !in told && EventKind.RatingUp !in told)
            val back = SaveGame.read(SaveGame.write(c))
            assertTrue(back.overseen)
            assertEquals(1, back.chronicle.count { it.event.kind == EventKind.OverseerIn })
            // Out once the debt's paid, told of once.
            City::class.java.getDeclaredField("funds").apply { isAccessible = true }.setLong(c, 1_000_000L)
            repeat(31) { c.tick() }
            listen()
            assertTrue(!c.overseen)
            assertEquals(1, told.count { it == EventKind.OverseerOut })
        }
    }
}
