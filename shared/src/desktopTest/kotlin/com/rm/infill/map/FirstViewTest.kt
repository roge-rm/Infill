package com.rm.infill.map

import com.rm.infill.sim.City
import com.rm.infill.sim.Terrain
import com.rm.infill.sim.TerrainOptions
import kotlin.test.Test
import kotlin.test.assertEquals

class FirstViewTest {
    private val bare = TerrainOptions(water = 0, trees = 0, river = false)

    @Test
    fun startsByTheWestEdgeOnOpenGround() {
        val map = City(1, 64, 64, bare).map
        val at = firstView(map, island = false, viewWidth = 24f, viewHeight = 40f)
        assertEquals(6f, at.x)
        assertEquals(32.5f, at.y)
    }

    @Test
    fun goesRoundWaterAndKeepsAnIslandInTheMiddle() {
        val map = City(1, 64, 64, bare).map
        for (y in 0 until 64) for (x in 0 until 32) map.terrain[map.index(x, y)] = Terrain.WATER
        assertEquals(58f, firstView(map, island = false, viewWidth = 24f, viewHeight = 40f).x)
        assertEquals(32f, firstView(map, island = true, viewWidth = 24f, viewHeight = 40f).x)
    }
}
