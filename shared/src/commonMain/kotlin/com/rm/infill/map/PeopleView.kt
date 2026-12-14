package com.rm.infill.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import com.rm.infill.sim.City
import com.rm.infill.sim.CityMap
import com.rm.infill.sim.RoadType
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * People on the pavements and cyclists at the curb, more of them where more
 * went by last month. Each pavement has people going both ways, spaced down
 * the whole row or column of road and moving along it together, so someone
 * carries on from tile to tile; how busy a tile is decides who shows on it.
 * Nobody walks or cycles along a highway. Drawn at [alpha] as they fade
 * out for the trips.
 */
internal fun DrawScope.drawPeople(city: City, map: CityMap, camera: Camera, year: Int, time: Double, behind: (Float, Float) -> Boolean = { _, _ -> false }, alpha: Float = 1f) {
    val t = camera.tilePx
    if (t < MIN_PEOPLE_PX || alpha <= 0f) return
    val topLeft = camera.screenToTile(Offset.Zero, size)
    val bottomRight = camera.screenToTile(Offset(size.width, size.height), size)
    val x0 = floor(topLeft.x).toInt().coerceAtLeast(0)
    val y0 = floor(topLeft.y).toInt().coerceAtLeast(0)
    val x1 = ceil(bottomRight.x).toInt().coerceAtMost(map.width - 1)
    val y1 = ceil(bottomRight.y).toInt().coerceAtMost(map.height - 1)
    val clothes = if (year < BRIGHT_YEAR) DRAB else BRIGHT
    fun road(x: Int, y: Int) = map.inside(x, y) && map.road[map.index(x, y)].toInt() != 0
    for (y in y0..y1) for (x in x0..x1) {
        val i = map.index(x, y)
        val type = RoadType.of(map.road[i]) ?: continue
        if (type.limited || type.ramp) continue
        val walkers = city.walkers(i)
        val cyclists = city.cyclists(i)
        if (walkers == 0 && cyclists == 0) continue
        val across = road(x - 1, y) || road(x + 1, y)
        val down = road(x, y - 1) || road(x, y + 1)
        // Along a row, a column, or both through a crossing.
        for (pass in 0..1) {
            val row = pass == 0
            if (row && !across && down || !row && !down) continue
            val line0 = (if (row) y else LINES + x) * 8
            val start = (if (row) x else y).toFloat()
            fun each(line: Int, most: Int, want: Float, speed: Float, draw: (Float, Int) -> Unit) {
                if (want <= 0f) return
                val gap = 1f / most
                val shift = (time * speed + unit(line * 7) * gap).mod(gap * WRAP.toDouble()).toFloat()
                var j = ceil((start - shift) / gap).toInt()
                while (true) {
                    val pos = j * gap + shift
                    if (pos >= start + 1f) break
                    val seed = line * 104729 + j.mod(WRAP) * 977
                    j++
                    if (unit(seed) * most > want) continue
                    draw(pos, seed)
                }
            }
            // On foot: both pavements, both ways along each.
            val walking = min(MOST_WALKERS.toFloat(), walkers / PER_WALKER)
            for (side in 0..1) for (way in 0..1) {
                val line = line0 + side * 2 + way
                val off = PAVEMENT[side] + if (way == 0) -STEP else STEP
                each(line, MOST_WALKERS, walking, if (way == 0) WALK_SPEED else -WALK_SPEED) { pos, seed ->
                    if (behind(if (row) pos else x + off, if (row) y + off else pos)) return@each
                    val at = camera.tileToScreen(if (row) pos else x + off, if (row) y + off else pos, size)
                    walker(at, t, clothes[(seed ushr 4).mod(clothes.size)], HAIR[(seed ushr 9).mod(HAIR.size)], alpha)
                }
            }
            // Cycling: at the curb on the right, each way.
            val riding = min(MOST_CYCLISTS.toFloat(), cyclists / PER_CYCLIST)
            for (way in 0..1) {
                val line = line0 + 4 + way
                // East or south on the far side of the middle, west or north on the near.
                val forward = way == 0
                val off = if (row) (if (forward) KERB_FAR else KERB_NEAR) else (if (forward) KERB_NEAR else KERB_FAR)
                val heading = if (row) (if (forward) 0f else 180f) else (if (forward) 90f else 270f)
                each(line, MOST_CYCLISTS, riding, if (forward) BIKE_SPEED else -BIKE_SPEED) { pos, seed ->
                    if (behind(if (row) pos else x + off, if (row) y + off else pos)) return@each
                    val at = camera.tileToScreen(if (row) pos else x + off, if (row) y + off else pos, size)
                    cyclist(at, t, heading, clothes[(seed ushr 4).mod(clothes.size)], alpha)
                }
            }
        }
    }
}

/** Someone on foot, dressed for [year], their clothes and hair picked by [seed], at [alpha] opacity. */
internal fun DrawScope.person(at: Offset, t: Float, year: Int, seed: Int, alpha: Float = 1f) {
    val clothes = if (year < BRIGHT_YEAR) DRAB else BRIGHT
    walker(at, t, clothes[(seed ushr 4).mod(clothes.size)], HAIR[(seed ushr 9).mod(HAIR.size)], alpha)
}

/** Someone cycling, [heading] degrees clockwise from east, dressed for [year], at [alpha] opacity. */
internal fun DrawScope.rider(at: Offset, t: Float, heading: Float, year: Int, seed: Int, alpha: Float = 1f) {
    val clothes = if (year < BRIGHT_YEAR) DRAB else BRIGHT
    cyclist(at, t, heading, clothes[(seed ushr 4).mod(clothes.size)], alpha)
}

/** Someone on foot from above: shoulders in their clothes, and the top of their head. */
private fun DrawScope.walker(at: Offset, t: Float, clothes: Color, hair: Color, alpha: Float = 1f) {
    drawCircle(clothes, max(1.2f, t * 0.045f), at, alpha)
    drawCircle(hair, max(0.8f, t * 0.026f), at, alpha)
}

/** A cyclist from above, [heading] degrees clockwise from east: the wheels ahead and behind, and the rider between. */
private fun DrawScope.cyclist(at: Offset, t: Float, heading: Float, clothes: Color, alpha: Float = 1f) {
    rotate(heading, at) {
        val long = t * 0.26f
        val thin = max(1f, t * 0.03f)
        drawRect(FRAME, Offset(at.x - long / 2, at.y - thin / 2), Size(long, thin), alpha)
        // Handlebars across the front.
        drawRect(FRAME, Offset(at.x + long * 0.22f, at.y - t * 0.05f), Size(thin, t * 0.1f), alpha)
        drawOval(clothes, Offset(at.x - t * 0.06f, at.y - t * 0.055f), Size(t * 0.1f, t * 0.11f), alpha)
        drawCircle(HAIR[0], max(0.8f, t * 0.027f), Offset(at.x + t * 0.01f, at.y), alpha)
    }
}

/**
 * The ferries on [fleet], one on each crossing, going back and forth between
 * the two terminals with a wait at each end. At night their lights go into [night].
 */
internal fun DrawScope.drawFerries(fleet: FerryFleet, map: CityMap, camera: Camera, night: NightLights? = null) {
    val t = camera.tilePx
    if (t < MIN_FERRY_PX) return
    val topLeft = camera.screenToTile(Offset.Zero, size)
    val bottomRight = camera.screenToTile(Offset(size.width, size.height), size)
    val point = ferryPoint
    for (run in fleet.runs) {
        val path = run.tiles
        val n = path.size
        if (n < 2) continue
        val crossing = ferryCrossing(n)
        for (f in 0 until run.count) {
            if (!run.shown(f)) continue
            val alpha = run.alpha[f]
            if (alpha <= 0f) continue
            // Where it is in its round: tied up, across, tied up at the other side, back.
            val at = (run.phase[f] * fleet.period(run)).toFloat()
            val out = at < crossing + FERRY_DOCK
            val inRun = if (out) at - FERRY_DOCK else at - crossing - 2 * FERRY_DOCK
            val s = ease((inRun / crossing).coerceIn(0f, 1f)) * (n - 1)
            val pos = if (out) s else n - 1 - s
            val i = floor(pos + 0.5f).toInt().coerceIn(0, n - 1)
            val u = (pos + 0.5f - i).coerceIn(0f, 1f)
            // Which way along the path it's going.
            val dir = if (out) 1 else -1
            val prev = (i - dir).let { if (it in 0 until n) path[it] else -1 }
            val next = (i + dir).let { if (it in 0 until n) path[it] else -1 }
            pointThroughInto(prev, path[i], next, if (out) u else 1f - u, map.width, 0f, point)
            val cx = point[0]
            val cy = point[1]
            val heading = point[2]
            if (cx < topLeft.x - 1 || cx > bottomRight.x + 1 || cy < topLeft.y - 1 || cy > bottomRight.y + 1) continue
            val spot = camera.tileToScreen(cx, cy, size)
            ferry(spot, t, heading, inRun > 0f && inRun < crossing, alpha)
            if (alpha >= 0.5f) night?.boat(cx, cy, spot, t, heading, t * 0.85f)
        }
    }
}

/**
 * The ferries, kept between frames: one on each crossing, its place in the
 * round moved on each frame. A new crossing's ferry fades in tied up at the
 * first terminal, and one whose crossing's gone fades where it is.
 */
internal class FerryFleet : Fleet<IntArray>() {
    override fun tiles(route: IntArray) = route
    override fun wanted(route: IntArray, most: Int) = if (route.size < 2) 0 else min(most, 1)
    override fun same(run: Run, route: IntArray) = run.tiles.contentEquals(route)
    override fun period(run: Run): Double = 2.0 * (ferryCrossing(run.tiles.size) + FERRY_DOCK)
    override fun entry(run: Run): Double = 0.0
    override fun exit(run: Run): Double = 0.0
    override fun start(run: Run, n: Int, count: Int, time: Double): Double {
        val period = period(run)
        return (time + run.seed * 7.3f).mod(period) / period
    }

    override fun carry(run: Run, i: Int, old: IntArray, oldPeriod: Double, phase: Double): Double {
        val size = run.tiles.size
        if (old.size < 2 || size < 2) return Double.NaN
        val into = (phase * oldPeriod).toFloat()
        val oldCrossing = ferryCrossing(old.size)
        val out = into < oldCrossing + FERRY_DOCK
        val inRun = if (out) into - FERRY_DOCK else into - oldCrossing - 2 * FERRY_DOCK
        val s = ease((inRun / oldCrossing).coerceIn(0f, 1f)) * (old.size - 1)
        val pos = if (out) s else old.size - 1 - s
        val near = (pos + 0.5f).toInt().coerceIn(0, old.size - 1)
        val j = nearestOn(run.tiles, old[near], near.toFloat(), old.size)
        if (j < 0) return Double.NaN
        val along = ((j + pos - near) / (size - 1)).coerceIn(0f, 1f)
        val u = if (out) along else 1f - along
        val crossing = ferryCrossing(size)
        val legStart = if (out) FERRY_DOCK else crossing + 2 * FERRY_DOCK
        // Tied up at the same end: as long left there; otherwise as far across.
        val t = if (inRun < 0f && u == 0f) legStart + inRun else legStart + crossing * unease(u)
        return t / period(run)
    }
}

/** Seconds a ferry takes across a crossing of [tiles] tiles. */
private fun ferryCrossing(tiles: Int) = (tiles - 1) / FERRY_TILES

/** Room for [drawFerries], kept between frames; drawn on the screen's thread only. */
private val ferryPoint = FloatArray(3)
private val ferryHull = Path()
private val ferryTrail = Path()

/** A ferry centred on [at], bow [heading] degrees clockwise from east: a white hull with a cabin, and a wake when [moving]. */
private fun DrawScope.ferry(at: Offset, t: Float, heading: Float, moving: Boolean, alpha: Float) {
    val long = t * 0.85f
    val wide = t * 0.34f
    rotate(heading, at) {
        val stern = at.x - long / 2
        val bow = at.x + long / 2
        if (moving) {
            val trail = ferryTrail
            trail.reset()
            trail.moveTo(stern, at.y - wide * 0.3f)
            trail.lineTo(stern - long * 0.6f, at.y - wide * 0.6f)
            trail.lineTo(stern - long * 0.6f, at.y + wide * 0.6f)
            trail.lineTo(stern, at.y + wide * 0.3f)
            trail.close()
            drawPath(trail, WAKE, alpha = 0.2f * alpha)
        }
        val hull = ferryHull
        hull.reset()
        hull.moveTo(stern, at.y - wide / 2)
        hull.lineTo(bow - wide * 0.5f, at.y - wide / 2)
        hull.lineTo(bow, at.y)
        hull.lineTo(bow - wide * 0.5f, at.y + wide / 2)
        hull.lineTo(stern, at.y + wide / 2)
        hull.close()
        drawPath(hull, FERRY_HULL, alpha = alpha)
        drawRect(FERRY_STRIPE, Offset(stern, at.y - wide / 2), Size(long * 0.85f, wide * 0.12f), alpha)
        drawRect(FERRY_STRIPE, Offset(stern, at.y + wide * 0.38f), Size(long * 0.85f, wide * 0.12f), alpha)
        drawRect(FERRY_CABIN, Offset(stern + long * 0.25f, at.y - wide * 0.3f), Size(long * 0.45f, wide * 0.6f), alpha)
        drawCircle(FERRY_FUNNEL, wide * 0.14f, Offset(stern + long * 0.38f, at.y), alpha)
    }
}

private fun unit(n: Int): Float {
    var h = n * 374761393
    h = (h xor (h ushr 13)) * 1274126177
    return ((h xor (h ushr 16)) and 0xffff) / 65536f
}

/** Too small to see below these. */
private const val MIN_PEOPLE_PX = 20f
private const val MIN_FERRY_PX = 8f

/** People along a row repeat after this many places; column lines are numbered after the rows'. */
private const val WRAP = 4096
private const val LINES = 1 shl 16

/** At most so many on each way along a pavement of one tile, and one more for each so many who went by last month. */
private const val MOST_WALKERS = 2
private const val PER_WALKER = 400f
private const val MOST_CYCLISTS = 2
private const val PER_CYCLIST = 150f

/** Tiles a second, on foot and cycling. */
private const val WALK_SPEED = 0.12f
private const val BIKE_SPEED = 0.3f

/** Where the pavements are across a tile, and how far apart the two ways along one keep. */
private val PAVEMENT = floatArrayOf(0.15f, 0.85f)
private const val STEP = 0.02f

/** Where cyclists keep, inside each curb. */
private const val KERB_NEAR = 0.25f
private const val KERB_FAR = 0.75f

/** Ferries: tiles a second across, and seconds tied up at each end. */
private const val FERRY_TILES = 0.6f
private const val FERRY_DOCK = 4f

/** Clothes go brighter from the 1950s. */
private const val BRIGHT_YEAR = 1950
private val DRAB = listOf(Color(0xFF3A3530), Color(0xFF4A4038), Color(0xFF2E3442), Color(0xFF5A4E3E), Color(0xFF6B6258), Color(0xFF7A3A30))
private val BRIGHT = listOf(Color(0xFFC0392B), Color(0xFF2E86C1), Color(0xFFF1C40F), Color(0xFF27AE60), Color(0xFFECF0F1), Color(0xFF34495E), Color(0xFFE67E22), Color(0xFF8E44AD))
private val HAIR = listOf(Color(0xFF2A1E16), Color(0xFF5A3A22), Color(0xFF8A6A3A), Color(0xFFB8B0A0), Color(0xFF1A1A1A))
private val FRAME = Color(0xFF22252A)
private val WAKE = Color(0xFFFFFFFF)
private val FERRY_HULL = Color(0xFFF2F0EA)
private val FERRY_STRIPE = Color(0xFF2F5F6F)
private val FERRY_CABIN = Color(0xFFD8D4C8)
private val FERRY_FUNNEL = Color(0xFFC0392B)
