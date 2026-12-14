package com.rm.infill.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import com.rm.infill.sim.Bridge
import com.rm.infill.sim.CityMap
import com.rm.infill.sim.ShipRoute
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Ships on the way in to the ports they came to last month, as [fleet] has
 * them: in from past the edge of the map, tied up a while at the quay, and
 * out again over the edge. At night their lights go into [night]. The tiles
 * of bridges open for them go into [raised].
 */
internal fun DrawScope.drawShips(fleet: ShipFleet, map: CityMap, camera: Camera, time: Double, smoke: Boolean, raised: Tiles, night: NightLights? = null) {
    val t = camera.tilePx
    if (fleet.runs.isEmpty() || t < MIN_SHIP_PX) return
    // Where each ship is, worked out first so the bridges they pass can open before they're drawn.
    val room = shipRoom
    room.count = 0
    val open = room.open
    open.clear()
    val topLeft = camera.screenToTile(Offset.Zero, size)
    val bottomRight = camera.screenToTile(Offset(size.width, size.height), size)
    val at = room.at
    for (r in fleet.runs.indices) {
        val run = fleet.runs[r]
        val route = run.route as ShipRoute
        val path = run.tiles
        if (path.size < 2) continue
        val length = (path.size - 1).toFloat()
        for (n in 0 until run.count) {
            if (!run.shown(n)) continue
            fleet.place(run, n, at)
            // Past the edge of the map it's faded out.
            val alpha = run.alpha[n] * ((at.head + OFF) / OFF).coerceIn(0f, 1f)
            if (alpha <= 0f) continue
            val forward = at.forward
            // Tied up a little short of the berth, so a second ship waits behind the first, slowing to a stop there.
            val s = min(at.head, (length - n * SHIP_GAP).coerceAtLeast(0f))
            // A lifting or swing bridge opens while a ship's near it.
            if (s > -OPEN_REACH) for (k in maxOf(0, (s - OPEN_REACH).toInt())..minOf(path.size - 1, (s + OPEN_REACH).toInt() + 1)) {
                val i = path[k]
                if (map.bridged(i) && map.clearance(i) == Bridge.OPENS) open.add(i)
            }
            if (s >= 0f) {
                pointOnInto(path, s, map.width, shipPoint)
            } else {
                // Off the end of its way, on out the way it came in.
                pointOnInto(path, 0f, map.width, shipPoint)
                val h = shipPoint[2] * (PI.toFloat() / 180f)
                shipPoint[0] += cos(h) * s
                shipPoint[1] += sin(h) * s
            }
            val x = shipPoint[0]
            val y = shipPoint[1]
            val heading = shipPoint[2]
            if (x < topLeft.x - 2 || y < topLeft.y - 2 || x > bottomRight.x + 2 || y > bottomRight.y + 2) continue
            val point = camera.tileToScreen(x, y, size)
            val berthed = at.head >= length
            // Coming alongside, a ship swings round to lie along the quay.
            val way = if (forward) heading else heading + 180f
            val quay = alongQuay(map, path.last()).let { q -> if (kotlin.math.abs(turn(way, q)) > 90f) q + 180f else q }
            val near = ((s - (length - SWING)) / SWING).coerceIn(0f, 1f)
            val facing = way + turn(way, quay) * near
            room.next().set(x, y, point, facing, route.kind, run.seed + n, !berthed && s >= at.head, smoke && route.kind != ShipRoute.CONTAINER && route.kind != ShipRoute.LINER, alpha)
        }
    }
    // The whole of each bridge that's opening, from bank to bank.
    val spans = room.spans
    spans.clear()
    for (o in 0 until open.size) bridgeTiles(map, open[o], spans)
    drawOpenBridges(spans, map, camera, room)
    for (q in 0 until room.count) {
        val p = room.placed[q]
        ship(p.at, t, p.facing, p.kind, p.seed, wake = p.wake, alpha = p.alpha)
        if (p.smoke && p.alpha >= 0.5f) puffs(p.at, t, time, p.seed)
        if (p.alpha >= 0.5f) night?.boat(p.x, p.y, p.at, t, p.facing, t * LENGTHS[p.kind])
    }
    for (o in 0 until spans.size) raised.add(spans[o])
}

/**
 * The ships at each port: in from [OFF] tiles past the start of their way,
 * at the edge of the map, tied up, out again, then away a while. As many as
 * came last month, up to the most asked. New ones start out past the edge
 * and those over the number finish their run there.
 */
internal class ShipFleet : Fleet<ShipRoute>() {
    private val was = TrainAt()

    override fun tiles(route: ShipRoute) = route.tiles
    override fun wanted(route: ShipRoute, most: Int) = if (route.tiles.size < 2) 0 else min(most, route.ships)
    override fun same(run: Run, route: ShipRoute) = run.route === route || (run.route as ShipRoute).kind == route.kind && run.tiles.contentEquals(route.tiles)
    override fun period(run: Run): Double = 2 * shipLeg(run.tiles.size) + BERTHED + AWAY
    override fun entry(run: Run): Double = 0.0
    override fun exit(run: Run): Double = (2 * shipLeg(run.tiles.size) + BERTHED) / period(run)
    override fun start(run: Run, n: Int, count: Int, time: Double): Double {
        val period = period(run)
        return (time + (run.seed * 0.61f + n.toFloat() / count) * period).mod(period) / period
    }

    override fun carry(run: Run, i: Int, old: IntArray, oldPeriod: Double, phase: Double): Double {
        if (old.size < 2 || run.tiles.size < 2) return Double.NaN
        val into = phase * oldPeriod
        shipAt(old.size, into, was)
        val oldLeg = shipLeg(old.size)
        val leg = shipLeg(run.tiles.size)
        val length = (run.tiles.size - 1).toFloat()
        // Off the map, or tied up: as far into that.
        val t = when {
            into >= 2 * oldLeg + BERTHED -> 2 * leg + BERTHED + (into - 2 * oldLeg - BERTHED)
            was.head < 0f && into < oldLeg -> leg * unease((was.head + OFF) / (length + OFF))
            was.head < 0f -> leg + BERTHED + leg * unease(1f - (was.head + OFF) / (length + OFF))
            into >= oldLeg && into < oldLeg + BERTHED -> {
                if (old.last() != run.tiles.last()) return Double.NaN
                leg + (into - oldLeg)
            }
            else -> {
                val near = (was.head + 0.5f).toInt().coerceIn(0, old.size - 1)
                val j = nearestOn(run.tiles, old[near], near.toFloat(), old.size)
                if (j < 0) return Double.NaN
                val u = ((j + was.head - near + OFF) / (length + OFF)).coerceIn(0f, 1f)
                if (into < oldLeg) leg * unease(u) else leg + BERTHED + leg * unease(1f - u)
            }
        }
        return t / period(run)
    }

    /** Where ship [n] of [run] is now, into [out]: tiles along its way, less than 0 off the map, and whether it's coming in. */
    fun place(run: Run, n: Int, out: TrainAt) = shipAt(run.tiles.size, run.phase[n] * period(run), out)
}

/** Seconds a ship takes from past the edge to the berth on a way of [tiles] tiles. */
private fun shipLeg(tiles: Int) = (tiles - 1 + OFF) / SHIP_SPEED.toDouble()

/** A ship [into] seconds round a way of [tiles] tiles: in, tied up, out, then away a while. Written to [out]. */
private fun shipAt(tiles: Int, into: Double, out: TrainAt) {
    val length = (tiles - 1).toFloat()
    val leg = shipLeg(tiles).toFloat()
    val phase = into.toFloat()
    when {
        phase < leg -> out.set(-OFF + (length + OFF) * ease(phase / leg), true, 1f)
        phase < leg + BERTHED -> out.set(length, true, 0f)
        phase < 2 * leg + BERTHED -> out.set(-OFF + (length + OFF) * (1 - ease((phase - leg - BERTHED) / leg)), false, 1f)
        else -> out.set(-OFF, false, 0f)
    }
}

/** Room for [drawShips], kept between frames: the ships placed this frame, a point, and bridge tiles. */
private class ShipRoom {
    val placed = ArrayList<Placed>()
    var count = 0
    val point = FloatArray(3)
    val open = Tiles()
    val spans = Tiles()
    val done = Tiles()
    val span = Tiles()
    val at = TrainAt()
    val hull = Path()
    val trail = Path()

    /** The next ship to place, reusing one from an earlier frame if there is one. */
    fun next(): Placed {
        if (count == placed.size) placed.add(Placed())
        return placed[count++]
    }
}

/** Drawn on the screen's thread only. */
private val shipRoom = ShipRoom()
private val shipPoint = shipRoom.point

private class Placed {
    var x = 0f
    var y = 0f
    var at = Offset.Zero
    var facing = 0f
    var kind = 0
    var seed = 0
    var wake = false
    var smoke = false
    var alpha = 1f

    fun set(x: Float, y: Float, at: Offset, facing: Float, kind: Int, seed: Int, wake: Boolean, smoke: Boolean, alpha: Float) {
        this.x = x
        this.y = y
        this.at = at
        this.facing = facing
        this.kind = kind
        this.seed = seed
        this.wake = wake
        this.smoke = smoke
        this.alpha = alpha
    }
}

/** Adds the tiles of the bridge [i] is on, bank to bank, to [out]. */
private fun bridgeTiles(map: CityMap, i: Int, out: Tiles) {
    val ew = map.bridge[i].toInt() and Bridge.ACROSS != 0
    val dx = if (ew) 1 else 0
    val dy = if (ew) 0 else 1
    val x = i % map.width
    val y = i / map.width
    var k = 0
    while (map.inside(x - dx * k, y - dy * k) && map.bridged(map.index(x - dx * k, y - dy * k))) { out.add(map.index(x - dx * k, y - dy * k)); k++ }
    k = 1
    while (map.inside(x + dx * k, y + dy * k) && map.bridged(map.index(x + dx * k, y + dy * k))) { out.add(map.index(x + dx * k, y + dy * k)); k++ }
}

/**
 * Bridges open for a ship: a lift bridge's span raised on its towers, its
 * shadow on the water where it was; a swing bridge's span turned on its
 * pivot to lie along the channel.
 */
private fun DrawScope.drawOpenBridges(tiles: Tiles, map: CityMap, camera: Camera, room: ShipRoom) {
    val t = camera.tilePx
    val done = room.done
    done.clear()
    for (o in 0 until tiles.size) {
        val i = tiles[o]
        if (i in done) continue
        val span = room.span
        span.clear()
        bridgeTiles(map, i, span)
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var maxY = Int.MIN_VALUE
        for (q in 0 until span.size) {
            val j = span[q]
            done.add(j)
            minX = min(minX, j % map.width)
            maxX = max(maxX, j % map.width)
            minY = min(minY, j / map.width)
            maxY = max(maxY, j / map.width)
        }
        val kind = map.bridgeKind(i) ?: continue
        val ew = map.bridge[i].toInt() and Bridge.ACROSS != 0
        val x0 = minX.toFloat()
        val y0 = minY.toFloat()
        val x1 = maxX + 1f
        val y1 = maxY + 1f
        val topLeft = camera.tileToScreen(x0, y0, size)
        val bottomRight = camera.tileToScreen(x1, y1, size)
        val w = bottomRight.x - topLeft.x
        val h = bottomRight.y - topLeft.y
        // The water shows where the deck was.
        drawRect(OPEN_WATER, topLeft, Size(w, h))
        if (kind == com.rm.infill.sim.BridgeKind.SWING) {
            // Turned square to the road, on the middle of the span.
            val mx = (topLeft.x + bottomRight.x) / 2
            val my = (topLeft.y + bottomRight.y) / 2
            val long = if (ew) w else h
            val wide = t * 0.8f
            val size = if (ew) Size(wide, long) else Size(long, wide)
            drawRect(DECK_SHADOW, Offset(mx - size.width / 2 + t * 0.1f, my - size.height / 2 + t * 0.1f), size)
            drawRect(STEEL, Offset(mx - size.width / 2, my - size.height / 2), size)
            drawCircle(PIVOT, t * 0.3f, Offset(mx, my))
        } else {
            // Raised: its shadow where it was, the span itself lifted and drawn a little up the screen.
            val lift = t * 0.6f
            drawRect(DECK_SHADOW, topLeft + Offset(t * 0.15f, t * 0.15f), Size(w, h))
            drawRect(STEEL, topLeft - Offset(0f, lift), Size(w, h))
            drawRect(STEEL_EDGE, topLeft - Offset(0f, lift), Size(w, h), style = androidx.compose.ui.graphics.drawscope.Stroke(t * 0.06f))
        }
    }
}

/** The shortest turn from [from] to [to], in degrees, -180 to 180. */
private fun turn(from: Float, to: Float): Float = ((to - from) % 360f + 540f) % 360f - 180f

/** Which way a ship tied up at [berth] lies: along the shore, north to south if the land's east or west of it. */
private fun alongQuay(map: CityMap, berth: Int): Float {
    val x = berth % map.width
    val y = berth / map.width
    fun land(dx: Int, dy: Int) = map.inside(x + dx, y + dy) && map.terrain[map.index(x + dx, y + dy)] != com.rm.infill.sim.Terrain.WATER
    return if (land(1, 0) || land(-1, 0)) 90f else 0f
}

private fun DrawScope.ship(at: Offset, t: Float, heading: Float, kind: Int, seed: Int, wake: Boolean, alpha: Float) {
    val long = t * LENGTHS[kind]
    val wide = t * WIDTHS[kind]
    // Drawn bow to the east, then turned the way it's going.
    rotate(heading, at) {
        val stern = at.x - long / 2
        val bow = at.x + long / 2
        val hull = shipRoom.hull
        hull.reset()
        hull.moveTo(stern, at.y - wide / 2)
        hull.lineTo(bow - wide * 0.7f, at.y - wide / 2)
        hull.lineTo(bow, at.y)
        hull.lineTo(bow - wide * 0.7f, at.y + wide / 2)
        hull.lineTo(stern, at.y + wide / 2)
        hull.close()
        // A wake behind, then the hull.
        if (wake) {
            val trail = shipRoom.trail
            trail.reset()
            trail.moveTo(stern, at.y - wide * 0.3f)
            trail.lineTo(stern - long * 0.5f, at.y - wide * 0.55f)
            trail.lineTo(stern - long * 0.5f, at.y + wide * 0.55f)
            trail.lineTo(stern, at.y + wide * 0.3f)
            trail.close()
            drawPath(trail, WAKE, alpha = 0.18f * alpha)
        }
        drawPath(hull, HULLS[kind], alpha = alpha)
        fun block(from: Float, to: Float, share: Float, colour: Color) {
            drawRect(colour, Offset(stern + long * from, at.y - wide * share / 2), Size(long * (to - from), wide * share), alpha)
        }
        when (kind) {
            ShipRoute.STEAMER -> {
                block(0.08f, 0.75f, 0.7f, DECK)
                block(0.35f, 0.55f, 0.55f, CABIN)
                drawCircle(FUNNEL, wide * 0.18f, Offset(stern + long * 0.45f, at.y), alpha)
            }
            ShipRoute.COLLIER -> {
                block(0.08f, 0.8f, 0.7f, DECK)
                for (h in 0 until 3) block(0.15f + h * 0.2f, 0.3f + h * 0.2f, 0.55f, COAL_HOLD)
                block(0.05f, 0.15f, 0.6f, CABIN)
                drawCircle(FUNNEL, wide * 0.16f, Offset(stern + long * 0.1f, at.y), alpha)
            }
            ShipRoute.TANKER -> {
                block(0.06f, 0.8f, 0.7f, TANKER_DECK)
                drawRect(PIPE, Offset(stern + long * 0.15f, at.y - wide * 0.04f), Size(long * 0.6f, wide * 0.08f), alpha)
                block(0.04f, 0.14f, 0.65f, CABIN)
            }
            ShipRoute.LINER -> {
                block(0.08f, 0.8f, 0.75f, LINER_DECK)
                block(0.2f, 0.7f, 0.5f, CABIN)
                for (f in 0 until 2) drawCircle(LINER_FUNNEL, wide * 0.15f, Offset(stern + long * (0.38f + f * 0.16f), at.y), alpha)
            }
            ShipRoute.CONTAINER -> {
                // Rows of boxes, the bridge at the stern.
                var x = 0.16f
                var n = seed
                while (x < 0.82f) {
                    block(x, x + 0.07f, 0.8f, BOXES[n.mod(BOXES.size)])
                    x += 0.08f
                    n += 3
                }
                block(0.04f, 0.14f, 0.7f, CABIN)
            }
        }
    }
}

/** How far past the start of its way, at the edge of the map, a ship sails in from and out to, in tiles. */
private const val OFF = 3f

/** Tiles a second under way, seconds tied up and away, and how far behind a second ship waits. */
private const val SHIP_SPEED = 1.1f
private const val BERTHED = 14f
private const val AWAY = 10f
private const val SHIP_GAP = 2.4f

/** Tiles from the berth over which a ship swings round to come alongside. */
private const val SWING = 2f

private const val MIN_SHIP_PX = 8f

/** How near a ship is, in tiles along its way, when a bridge opens for it. */
private const val OPEN_REACH = 1.5f

private val OPEN_WATER = Color(0xFF3A6FB0)
private val DECK_SHADOW = Color(0x660A192D)
private val STEEL = Color(0xFF5C636B)
private val STEEL_EDGE = Color(0xFF3F4A56)
private val PIVOT = Color(0xFF8E8A82)

// By kind: steamer, collier, tanker, liner, container ship.
private val LENGTHS = floatArrayOf(1.3f, 1.6f, 2.0f, 2.2f, 2.6f)
private val WIDTHS = floatArrayOf(0.42f, 0.48f, 0.55f, 0.55f, 0.62f)
private val HULLS = listOf(Color(0xFF2A2A30), Color(0xFF3A2A24), Color(0xFF6A2A24), Color(0xFFF2F2EE), Color(0xFF2A3A5A))

private val DECK = Color(0xFF9A7A52)
private val CABIN = Color(0xFFE8E4DA)
private val FUNNEL = Color(0xFF1A1A1E)
private val COAL_HOLD = Color(0xFF18181C)
private val TANKER_DECK = Color(0xFF8A3A30)
private val PIPE = Color(0xFFC9B48A)
private val LINER_DECK = Color(0xFFC9B48A)
private val LINER_FUNNEL = Color(0xFFC0392B)
private val WAKE = Color(0xFFE8F2F8)
private val BOXES = listOf(Color(0xFFB5452F), Color(0xFF2F5F9A), Color(0xFF3F8A4A), Color(0xFFD08A2A), Color(0xFF8A8F96), Color(0xFF7A3F7A))
