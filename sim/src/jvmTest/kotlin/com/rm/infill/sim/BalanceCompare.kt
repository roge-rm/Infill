package com.rm.infill.sim

import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test

/**
 * Grows the challenges' starting towns and the playtest towns with the
 * playtest's player over a few seeds each, and writes one line a town to
 * BALANCE_OUT/compare.csv, for comparing one version's balance with another.
 * Money is the average month over the town's last year. BALANCE_SEEDS seeds a
 * town (3), BALANCE_YEARS years for the playtest towns (5), BALANCE_THREADS
 * towns at once (8), BALANCE_TOWNS some by name; each line is written as its town finishes:
 *   BALANCE_OUT=/some/folder ./gradlew :sim:jvmTest --tests '*BalanceCompare*'
 */
class BalanceCompare {
    private val out = System.getenv("BALANCE_OUT")?.let { File(it) }
    private val seeds = System.getenv("BALANCE_SEEDS")?.toIntOrNull() ?: 3
    private val years = System.getenv("BALANCE_YEARS")?.toIntOrNull() ?: 5
    private val threads = System.getenv("BALANCE_THREADS")?.toIntOrNull() ?: 8

    private class Town(val name: String, val seed: Long, val land: TerrainOptions, val year: Int?, val rail: Boolean = false, val tax: Int? = null)

    @Test
    fun compare() {
        val dir = out ?: return
        dir.mkdirs()
        val grid = TerrainOptions(water = 10, trees = 30, river = false)
        val river = TerrainOptions(water = 30, trees = 40, river = true)
        val wet = TerrainOptions(water = 30, trees = 40, river = true, climate = Climate.COASTAL)
        val coast = TerrainOptions(water = 10, trees = 30, river = false, sea = Sea.ONE_SIDE)
        val towns = listOf(
            Town("streetcar_suburb", 41, grid, 1905),
            Town("the_river_rises", 23, wet, 1925),
            Town("into_the_red", 11, grid, 1950),
            Town("renewal", 37, grid, 1970, rail = true),
            Town("green_city", 13, grid, 2005),
            Town("grid", 11, grid, null),
            Town("river", 23, river, null),
            Town("rail", 37, grid, null, rail = true),
            Town("hightax", 11, grid, null, tax = 10),
            Town("coast", 53, coast, null),
        )
        val only = System.getenv("BALANCE_TOWNS")?.split(",")?.toSet()
        val file = File(dir, "compare.csv")
        file.writeText("town,seed,year,population,income,business,inShops,inWorks,inOffices,shopJobs,industryJobs,officeJobs,workers,funds" + BalanceExtra.HEADER + "\n")
        val pool = Executors.newFixedThreadPool(threads)
        // The longest first, so the pool ends together.
        for (t in towns.filter { only == null || it.name in only }.sortedByDescending { it.year ?: 0 }) for (k in 0 until seeds) pool.execute {
            val row = grow(t, t.seed + 100L * k)
            synchronized(file) { file.appendText(row + "\n") }
        }
        pool.shutdown()
        pool.awaitTermination(1, TimeUnit.DAYS)
    }

    /** Staffing columns, for versions that count it. */
    private fun extra(c: City): String = BalanceExtra.columns(c)

    private fun grow(t: Town, seed: Long): String {
        val c = City(seed, 128, 128, t.land)
        val p = Player(c, t.rail) {}
        t.tax?.let {
            c.residentialTax = it
            c.commercialTax = it
            c.industrialTax = it
            p.taxFloor = it
        }
        p.start()
        val endYear = t.year ?: (c.year + years)
        // Challenges stop in July of their year as the maker does; playtest towns at the turn of the year.
        fun done() = if (t.year != null) c.year > t.year || (c.year == t.year && c.month >= 6) else c.year >= endYear
        val months = ArrayDeque<LongArray>()
        var month = c.month
        while (!done()) {
            repeat(Balance.DEMAND_DAYS) { c.tick() }
            p.week()
            c.takeEvents { }
            if (c.month != month) {
                month = c.month
                val s = c.stats
                months.addLast(longArrayOf(s.income.toLong(), s.commercialIncome.toLong(), s.industrialIncome.toLong(), s.officeIncome.toLong()))
                if (months.size > 12) months.removeFirst()
            }
        }
        val avg = LongArray(4) { i -> months.sumOf { it[i] } / months.size.coerceAtLeast(1) }
        val s = c.stats
        return listOf(
            t.name, seed, c.year, s.population, avg[0], avg[1] + avg[2] + avg[3], avg[1], avg[2], avg[3],
            s.shopJobs, s.industryJobs, s.officeJobs, s.workers, c.funds,
        ).joinToString(",") + extra(c)
    }
}
