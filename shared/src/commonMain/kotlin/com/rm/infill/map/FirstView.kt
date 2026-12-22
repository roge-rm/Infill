package com.rm.infill.map

import androidx.compose.ui.geometry.Offset
import com.rm.infill.sim.CityMap
import com.rm.infill.sim.Terrain
import kotlin.math.abs
import kotlin.math.min

/**
 * Where an empty town's view starts, as a centre in tiles, for a view
 * [viewWidth] by [viewHeight] tiles: at the edge of the map where there's the
 * most open ground to start a street on, with the edge [INSET] of the way in
 * from that side of the screen. The middle on an [island], or with no land at
 * the edge.
 */
fun firstView(map: CityMap, island: Boolean, viewWidth: Float, viewHeight: Float): Offset {
    val middle = Offset(map.width / 2f, map.height / 2f)
    if (island) return middle
    var best = middle
    var bestScore = Int.MIN_VALUE
    // West, east, south, north: the sides first, as the strip and the tools cover less of them.
    for (side in 0 until 4) {
        val upright = side < 2
        val length = if (upright) map.height else map.width
        val across = if (upright) map.width else map.height
        fun tile(along: Int, depth: Int): Int {
            val d = if (side == 0 || side == 3) depth else across - 1 - depth
            return if (upright) map.index(d, along) else map.index(along, d)
        }
        for (at in HALF until length - HALF) {
            // A street needs land at the edge to start from.
            if (map.terrain[tile(at, 0)] == Terrain.WATER) continue
            var open = 0
            for (along in at - HALF..at + HALF) for (depth in 0 until DEPTH) {
                val t = map.terrain[tile(along, depth)]
                if (t != Terrain.WATER && t != Terrain.TREES) open++
            }
            // Nearer the middle of a side, and an earlier side, win where the ground is as good.
            val score = open * 8 - abs(at - length / 2) - side * 16
            if (score <= bestScore) continue
            bestScore = score
            val inX = min(viewWidth * INSET, map.width / 2f)
            val inY = min(viewHeight * INSET, map.height / 2f)
            val y = (at + 0.5f).coerceIn(inY, map.height - inY)
            val x = (at + 0.5f).coerceIn(inX, map.width - inX)
            best = when (side) {
                0 -> Offset(inX, y)
                1 -> Offset(map.width - inX, y)
                2 -> Offset(x, map.height - inY)
                else -> Offset(x, inY)
            }
        }
    }
    return best
}

/** The patch of ground looked at: this many tiles each way along the edge, and this many in from it. */
private const val HALF = 6
private const val DEPTH = 10
private const val INSET = 0.25f
