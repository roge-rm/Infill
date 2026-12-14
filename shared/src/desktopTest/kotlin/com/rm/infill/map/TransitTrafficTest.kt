package com.rm.infill.map

import com.rm.infill.sim.Action
import com.rm.infill.sim.BuildingType
import com.rm.infill.sim.Callout
import com.rm.infill.sim.CalloutKind
import com.rm.infill.sim.City
import com.rm.infill.sim.Junction
import com.rm.infill.sim.LineState
import com.rm.infill.sim.Mode
import com.rm.infill.sim.TerrainOptions
import com.rm.infill.sim.Zone
import java.lang.reflect.Field
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue

class TransitTrafficTest {
    /** A town on a main road with a crossing with lights at x 60, as in [TrafficFlowTest]. */
    private fun town(): City {
        val c = City(1, 128, 128, TerrainOptions(water = 0, trees = 0, river = false))
        City::class.java.getDeclaredField("funds").apply { isAccessible = true }.setLong(c, 10_000_000L)
        City::class.java.getDeclaredField("year").apply { isAccessible = true }.setInt(c, 1950)
        val m = c.map
        c.apply(Action.BuildRoad(Action.roadPath(m, 0, 64, 120, 64, true)))
        for (x in intArrayOf(30, 60, 90)) c.apply(Action.BuildRoad(Action.roadPath(m, x, 44, x, 84, true)))
        c.apply(Action.PlaceZone(10, 60, 100, 63, Zone.RESIDENTIAL))
        c.apply(Action.PlaceZone(10, 65, 50, 67, Zone.COMMERCIAL))
        c.apply(Action.PlaceZone(61, 65, 100, 67, Zone.INDUSTRIAL))
        c.apply(Action.PlaceZone(31, 44, 33, 59, Zone.RESIDENTIAL))
        c.apply(Action.PlaceZone(61, 68, 63, 84, Zone.COMMERCIAL))
        c.apply(Action.PlaceBuilding(BuildingType.COAL_PLANT, 105, 66))
        c.apply(Action.BuildPowerLine(Action.roadPath(m, 104, 66, 10, 59, false)))
        repeat(2 * 365) { c.tick() }
        c.apply(Action.SetJunction(intArrayOf(m.index(60, 64)), Junction.LIGHTS))
        repeat(40) { c.tick() }
        return c
    }

    /** Where each car and truck is, read from the movers. */
    private class Cars(movers: TripMovers) {
        val list = TripMovers::class.java.getDeclaredField("movers").apply { isAccessible = true }.get(movers) as ArrayList<*>
        private val type = Class.forName("com.rm.infill.map.TripMovers\$Mover")
        private fun f(name: String): Field = type.getDeclaredField(name).apply { isAccessible = true }
        private val kind = f("kind")
        private val count = f("count")
        private val dist = f("dist")
        private val seg = f("seg")
        private val along = f("along")
        private val xs = f("xs")
        private val ys = f("ys")
        private val heading = f("heading")
        private val under = f("under")
        private val half = f("half")
        private val pull = f("pull")
        private val leaving = f("leaving")
        val x = FloatArray(4000)
        val y = FloatArray(4000)
        val h = FloatArray(4000)
        val halves = FloatArray(4000)
        /** Each one's width in tiles, as drawn. */
        val widths = FloatArray(4000)
        val pulls = FloatArray(4000)
        val ids = arrayOfNulls<Any>(4000)
        var n = 0
        var gaveUp = 0

        fun read() {
            n = 0
            gaveUp = 0
            for (m in list) {
                if (leaving.getBoolean(m)) gaveUp++
                val k = kind.getInt(m)
                if (k != 0 && k != 1) continue
                val c = count.getInt(m)
                if (c < 2) continue
                val a = along.get(m) as FloatArray
                val d = dist.getFloat(m)
                var s = seg.getInt(m)
                while (s < c - 2 && a[s + 1] <= d) s++
                if ((under.get(m) as BooleanArray)[s]) continue
                val span = a[s + 1] - a[s]
                val u = if (span > 0f) ((d - a[s]) / span).coerceIn(0f, 1f) else 0f
                val px = xs.get(m) as FloatArray
                val py = ys.get(m) as FloatArray
                val hd = (heading.get(m) as FloatArray)[s]
                val p = pull.getFloat(m)
                val r = hd * PI.toFloat() / 180f
                x[n] = px[s] + (px[s + 1] - px[s]) * u - sin(r) * ease(p) * 0.1f
                y[n] = py[s] + (py[s + 1] - py[s]) * u + cos(r) * ease(p) * 0.1f
                h[n] = hd
                halves[n] = half.getFloat(m)
                widths[n] = if (k == 1) 0.15f else 0.13f
                pulls[n] = p
                ids[n] = m
                n++
            }
        }
    }

    /** How far car [k] is ahead of a vehicle at [x], [y] heading [heading] degrees, along and across its way, if it's going the same way. */
    private fun relative(cars: Cars, k: Int, x: Float, y: Float, heading: Float, out: FloatArray): Boolean {
        val a = heading * PI.toFloat() / 180f
        val b = cars.h[k] * PI.toFloat() / 180f
        if (cos(a - b) < 0.9f) return false
        val dx = cars.x[k] - x
        val dy = cars.y[k] - y
        out[0] = dx * cos(a) + dy * sin(a)
        out[1] = -dx * sin(a) + dy * cos(a)
        return true
    }

    @Test
    fun busesWaitAtLightsAndQueueWithTheTrafficAndKeepTheirRound() {
        val c = town()
        val m = c.map
        // Out along the main road over the lights and back.
        val out = IntArray(31) { m.index(45 + it, 64) }
        val back = IntArray(29) { m.index(74 - it, 64) }
        val route = out + back
        val states = mapOf(1 to LineState(Mode.BUS, running = true, roundTrip = 0, wait = 0, vehicles = 3, route = route))
        val fleet = TransitFleet()
        val movers = TripMovers()
        val stopped = Tiles()
        val cars = Cars(movers)
        val spot = FloatArray(3)
        val rel = FloatArray(2)
        val lights = m.index(60, 64)
        var time = 0.0
        var overlaps = 0
        var mostGaveUp = 0
        var mostOut = 0
        var heldAtRed = 0
        val lastPos = FloatArray(8)
        val stillSince = DoubleArray(8)
        var mostStill = 0.0
        val laps = ArrayList<Double>()
        // Each lap less the change in how late the bus is: the round on the timetable.
        val rounds = ArrayList<Double>()
        val lapStart = DoubleArray(8) { Double.NaN }
        val lateAtStart = FloatArray(8)
        var mostStep = 0f
        var period = 0.0
        var mostLate = 0f
        val frames = 60 * 800
        for (f in 0 until frames) {
            time += 1.0 / 60
            fleet.update(m, states, time, time, movers, stopped)
            movers.update(c.tripSample, m, time, time, 1000, stopped, fleet, hour = 8f)
            val run = fleet.runs[0]
            period = fleet.period(run)
            val n = route.size
            for (k in 0 until run.count) {
                if (!run.shown(k)) continue
                val p = run.pos[k]
                mostLate = max(mostLate, run.late[k])
                // A lap from each pass of the start of the route.
                if (p < lastPos[k] - n / 2f) {
                    if (!lapStart[k].isNaN()) {
                        laps += time - lapStart[k]
                        rounds += time - lapStart[k] - (run.late[k] - lateAtStart[k])
                    }
                    lapStart[k] = time
                    lateAtStart[k] = run.late[k]
                } else if (f > 0) {
                    mostStep = max(mostStep, p - lastPos[k])
                }
                if (abs(p - lastPos[k]) > 1e-3f || f == 0) stillSince[k] = time
                mostStill = max(mostStill, time - stillSince[k])
                lastPos[k] = p
                val j = floor(p + 0.5f).toInt()
                val i = j.mod(n)
                // Standing at the line on red.
                if (route[(i + 1) % n] == lights && run.vel[k] < 0.01f && signal(lights, vertical = false, time) == LIGHT_RED) heldAtRed++
            }
            if (f % 10 == 0) {
                cars.read()
                mostGaveUp = max(mostGaveUp, cars.gaveUp)
                mostOut = max(mostOut, cars.list.size)
                for (k in 0 until run.count) {
                    if (!run.shown(k)) continue
                    val p = run.pos[k]
                    val j = floor(p + 0.5f).toInt()
                    val n2 = route.size
                    pointThroughInto(route[(j - 1).mod(n2)], route[j.mod(n2)], route[(j + 1).mod(n2)], p + 0.5f - j, m.width, 0.15f, spot)
                    for (o in 0 until cars.n) {
                        if (!relative(cars, o, spot[0], spot[1], spot[2], rel)) continue
                        if (abs(rel[1]) < (WIDE + cars.widths[o]) / 2 && abs(rel[0]) < BUS_HALF + cars.halves[o] - 0.05f) overlaps++
                    }
                }
            }
        }
        val each = laps.joinToString { "%.1f".format(it) }
        val timetabled = rounds.joinToString { "%.1f".format(it) }
        println("period %.1f s, laps $each, on the timetable $timetabled, most late %.1f s, most step %.4f, held at red $heldAtRed frames, most still %.1f s, overlaps $overlaps, most out $mostOut, most giving up $mostGaveUp".format(period, mostLate, mostStep, mostStill))
        assertTrue(mostOut > 20, "$mostOut cars out")
        assertTrue(heldAtRed > 0, "the buses never stood at a red light")
        assertTrue(overlaps <= 3, "$overlaps times a bus was on top of a car")
        assertTrue(mostStill < 25.0, "a bus stood $mostStill s")
        assertTrue(mostGaveUp * 10 < mostOut, "$mostGaveUp of $mostOut cars giving up")
        assertTrue(laps.size >= 3, "${laps.size} laps")
        // Held time falls behind the timetable and is made up, never skipped: no jumps, and each round on the timetable as long as the sim's.
        assertTrue(mostStep < 0.03f, "a bus jumped $mostStep tiles in a frame")
        for (round in rounds) assertTrue(abs(round - period) < 0.5, "a round of $round s on the timetable for $period s")
        // Made up as it goes: the lap after a late one is shorter.
        assertTrue(mostLate < period / 3, "a bus fell $mostLate s behind")
        assertTrue(abs(laps.average() - period) < period * 0.15, "laps of ${laps.average()} s on average for a round of $period s")
    }

    @Test
    fun anAmbulanceGetsThroughTheQueueAndCarsPullOver() {
        val c = town()
        val m = c.map
        val movers = TripMovers()
        val services = ServiceTrips()
        val stopped = Tiles()
        val cars = Cars(movers)
        val trips = ServiceTrips::class.java.getDeclaredField("trips").apply { isAccessible = true }.get(services) as ArrayList<*>
        var time = 0.0
        // The traffic first, so there are queues at the lights.
        repeat(60 * 60) {
            time += 1.0 / 60
            movers.update(c.tripSample, m, time, time, 1000, stopped, hour = 8f)
        }
        val route = IntArray(76) { m.index(20 + it, 64) }
        val call = Callout(1, CalloutKind.AMBULANCE, route, intArrayOf(70), route[70], true, 0)
        val calls = listOf(call)
        val rel = FloatArray(2)
        var passed = 0
        var pulledOver = 0f
        var overlaps = 0
        val aheadOf = HashSet<Any>()
        var took = 0.0
        val start = time
        for (f in 0 until 60 * 120) {
            time += 1.0 / 60
            movers.update(c.tripSample, m, time, time, 1000, stopped, services = services, hour = 8f)
            services.update(calls, m, time, c.year, movers, stopped)
            if (trips.isEmpty()) {
                took = time - start
                break
            }
            val trip = trips[0]!!
            val pos = trip.javaClass.getDeclaredField("pos").apply { isAccessible = true }.getFloat(trip)
            val side = trip.javaClass.getDeclaredField("side").apply { isAccessible = true }.getFloat(trip)
            if (pos >= 70f) continue
            val j = floor(pos + 0.5f).toInt().coerceIn(0, route.size - 1)
            val spot = FloatArray(3)
            pointThroughInto(if (j > 0) route[j - 1] else -1, route[j], if (j < route.size - 1) route[j + 1] else -1, pos + 0.5f - j, m.width, side, spot)
            cars.read()
            for (o in 0 until cars.n) {
                if (!relative(cars, o, spot[0], spot[1], spot[2], rel)) continue
                val car = cars.ids[o]!!
                if (abs(rel[1]) > 0.4f) continue
                // In its lane ahead, then behind it.
                if (rel[0] > 0.3f && rel[0] < 1.5f) aheadOf += car
                if (rel[0] < -0.3f && car in aheadOf) {
                    aheadOf -= car
                    passed++
                }
                if (abs(rel[0]) < 0.3f) {
                    pulledOver = max(pulledOver, cars.pulls[o])
                    // Alongside: pulled over far enough to clear it, by half the two widths.
                    if (abs(rel[1]) < (WIDE + cars.widths[o]) / 2) overlaps++
                }
            }
        }
        println("ambulance took %.1f s, passed $passed cars, most pulled over %.2f, overlaps $overlaps".format(took, pulledOver))
        assertTrue(took > 0.0, "the ambulance never got there")
        // 75 tiles at 1.1 tiles a second, with time for a stop and the lights.
        assertTrue(took < 90.0, "the ambulance took $took s")
        assertTrue(passed >= 1, "passed $passed cars")
        assertTrue(pulledOver > 0.5f, "pulled over $pulledOver")
        assertTrue(overlaps <= 3, "$overlaps times on top of a car")
    }
}

/** How wide a bus and an ambulance are drawn, in tiles. */
private const val WIDE = 0.17f
