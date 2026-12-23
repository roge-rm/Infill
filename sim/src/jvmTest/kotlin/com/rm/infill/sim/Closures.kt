package com.rm.infill.sim

import java.io.File

/**
 * Counts why works, farms and mines come down in a playtest, by decade: what
 * brought each down, how long it had stood, how staffed it was and what it left.
 * The cause is the step of the sim that took it, by name.
 */
class Closures(private val c: City) {
    private class Gone(val cause: String, val zone: Byte, val year: Int, val cleared: Boolean, val months: Int, val staff: Int, val short: StaffShort?, val lots: IntArray) {
        var fouled = 0
    }

    private val all = ArrayList<Gone>()
    private val fresh = ArrayList<Gone>()

    /** Buildings started, by decade and zone. */
    private val started = sortedMapOf<Int, IntArray>()
    private var known = HashSet<Int>()

    init {
        c.onGone = { b, to -> gone(b, to) }
    }

    private fun gone(b: Building, to: BuildingType?) {
        if (b.type.zone != Zone.INDUSTRIAL && b.type.zone != Zone.FARMLAND) return
        val steps = StackWalker.getInstance().walk { s -> s.map { it.className.substringAfterLast('.') to it.methodName }.toList() }
            .filter { it.first == "City" }.map { it.second.substringBefore('$') }
        // Coming down a rung takes the building off too, and has been counted.
        if (steps.first() == "removeBuilding" && steps.getOrNull(1) == "shrink") return
        val step = steps.first { it != "removeBuilding" && it != "shrink" }
        val i = c.map.index(b.x, b.y)
        val out = when {
            b.underway > 0 -> "$step, a site"
            step == "shrinkOnce" && !c.conforms(b) -> "$step, zoned for something else"
            step == "assemble" || step == "growOnce" -> "built over"
            else -> step
        }
        val lots = ArrayList<Int>()
        for (y in b.y until b.y + b.type.height) for (x in b.x until b.x + b.type.width) lots += c.map.index(x, y)
        fresh += Gone(out, c.map.zone[i].takeIf { it == Zone.INDUSTRIAL || it == Zone.FARMLAND } ?: b.type.zone, c.year, to == null, (c.year - 1900) * 12 + c.month - b.built,
            c.staffShareOf(b), c.staffShort(b), lots.toIntArray())
    }

    /** After each day: what those gone left on their lots, and what's been started. */
    fun day() {
        for (g in fresh) g.fouled = g.lots.count { c.map.brownfield[it].toInt() != 0 }
        all += fresh
        fresh.clear()
        val now = HashSet<Int>()
        for (b in c.allBuildings) {
            if (b.type.zone != Zone.INDUSTRIAL && b.type.zone != Zone.FARMLAND || b.underway == 0) continue
            now += b.id
            if (b.id !in known) started.getOrPut(c.year / 10 * 10) { IntArray(Zone.COUNT) }[b.type.zone.toInt()]++
        }
        known = now
    }

    fun write(to: File) = to.printWriter().use { out ->
        for (zone in listOf(Zone.INDUSTRIAL, Zone.FARMLAND)) {
            out.println(if (zone == Zone.INDUSTRIAL) "== works" else "== farms and mines")
            for ((decade, some) in all.filter { it.zone == zone }.groupBy { it.year / 10 * 10 }.toSortedMap()) {
                out.println("$decade: started ${started[decade]?.get(zone.toInt()) ?: 0}, gone ${some.count { it.cleared }}, down a rung ${some.count { !it.cleared }}, tiles fouled ${some.sumOf { it.fouled }}")
                for ((cause, g) in some.groupBy { it.cause + if (it.cleared) "" else " (a rung)" }.entries.sortedByDescending { it.value.size }) {
                    val months = g.map { it.months }.sorted()
                    out.println("  $cause ${g.size}: months stood ${months[months.size / 4]}/${months[months.size / 2]}/${months[months.size * 3 / 4]}, under 2 years ${months.count { it < 24 }}, " +
                        "staff ${g.sumOf { it.staff } / g.size}%, short of ${g.groupingBy { it.short?.name ?: "none" }.eachCount()}, tiles fouled ${g.sumOf { it.fouled }}")
                }
                val lots = some.filter { it.cleared && it.cause != "built over" }.flatMap { it.lots.toList() }.groupingBy { it }.eachCount()
                out.println("  lots cleared ${lots.size}, three times or more ${lots.count { it.value >= 3 }}, most ${lots.values.maxOrNull() ?: 0}")
            }
        }
    }
}
