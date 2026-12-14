package com.rm.infill.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import com.rm.infill.sim.Balance
import com.rm.infill.sim.CityMap
import com.rm.infill.sim.TrainRoute
import com.rm.infill.sound.Recipes
import com.rm.infill.sound.TownSound
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Trains along the lines they ran last month, as [fleet] has them: out along
 * the track, a stop at the far end, and back again. Adds the level crossings
 * a train is on to [crossings], so the road traffic can wait. At night their
 * lamps go into [night].
 */
internal fun DrawScope.drawTrains(fleet: TrainFleet, map: CityMap, camera: Camera, smoke: Boolean, crossings: Tiles, steam: Boolean = true, behind: (Float, Float) -> Boolean = { _, _ -> false }, night: NightLights? = null, time: Double = 0.0) {
    val t = camera.tilePx
    if (fleet.runs.isEmpty() || t < MIN_TILE_PX) return
    val topLeft = camera.screenToTile(Offset.Zero, size)
    val bottomRight = camera.screenToTile(Offset(size.width, size.height), size)
    val at = trainHere
    val point = trainPoint
    for (r in fleet.runs.indices) {
        val run = fleet.runs[r]
        val route = run.route as TrainRoute
        val path = run.tiles
        if (path.size < 2) continue
        val k = run.seed
        val length = (path.size - 1).toFloat()
        val cars = if (route.passengers) PASSENGER_CARS else if (route.containers) CONTAINER_CARS else FREIGHT_CARS
        for (n in 0 until run.count) {
            if (!run.shown(n)) continue
            val alpha = run.alpha[n]
            fleet.place(run, n, at)
            val head = at.head
            val forward = at.forward
            for (c in 0 until cars + 2) {
                // Engine, tender, then the cars, each behind the last.
                val s = if (forward) head - c * CAR_GAP else head + c * CAR_GAP
                if (s < 0f || s > length) continue
                // Out of sight in a tunnel.
                if (route.hidden[min(path.size - 1, (s + 0.5f).toInt())]) continue
                pointOnInto(path, s, map.width, point)
                val x = point[0]
                val y = point[1]
                val heading = point[2]
                if (x < topLeft.x - 1 || y < topLeft.y - 1 || x > bottomRight.x + 1 || y > bottomRight.y + 1) continue
                val tile = path[min(path.size - 1, (s + 0.5f).toInt())]
                if (map.road[tile].toInt() != 0) crossings.add(tile)
                val kind = when (c) {
                    0 -> if (steam) Car.Engine else Car.Diesel
                    1 -> if (steam) Car.Tender else Car.Diesel
                    else -> if (route.passengers) Car.Coach else if (route.containers) Car.Container else FREIGHT[(k * 3 + c) % FREIGHT.size]
                }
                if (!behind(x, y)) {
                    val spot = camera.tileToScreen(x, y, size)
                    car(spot, t, heading, kind, k + c, alpha)
                    // Its lamps face the way it's going, which is back along the track on the way home.
                    if (alpha >= LAMPS_FROM) night?.railCar(x, y, spot, t, if (forward) heading else heading + 180f, t * CAR_LENGTH, t * 0.36f, c == 0, c == cars + 1, kind == Car.Coach, steam)
                }
                if (c == 0 && smoke && steam && alpha >= LAMPS_FROM) puffs(camera.tileToScreen(x, y, size), t, time, k * 7 + n)
            }
        }
    }
}

/** Room for [drawTrains], kept between frames; drawn on the screen's thread only. */
private val trainHere = TrainAt()
private val trainPoint = FloatArray(3)

/** How many trains run on [route]: more on a busier line, up to [most]. */
internal fun trainsOn(route: TrainRoute, most: Int) = min(most, 1 + route.load / (Balance.TRAIN_LOAD * 30))

/** Where a train's engine is along its route, which way it's going, and how fast, 0 to 1. */
internal class TrainAt {
    var head = 0f
    var forward = true
    var speed = 0f

    fun set(head: Float, forward: Boolean, speed: Float) {
        this.head = head
        this.forward = forward
        this.speed = speed
    }
}

/**
 * The trains on each route: out along the track, a stop at the far end,
 * back, and a stop. A busier line has more of them, up to the most asked.
 * New ones start standing at the near end and those over the number finish
 * their run there; a route that's changed carries each train over to the
 * same tile, by its distance along the old one.
 */
internal class TrainFleet : Fleet<TrainRoute>() {
    private val was = TrainAt()

    /** Room for [trainSounds], kept between frames: the list it gives, the movers in it and its scratch. */
    val sounds = ArrayList<TownSound.Mover>()
    val soundPool = ArrayList<TownSound.Mover>()
    val soundAt = TrainAt()
    val soundPoint = FloatArray(3)

    override fun tiles(route: TrainRoute) = route.tiles
    override fun wanted(route: TrainRoute, most: Int) = if (route.tiles.size < 2) 0 else trainsOn(route, most)
    override fun same(run: Run, route: TrainRoute) = run.route === route || run.tiles.contentEquals(route.tiles)
    override fun period(run: Run): Double = trainPeriod(run.tiles.size)
    override fun entry(run: Run): Double = (2 * trainLeg(run.tiles.size) + STOP) / period(run)
    override fun exit(run: Run): Double = entry(run)
    override fun start(run: Run, n: Int, count: Int, time: Double): Double {
        val period = period(run)
        return (time + (run.seed * 0.37f + n.toFloat() / count) * period).mod(period) / period
    }

    override fun carry(run: Run, i: Int, old: IntArray, oldPeriod: Double, phase: Double): Double {
        if (old.size < 2 || run.tiles.size < 2) return Double.NaN
        val into = phase * oldPeriod
        trainAt(old.size, into, was)
        val near = (was.head + 0.5f).toInt().coerceIn(0, old.size - 1)
        val j = nearestOn(run.tiles, old[near], near.toFloat(), old.size)
        if (j < 0) return Double.NaN
        val length = (run.tiles.size - 1).toFloat()
        val s = (j + was.head - near).coerceIn(0f, length)
        val leg = trainLeg(run.tiles.size)
        val oldLeg = trainLeg(old.size)
        val far = s >= length - 0.5f
        val home = s <= 0.5f
        val t = when {
            into < oldLeg -> leg * unease(s / length)
            into < oldLeg + STOP && far -> leg + (into - oldLeg)
            into < oldLeg + STOP -> leg * unease(s / length)
            into < 2 * oldLeg + STOP -> leg + STOP + leg * unease(1f - s / length)
            home -> 2 * leg + STOP + (into - 2 * oldLeg - STOP)
            else -> leg + STOP + leg * unease(1f - s / length)
        }
        return t / period(run)
    }

    /** Where train [n] of [run] is now, into [out]. */
    fun place(run: Run, n: Int, out: TrainAt) = trainAt(run.tiles.size, run.phase[n] * period(run), out)
}

/** Seconds a train takes along a route of [tiles] tiles one way, and for the whole round. */
private fun trainLeg(tiles: Int) = (tiles - 1) / SPEED.toDouble()
private fun trainPeriod(tiles: Int) = 2 * (trainLeg(tiles) + STOP)

/** A train [into] seconds round a route of [tiles] tiles: out along the track, a stop at the far end, back, and a stop. Written to [out]. */
internal fun trainAt(tiles: Int, into: Double, out: TrainAt) {
    val length = (tiles - 1).toFloat()
    val leg = trainLeg(tiles).toFloat()
    val phase = into.toFloat()
    // How fast the eased run is going, as a share of its fastest, halfway.
    fun pace(u: Float) = 4f * u * (1 - u)
    when {
        phase < leg -> out.set(length * ease(phase / leg), true, pace(phase / leg))
        phase < leg + STOP -> out.set(length, true, 0f)
        phase < 2 * leg + STOP -> out.set(length * (1 - ease((phase - leg - STOP) / leg)), false, pace((phase - leg - STOP) / leg))
        else -> out.set(0f, false, 0f)
    }
}

/** Every train's engine in [fleet] as something the town's sound can place, out of sight in a tunnel or not. */
internal fun trainSounds(fleet: TrainFleet, width: Int, most: Int, kind: Float): List<TownSound.Mover> {
    val out = fleet.sounds
    out.clear()
    if (most == 0) return out
    val at = fleet.soundAt
    val point = fleet.soundPoint
    for (run in fleet.runs) {
        val route = run.route as TrainRoute
        if (run.tiles.size < 2) continue
        for (n in 0 until run.count) {
            if (!run.shown(n)) continue
            fleet.place(run, n, at)
            pointOnInto(run.tiles, at.head, width, point)
            val hidden = route.hidden[min(run.tiles.size - 1, (at.head + 0.5f).toInt())]
            val pool = fleet.soundPool
            if (out.size == pool.size) pool += TownSound.Mover(0, 0, 0f, 0f, 0f, 0f)
            val mover = pool[out.size]
            mover.set(
                TownSound.KEY_MOVERS + run.seed * 8 + n, Recipes.TRAIN, point[0], point[1], kind, 0.15f + 0.85f * at.speed,
                (if (hidden) 0.3f else 1f) * run.alpha[n],
            )
            out += mover
        }
    }
    return out
}

private enum class Car { Engine, Tender, Diesel, Coach, Boxcar, Hopper, Flatcar, Container }

private val FREIGHT = listOf(Car.Boxcar, Car.Hopper, Car.Flatcar, Car.Boxcar)

/**
 * Where [s] tiles along [path] is, as a point on the map in tiles, and which
 * way the track runs there, in degrees clockwise from east, written to [out]
 * as x, y and heading. Each tile is crossed from the middle of the edge it's
 * entered by to the middle of the one it's left by: straight through, or
 * round a quarter circle where the track bends, as it's drawn.
 */
internal fun pointOnInto(path: IntArray, s: Float, width: Int, out: FloatArray) {
    val n = path.size
    val i = (s + 0.5f).toInt().coerceIn(0, n - 1)
    val u = (s - (i - 0.5f)).coerceIn(0f, 1f)
    pointThroughInto(if (i > 0) path[i - 1] else -1, path[i], if (i < n - 1) path[i + 1] else -1, u, width, 0f, out)
}

/**
 * Where something is [u] of the way across tile [here], come from [prev] and
 * going on to [next] (-1 for neither, at an end), and its heading in degrees
 * clockwise from east: straight through, or round a quarter circle about the
 * corner between the edge it came in by and the one it leaves by. [side] moves
 * it that far to the right of the way it's going, for a lane, so round a bend
 * it keeps the same distance from the middle.
 */
internal fun pointThrough(prev: Int, here: Int, next: Int, u: Float, width: Int, side: Float = 0f): Triple<Float, Float, Float> {
    val out = FloatArray(3)
    pointThroughInto(prev, here, next, u, width, side, out)
    return Triple(out[0], out[1], out[2])
}

/** As [pointThrough], written to [out] as x, y and heading in degrees, without allocating. */
internal fun pointThroughInto(prev: Int, here: Int, next: Int, u: Float, width: Int, side: Float, out: FloatArray) {
    val cx = here % width + 0.5f
    val cy = here / width + 0.5f
    val ix = if (prev >= 0) (here % width - prev % width).coerceIn(-1, 1) else if (next >= 0) (next % width - here % width).coerceIn(-1, 1) else 1
    val iy = if (prev >= 0) (here / width - prev / width).coerceIn(-1, 1) else if (next >= 0) (next / width - here / width).coerceIn(-1, 1) else 0
    val ox = if (next >= 0) (next % width - here % width).coerceIn(-1, 1) else ix
    val oy = if (next >= 0) (next / width - here / width).coerceIn(-1, 1) else iy
    if (ix == ox && iy == oy) {
        offsetInto(cx + ix * (u - 0.5f), cy + iy * (u - 0.5f), atan2(iy.toFloat(), ix.toFloat()), side, out)
        return
    }
    if (ix == -ox && iy == -oy) {
        // Turning back at the end of a line: in to the middle, then out the way it came.
        if (u < 0.5f) offsetInto(cx + ix * (u - 0.5f), cy + iy * (u - 0.5f), atan2(iy.toFloat(), ix.toFloat()), side, out)
        else offsetInto(cx + ox * (u - 0.5f), cy + oy * (u - 0.5f), atan2(oy.toFloat(), ox.toFloat()), side, out)
        return
    }
    val cornerX = cx - ix * 0.5f + ox * 0.5f
    val cornerY = cy - iy * 0.5f + oy * 0.5f
    val from = atan2(cy - iy * 0.5f - cornerY, cx - ix * 0.5f - cornerX)
    var sweep = atan2(cy + oy * 0.5f - cornerY, cx + ox * 0.5f - cornerX) - from
    if (sweep > PI) sweep -= (2 * PI).toFloat()
    if (sweep < -PI) sweep += (2 * PI).toFloat()
    val a = from + sweep * u
    // Moving round the circle one way or the other, the way runs square to the radius.
    val heading = a + if (sweep > 0) (PI / 2).toFloat() else -(PI / 2).toFloat()
    offsetInto(cornerX + 0.5f * cos(a), cornerY + 0.5f * sin(a), heading, side, out)
}

private fun offsetInto(x: Float, y: Float, heading: Float, side: Float, out: FloatArray) {
    if (side == 0f) {
        out[0] = x
        out[1] = y
    } else {
        out[0] = x - side * sin(heading)
        out[1] = y + side * cos(heading)
    }
    out[2] = degrees(heading)
}

private fun degrees(radians: Float) = radians * 180f / PI.toFloat()

/** Slow away and slow in, quicker in between. */
internal fun ease(u: Float): Float = u * u * (3 - 2 * u)

private fun DrawScope.car(at: Offset, t: Float, heading: Float, kind: Car, seed: Int, alpha: Float) {
    val long = t * CAR_LENGTH
    val wide = t * 0.36f
    // Drawn lying east to west, then turned the way the track runs.
    rotate(heading, at) {
        fun part(lengthShare: Float, widthShare: Float, colour: Color) {
            val size = Size(long * lengthShare, wide * widthShare)
            drawRect(colour, Offset(at.x - size.width / 2, at.y - size.height / 2), size, alpha)
        }
        when (kind) {
            Car.Engine -> {
                part(1f, 1f, ENGINE)
                // The boiler down the middle, and the chimney.
                part(0.7f, 0.5f, BOILER)
                drawCircle(Color.Black, t * 0.07f, at, alpha)
            }
            Car.Diesel -> {
                // A hood unit: the long body, the cab at the front end, the radiator grilles on the roof.
                part(1f, 1f, DIESEL)
                part(0.9f, 0.55f, DIESEL_ROOF)
                drawRect(DIESEL_CAB, Offset(at.x + long * 0.25f, at.y - wide * 0.4f), Size(long * 0.2f, wide * 0.8f), alpha)
            }
            Car.Tender -> {
                part(1f, 1f, ENGINE)
                part(0.7f, 0.6f, COAL)
            }
            Car.Coach -> {
                part(1f, 1f, COACHES[seed.mod(COACHES.size)])
                part(0.9f, 0.4f, COACH_ROOF)
            }
            Car.Boxcar -> {
                part(1f, 1f, BOXCAR)
                part(0.04f, 1f, BOXCAR_SEAM)
            }
            Car.Hopper -> {
                part(1f, 1f, HOPPER)
                part(0.8f, 0.6f, COAL)
            }
            Car.Flatcar -> {
                part(1f, 1f, FLATCAR)
                part(0.6f, 0.7f, LUMBER)
            }
            Car.Container -> {
                part(1f, 0.8f, FLATCAR)
                part(0.9f, 0.9f, BOXES[seed.mod(BOXES.size)])
                part(0.02f, 0.9f, FLATCAR)
            }
        }
    }
}

/** A few puffs of smoke rising from the engine. */
internal fun DrawScope.puffs(at: Offset, t: Float, time: Double, seed: Int) {
    // The clock's share of a puff's life, taken in Double so it stays exact.
    val now = (time * 0.8).mod(1.0).toFloat()
    for (k in 0 until 4) {
        val age = (now + k / 4f + (seed * 0.13f) % 1f) % 1f
        drawCircle(SMOKE, t * (0.08f + age * 0.18f), Offset(at.x + age * t * 0.3f, at.y - t * 0.2f - age * t * 0.9f), alpha = 0.55f * (1 - age))
    }
}

/** How far a train's faded in before its lamps and smoke show. */
private const val LAMPS_FROM = 0.5f

/** Tiles a second on the way, and seconds stopped at each end. */
private const val SPEED = 2.2f
private const val STOP = 5f

/** How long a car is, and how far apart their middles are, in tiles. */
private const val CAR_LENGTH = 0.78f
private const val CAR_GAP = 0.85f
private const val PASSENGER_CARS = 3
private const val FREIGHT_CARS = 5
private const val CONTAINER_CARS = 8
private val DIESEL = Color(0xFF8A2A22)
private val DIESEL_ROOF = Color(0xFF5A5A60)
private val DIESEL_CAB = Color(0xFFD8C8A0)
private val BOXES = listOf(Color(0xFFB5452F), Color(0xFF2F5F9A), Color(0xFF3F8A4A), Color(0xFFD08A2A), Color(0xFF8A8F96), Color(0xFF7A3F7A))

private const val MIN_TILE_PX = 12f

private val ENGINE = Color(0xFF1F2024)
private val BOILER = Color(0xFF3A3C42)
private val COAL = Color(0xFF15151A)
private val COACHES = listOf(Color(0xFF6B2330), Color(0xFF2E4A3A))
private val COACH_ROOF = Color(0xFF4A4A50)
private val BOXCAR = Color(0xFF7A4A2E)
private val BOXCAR_SEAM = Color(0xFF4E2E1C)
private val HOPPER = Color(0xFF2A2A2E)
private val FLATCAR = Color(0xFF5A4632)
private val LUMBER = Color(0xFFC29A62)
private val SMOKE = Color(0xFFD8D8DA)
