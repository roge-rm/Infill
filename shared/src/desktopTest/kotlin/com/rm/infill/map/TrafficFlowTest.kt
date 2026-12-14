package com.rm.infill.map

import com.rm.infill.sim.Action
import com.rm.infill.sim.BuildingType
import com.rm.infill.sim.City
import com.rm.infill.sim.Junction
import com.rm.infill.sim.TerrainOptions
import com.rm.infill.sim.Zone
import kotlin.test.Test
import kotlin.test.assertTrue

class TrafficFlowTest {
    /** A town on a main road crossed by three side roads, one with stop signs, one with lights and one a roundabout. */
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
        c.apply(Action.SetJunction(intArrayOf(m.index(30, 64)), Junction.STOP))
        c.apply(Action.SetJunction(intArrayOf(m.index(60, 64)), Junction.LIGHTS))
        c.apply(Action.SetJunction(intArrayOf(m.index(90, 64)), Junction.ROUNDABOUT))
        repeat(40) { c.tick() }
        return c
    }

    @Test
    fun trafficEasesThroughCrossingsWithoutLockingUp() {
        val c = town()
        val sample = c.tripSample
        assertTrue(sample.size > 0, "a sample")
        val m = c.map
        assertTrue(m.control[m.index(30, 64)] == Junction.STOP && m.control[m.index(60, 64)] == Junction.LIGHTS && m.control[m.index(90, 64)] == Junction.ROUNDABOUT, "the crossings")
        val movers = TripMovers()
        val stopped = Tiles()
        val list = TripMovers::class.java.getDeclaredField("movers").apply { isAccessible = true }.get(movers) as ArrayList<*>
        var moving = 0
        var mostLeaving = 0
        var mostOut = 0
        var time = 0.0
        for (f in 0 until 60 * 150) {
            time += 1.0 / 60
            movers.update(sample, c.map, time, time, 1000, stopped, hour = 8f)
            if (f % 60 == 0 && list.isNotEmpty()) {
                val field = list[0]!!.javaClass.getDeclaredField("leaving").apply { isAccessible = true }
                val leaving = list.count { field.getBoolean(it) }
                mostLeaving = maxOf(mostLeaving, leaving)
                mostOut = maxOf(mostOut, list.size)
                val v = list[0]!!.javaClass.getDeclaredField("v").apply { isAccessible = true }
                moving = maxOf(moving, list.count { v.getFloat(it) > 0.2f })
            }
        }
        println("most out $mostOut, most going at speed $moving, most giving up at once $mostLeaving")
        assertTrue(moving > 10, "$moving going")
        assertTrue(mostOut > 20, "$mostOut out")
        assertTrue(mostLeaving * 10 < mostOut, "$mostLeaving of $mostOut giving up")
    }
}
