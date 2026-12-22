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
}
