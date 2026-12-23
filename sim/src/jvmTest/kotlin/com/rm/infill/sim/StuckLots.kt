package com.rm.infill.sim

import java.io.File
import kotlin.test.Test

/**
 * What keeps each lot of saved towns from going up a rung. Only runs with
 * STUCK_IN set to a folder of saves; writes stuck.txt to STUCK_OUT.
 */
class StuckLots {
    @Test
    fun report() {
        val dir = System.getenv("STUCK_IN")?.let { File(it) } ?: return
        val out = File(System.getenv("STUCK_OUT") ?: dir.path, "stuck.txt").printWriter()
        for (f in dir.listFiles()!!.filter { it.name.endsWith(".infill") }.sorted()) {
            val c = SaveGame.read(f.readBytes())
            // A month on, so everything worked out from the town is there.
            repeat(31) { c.tick() }
            out.println("== ${f.name} ${c.year} people ${c.stats.population} built ${c.stats.landBuilt}")
            for (z in listOf(Zone.RESIDENTIAL, Zone.COMMERCIAL, Zone.INDUSTRIAL, Zone.FARMLAND, Zone.OFFICE, Zone.MIXED)) zone(c, z) { out.println(it) }
        }
        out.close()
    }

    private fun zone(c: City, zone: Byte, line: (String) -> Unit) {
        val m = c.map
        val states = sortedMapOf<String, Int>()
        val types = HashMap<String, Int>()
        var tiles = 0
        val seen = HashSet<Int>()
        val sums = LongArray(7)
        var short = 0
        val dens = IntArray(6)
        for (i in 0 until m.size) {
            if (m.zone[i] != zone) continue
            tiles++
            dens[m.density[i].toInt().coerceIn(0, 5)]++
            val b = c.buildingAt(i % m.width, i / m.width)
            if (b != null && !seen.add(b.id)) continue
            if (b != null) types[b.type.name] = (types[b.type.name] ?: 0) + 1
            val k = when {
                b != null && b.underway > 0 -> "going up"
                b != null && b.type.zone != zone -> "other zone"
                m.brownfield[i].toInt() != 0 -> "brownfield"
                b == null && m.rubble[i].toInt() != 0 -> "rubble"
                else -> {
                    val next = (if (b == null) BuildingType.rung(zone, 1) else b.type.next).filter { it.year <= c.year }
                    val t = next.firstOrNull { Density.rank(it.density) <= Density.rank(m.density[i]) && (it.density == Density.RURAL) == (m.density[i] == Density.RURAL) }
                    when {
                        next.isEmpty() -> "top of ladder"
                        t == null -> "as dense as zoned"
                        t.needsPower && !m.powered[i] -> "no power"
                        t.needsWater && !m.watered[i] -> "no water"
                        t.needsSewer && !m.sewered[i] -> "no sewer"
                        c.attraction(i, zone) < c.appealNeeded(t) -> {
                            short++
                            sums[0] += c.attraction(i, zone).toLong()
                            sums[1] += c.appealNeeded(t).toLong()
                            sums[2] += (m.landValue[i].toInt() and 0xff).toLong()
                            sums[3] += (m.crime[i].toInt() and 0xff).toLong()
                            sums[4] += (m.pollution[i].toInt() and 0xff).toLong()
                            sums[5] += (m.noise[i].toInt() and 0xff).toLong()
                            sums[6] += (m.commute[i].toInt() and 0xff).toLong()
                            "short of appeal"
                        }
                        zone != Zone.INDUSTRIAL && zone != Zone.FARMLAND && (m.landValue[i].toInt() and 0xff) < t.value -> "short of land value"
                        t.density == Density.TOWER && (m.ladderCover[i].toInt() and 0xff) < Balance.TOWER_LADDER -> "no ladders"
                        b != null && b.understaffed >= Balance.STAFF_MONTHS -> "understaffed"
                        c.whyNotAt(i) == AdviceKind.UNREACHED -> "workers can't get there"
                        c.whyNotAt(i) == AdviceKind.NO_STAFF -> "no schooled workers"
                        c.whyNotAt(i) == AdviceKind.FEW_WORKERS -> "no workers"
                        t.large -> "needs a block"
                        else -> "free to grow"
                    }
                }
            }
            val key = (if (b == null) "empty: " else "built: ") + k
            states[key] = (states[key] ?: 0) + 1
        }
        if (tiles == 0) return
        line("zone $zone tiles $tiles density ${dens.joinToString(" ")}: " + states.entries.joinToString { "${it.key} ${it.value}" })
        if (short > 0) line("  short: appeal ${sums[0] / short} of ${sums[1] / short}, value ${sums[2] / short}, crime ${sums[3] / short}, pollution ${sums[4] / short}, noise ${sums[5] / short}, commute ${sums[6] / short}")
        line("  " + types.entries.sortedByDescending { it.value }.take(9).joinToString { "${it.key} ${it.value}" })
    }
}
