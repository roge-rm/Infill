package com.rm.infill.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import com.rm.infill.sim.CityMap
import com.rm.infill.sim.Mode
import com.rm.infill.sim.LineState
import com.rm.infill.sim.Heading
import com.rm.infill.sim.Junction
import com.rm.infill.sim.Stop
import com.rm.infill.sim.drivable
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Carts and cars looping along roads by last month's traffic, when there are
 * no trips for [TripMovers] to follow, just after loading or on Low graphics.
 * They go slower the busier the road. They keep to the right, and fill both
 * lanes of a one-way road. [most] is how many there can be in a lane on one
 * tile. At the level [crossings] a train is on, the road is clear and
 * traffic waits either side, and at lights traffic fades into a queue on
 * amber and red with that way across clear. A road shut for works has
 * nothing on it. Drawn at [alpha] as they fade out for the trips. Each row
 * and column keeps its own place in [room], moved on at its speed while
 * it's on screen, so a change of speed doesn't jump it.
 */
internal fun DrawScope.drawVehicles(map: CityMap, camera: Camera, year: Int, time: Double, most: Int, crossings: Tiles, room: LooperRoom, behind: (Float, Float) -> Boolean = { _, _ -> false }, night: NightLights? = null, alpha: Float = 1f) {
    val t = camera.tilePx
    val dt = room.step(time, map.width + map.height, map.size)
    if (most == 0 || t < MIN_TILE_PX || alpha <= 0f) return
    val topLeft = camera.screenToTile(Offset.Zero, size)
    val bottomRight = camera.screenToTile(Offset(size.width, size.height), size)
    val x0 = floor(topLeft.x).toInt().coerceAtLeast(0)
    val y0 = floor(topLeft.y).toInt().coerceAtLeast(0)
    val x1 = ceil(bottomRight.x).toInt().coerceAtMost(map.width - 1)
    val y1 = ceil(bottomRight.y).toInt().coerceAtMost(map.height - 1)
    val cars = carShare(year)
    fun load(i: Int) = map.congestion[i].toInt() and 0xff
    fun looper(cx: Float, cy: Float, angle: Float, car: Boolean, seed: Int, shown: Float = alpha) {
        val at = camera.tileToScreen(cx, cy, size)
        vehicle(at, t, angle, car, seed, shown)
        night?.vehicle(cx, cy, at, t, angle, t * 0.28f, t * 0.13f, car, shown)
    }
    fun road(x: Int, y: Int) = map.inside(x, y) && map.road[map.index(x, y)].toInt() != 0
    // Whether traffic passes between x, y and its neighbour toward [h] one way or the other: not across the middle of a boulevard.
    fun linked(x: Int, y: Int, h: Int): Boolean {
        val nx = x + Heading.DX[h]
        val ny = y + Heading.DY[h]
        if (!road(nx, ny)) return false
        val a = map.index(x, y)
        val b = map.index(nx, ny)
        return map.drivable(a, b, h) || map.drivable(b, a, Heading.opposite(h))
    }
    // How far lights at crossing [i] have gone over to holding traffic going north or south if [vertical], else east or west.
    fun held(i: Int, vertical: Boolean) = if (map.control[i] == Junction.LIGHTS) signalHold(i, vertical, time, QUEUE_FADE) else 0f
    // Each row's and column's speed and how busy it is, worked out once a frame, NaN until then, and where its cars are.
    val speeds = room.speeds
    val busys = room.busys
    val phases = room.phases
    val bends = room.bends
    val point = room.point
    val ways = room.ways
    val exits = room.exits
    for (y in y0..y1) for (x in x0..x1) {
        val i = map.index(x, y)
        // Nothing on a road that's dug up.
        if (map.road[i].toInt() == 0 || i in crossings || map.closed(i)) continue
        val across = linked(x, y, Heading.WEST.toInt()) || linked(x, y, Heading.EAST.toInt())
        val down = linked(x, y, Heading.NORTH.toInt()) || linked(x, y, Heading.SOUTH.toInt())
        val heading = map.roadHeading[i].toInt()
        // One direction of travel's lanes across tile x, y, for the stretch of tile from [lo] to [hi] along it.
        // Each lane's cars are spaced down the whole row or column and move along it together, so a car carries
        // on from tile to tile and through junctions; how busy a tile is decides which of them show on it.
        fun stream(across: Boolean, way: Int, busy: Int, lo: Float, hi: Float, queue: Boolean, stem: Int = -1, shown: Float = 1f) {
            val gap = 1f / most
            for (lane in 0..1) {
                val dir = when {
                    way != 0 -> way
                    across -> if (lane == 0) Heading.EAST.toInt() else Heading.WEST.toInt()
                    else -> if (lane == 0) Heading.NORTH.toInt() else Heading.SOUTH.toInt()
                }
                // The right-hand lane for each way, both lanes on a one-way road.
                val side = if (way != 0) (if (lane == 0) NEAR else FAR) else if (dir == Heading.EAST.toInt() || dir == Heading.NORTH.toInt()) NEAR else FAR
                val forward = dir == Heading.EAST.toInt() || dir == Heading.SOUTH.toInt()
                // Waiting at a crossing just ahead: queued up to it, faded in as the lights change and out as they go green.
                val ax = x + Heading.DX[dir]
                val ay = y + Heading.DY[dir]
                val queued = when {
                    !queue || !map.inside(ax, ay) -> 0f
                    crossings.isNotEmpty() && map.index(ax, ay) in crossings -> 1f
                    else -> held(map.index(ax, ay), !across)
                }
                if (queued > 0f) {
                    for (k in 0 until min(most, 1 + busy / 96)) {
                        val seed = x * 7919 + y * 104729 + lane * 31 + k * 977
                        val u = if (forward) 0.8f - k * 0.3f else 0.2f + k * 0.3f
                        val cx = if (across) x + u else x + side
                        val cy = if (across) y + side else y + u
                        if (!behind(cx, cy)) looper(cx, cy, DEGREES[dir], unit(seed * 5) < cars, seed, alpha * queued)
                    }
                    if (queued >= 1f) continue
                }
                val streamed = alpha * shown * (1f - queued)
                val line = if (across) y * 2 + lane else LINES + x * 2 + lane
                val key = if (across) y else map.height + x
                if (speeds[key].isNaN()) {
                    lineSpeed(map, across, if (across) y else x, room)
                    speeds[key] = room.speed
                    busys[key] = room.busy
                    phases[key] = (phases[key] + dt * room.speed).mod(WRAP.toDouble())
                }
                // Who shows goes by how busy the whole row or column is, so nobody comes and goes at a tile's edge.
                val want = min(most.toFloat(), (busys[key] + 16) / 96f)
                // Where the lane's cars are now, from the row's own place, wrapped so it stays exact however long the game runs.
                val shift = ((if (forward) phases[key] else -phases[key]) + unit(line * 7) * gap).mod(gap * WRAP.toDouble()).toFloat()
                val start = (if (across) x else y) + lo
                val end = (if (across) x else y) + hi
                var j = ceil((start - shift) / gap).toInt()
                while (true) {
                    val pos = j * gap + shift
                    if (pos >= end) break
                    // Which car this is, the same all along the lane.
                    val seed = line * 104729 + j.mod(WRAP) * 977
                    j++
                    if (unit(seed) * most > want) continue
                    if (stem >= 0) {
                        // The end of a side street at a junction: in round the corner onto the cross road, or out
                        // of it round the corner, left or right, to the right of the way it's going.
                        val into = (pos - (if (across) x else y)).let { if (forward) it else 1f - it }
                        val inbound = map.index(x - Heading.DX[dir], y - Heading.DY[dir]) == stem
                        var exitCount = 0
                        for (h in 0 until 4) {
                            if (!linked(x, y, h + 1)) continue
                            val e = map.index(x + Heading.DX[h + 1], y + Heading.DY[h + 1])
                            if (e != stem && turnable(map, i, e, inbound)) exits[exitCount++] = e
                        }
                        if (exitCount == 0) continue
                        val other = exits[(unit(seed * 11) * exitCount).toInt().coerceAtMost(exitCount - 1)]
                        val offset = (side - 0.5f) * (if (dir == Heading.EAST.toInt() || dir == Heading.NORTH.toInt()) 1f else -1f)
                        if (inbound) pointThroughInto(stem, i, other, into, map.width, offset, point) else pointThroughInto(other, i, stem, into, map.width, offset, point)
                        val cx = point[0]
                        val cy = point[1]
                        if (!behind(cx, cy)) looper(cx, cy, point[2], unit(seed * 5) < cars, seed, streamed)
                        continue
                    }
                    val cx = if (across) pos else x + side
                    val cy = if (across) y + side else pos
                    if (!behind(cx, cy)) looper(cx, cy, DEGREES[dir], unit(seed * 5) < cars, seed, streamed)
                }
            }
        }
        fun busyAt(x: Int, y: Int) = if (road(x, y)) load(map.index(x, y)) else 0
        if (across && down) {
            var wayCount = 0
            for (h in 0 until 4) if (linked(x, y, h + 1)) {
                if (wayCount < 2) ways[wayCount] = h
                wayCount++
            }
            if (wayCount == 2 && heading == 0) {
                // Round a bend of a two-way road, each lane in from one side and out the other.
                val a = map.index(x + Heading.DX[ways[0] + 1], y + Heading.DY[ways[0] + 1])
                val b = map.index(x + Heading.DX[ways[1] + 1], y + Heading.DY[ways[1] + 1])
                // As busy as the busier road either side, so what comes up to the bend is seen going round it.
                val busy = maxOf(load(i), load(a), load(b))
                if (busy == 0) continue
                val slots = min(most, 1 + busy / 96)
                val speed = BASE_SPEED * (1f - min(0.75f, busy / 340f))
                // The bend's own place, moved on at its speed, so a change of speed doesn't jump it.
                bends[i] = (bends[i] + dt * speed).mod(1f)
                for (lane in 0..1) for (k in 0 until slots) {
                    val seed = x * 7919 + y * 104729 + lane * 31 + k * 977
                    if (k == 0 && unit(seed) * 128f > busy + 16) continue
                    val along = (bends[i] + (k + unit(seed * 3) * 0.5f) / slots).mod(1f)
                    if (lane == 0) pointThroughInto(a, i, b, along, map.width, LANE, point) else pointThroughInto(b, i, a, along, map.width, LANE, point)
                    val cx = point[0]
                    val cy = point[1]
                    if (!behind(cx, cy)) looper(cx, cy, point[2], unit(seed * 5) < cars, seed)
                }
                continue
            }
            if (wayCount == 2) {
                // Round a bend of a one-way road or a boulevard's carriageway, both lanes in from the road behind and out to the one ahead.
                val a = map.index(x + Heading.DX[ways[0] + 1], y + Heading.DY[ways[0] + 1])
                val b = map.index(x + Heading.DX[ways[1] + 1], y + Heading.DY[ways[1] + 1])
                val aFirst = map.drivable(a, i, Heading.opposite(ways[0] + 1))
                val from = if (aFirst) a else b
                val to = if (aFirst) b else a
                val busy = maxOf(load(i), load(a), load(b))
                if (busy == 0) continue
                val slots = min(most, 1 + busy / 96)
                val speed = BASE_SPEED * (1f - min(0.75f, busy / 340f))
                // The bend's own place, moved on at its speed, so a change of speed doesn't jump it.
                bends[i] = (bends[i] + dt * speed).mod(1f)
                for (lane in 0..1) for (k in 0 until slots) {
                    val seed = x * 7919 + y * 104729 + lane * 31 + k * 977
                    if (k == 0 && unit(seed) * 128f > busy + 16) continue
                    val along = (bends[i] + (k + unit(seed * 3) * 0.5f) / slots).mod(1f)
                    pointThroughInto(from, i, to, along, map.width, if (lane == 0) LANE else -LANE, point)
                    val cx = point[0]
                    val cy = point[1]
                    if (!behind(cx, cy)) looper(cx, cy, point[2], unit(seed * 5) < cars, seed)
                }
                continue
            }
            // A junction: each road's streams carry on across it, as busy as the road either side, so the cars
            // seen coming up to it go on through. A side street that stops here turns its cars onto the cross road.
            // None straight over a roundabout's island, nor at a stop sign, where they'd go on across with no turns taken.
            if (map.control[i] == Junction.ROUNDABOUT || map.control[i] == Junction.STOP) continue
            for (axis in 0..1) {
                val row = axis == 0
                // Those going across fade as the lights hold them.
                val going = 1f - held(i, vertical = !row)
                if (going <= 0f) continue
                val before = if (row) linked(x, y, Heading.WEST.toInt()) else linked(x, y, Heading.NORTH.toInt())
                val after = if (row) linked(x, y, Heading.EAST.toInt()) else linked(x, y, Heading.SOUTH.toInt())
                val busy = if (row) max(busyAt(x - 1, y), busyAt(x + 1, y)) else max(busyAt(x, y - 1), busyAt(x, y + 1))
                if (busy == 0) continue
                val from = if (row) (if (before) x - 1 else x + 1) else x
                val fromY = if (row) y else (if (before) y - 1 else y + 1)
                // One-way only if the road beside runs one way along this axis.
                val way = map.roadHeading[map.index(from, fromY)].toInt()
                val along = if (row) way == Heading.EAST.toInt() || way == Heading.WEST.toInt() else way == Heading.NORTH.toInt() || way == Heading.SOUTH.toInt()
                val ends = before != after
                stream(row, if (along) way else 0, busy, 0f, 1f, queue = false, stem = if (ends) map.index(from, fromY) else -1, shown = going)
            }
            continue
        }
        // Along straight runs.
        val busy = load(i)
        if (busy == 0 || !across && !down) continue
        stream(across, heading, busy, 0f, 1f, queue = true)
    }
}

/**
 * Whether a car can turn at junction [here] onto the road at [other], or in
 * from it when [inbound] is false: not against the way a one-way road runs.
 */
private fun turnable(map: CityMap, here: Int, other: Int, inbound: Boolean): Boolean {
    val h = map.roadHeading[other].toInt()
    if (h == 0) return true
    val dx = other % map.width - here % map.width
    val dy = other / map.width - here / map.width
    val sx = if (inbound) dx else -dx
    val sy = if (inbound) dy else -dy
    return Heading.DX[h] == sx && Heading.DY[h] == sy
}

/**
 * How fast traffic goes along a whole row or column of road, slower the
 * busier it is, in tiles a second, into [room]'s speed; and how busy its
 * roads with any traffic are on average, into its busy.
 */
private fun lineSpeed(map: CityMap, across: Boolean, at: Int, room: LooperRoom) {
    var sum = 0
    var count = 0
    var loaded = 0
    val n = if (across) map.width else map.height
    for (k in 0 until n) {
        val i = if (across) map.index(k, at) else map.index(at, k)
        if (map.road[i].toInt() == 0) continue
        val load = map.congestion[i].toInt() and 0xff
        sum += load
        count++
        if (load > 0) loaded++
    }
    val busy = if (count == 0) 0f else sum / count.toFloat()
    room.speed = BASE_SPEED * (1f - min(0.75f, busy / 340f))
    room.busy = if (loaded == 0) 0f else sum / loaded.toFloat()
}

/**
 * Each line's trams, buses or trolleybuses as [fleet] has them, going round
 * the line out and back: trams down the middle of their track, buses keeping
 * to the right. The fuller the line, the more riders show in the windows.
 */
internal fun DrawScope.drawTransit(map: CityMap, camera: Camera, fleet: TransitFleet, behind: (Float, Float) -> Boolean = { _, _ -> false }, night: NightLights? = null) {
    val t = camera.tilePx
    if (!transitShown(camera)) return
    val topLeft = camera.screenToTile(Offset.Zero, size)
    val bottomRight = camera.screenToTile(Offset(size.width, size.height), size)
    val spot = fleet.spot
    for (r in fleet.runs.indices) {
        val run = fleet.runs[r]
        val line = (run.route as TransitFleet.Line).state
        val route = run.tiles
        val n = route.size
        if (n < 2) continue
        val tram = line.mode == Mode.TRAM
        val seats = if (tram) TRAM_SEATS else BUS_SEATS
        val seated = min(seats, ceil(seats * line.full / 100f).toInt())
        for (v in 0 until run.count) {
            if (!run.shown(v)) continue
            val alpha = run.alpha[v]
            val pos = run.pos[v]
            val i = floor(pos + 0.5f).toInt()
            val u = pos + 0.5f - i
            val prev = route[(i - 1).mod(n)]
            val here = route[i.mod(n)]
            val next = route[(i + 1).mod(n)]
            // Buses round a roundabout's island; trams keep to their track through the middle.
            if (!tram && map.control[here] == Junction.ROUNDABOUT && map.road[here].toInt() != 0 && beside(map, prev, here) && beside(map, here, next)) pointRoundInto(prev, here, next, u, map.width, KERB, spot)
            else pointThroughInto(prev, here, next, u, map.width, if (tram) 0f else KERB, spot)
            val cx = spot[0]
            val cy = spot[1]
            val heading = spot[2]
            if (cx < topLeft.x - 1 || cx > bottomRight.x + 1 || cy < topLeft.y - 1 || cy > bottomRight.y + 1) continue
            if (behind(cx, cy)) continue
            val at = camera.tileToScreen(cx, cy, size)
            when (line.mode) {
                Mode.TRAM -> car(at, t, heading, 0.7f, 0.24f, TRAM_BODY, TRAM_ENDS, alpha)
                Mode.TROLLEY -> {
                    car(at, t, heading, 0.45f, 0.17f, TROLLEY_BODY, GLASS, alpha)
                    // Its two poles back and up to the wire.
                    rotate(heading, at) {
                        val back = Offset(at.x - t * 0.15f, at.y)
                        drawLine(POLE, back, Offset(back.x - t * 0.2f, back.y - t * 0.05f), max(1f, t * 0.03f), alpha = alpha)
                    }
                }
                else -> car(at, t, heading, 0.45f, 0.17f, BUS_BODY, GLASS, alpha)
            }
            if (seated > 0 && t >= RIDERS_TILE_PX) riders(at, t, heading, if (tram) 0.7f else 0.45f, seats, seated, alpha)
            night?.vehicle(cx, cy, at, t, heading, t * (if (tram) 0.7f else 0.45f), t * (if (tram) 0.24f else 0.17f), motor = true, alpha = alpha)
            if (tram && night != null && alpha >= 0.5f && night.shows(cx, cy) && t >= NightLights.MIN_TILE_PX) night.windows(at, t, t * 0.7f, t * 0.24f, NightLights.CABIN)
        }
    }
}

/** Whether trams and buses are drawn at [camera]'s zoom. */
internal fun transitShown(camera: Camera) = camera.tilePx >= MIN_TILE_PX

/**
 * Room for [drawVehicles], kept between frames: each row's and column's
 * speed and how busy it is, worked out once a frame, and its place along
 * itself in tiles; each bend's place round it; a point and a tile's ways and exits.
 */
internal class LooperRoom {
    var speeds = FloatArray(0)
        private set
    var busys = FloatArray(0)
        private set
    var phases = DoubleArray(0)
        private set
    var bends = FloatArray(0)
        private set
    var speed = 0f
    var busy = 0f
    private var last = Double.NaN
    val point = FloatArray(3)
    val ways = IntArray(2)
    val exits = IntArray(4)

    /** Starts a frame at [time] for [lines] rows and columns and [tiles] tiles, the speeds all NaN; the seconds since the last, a little at most. */
    fun step(time: Double, lines: Int, tiles: Int): Float {
        if (speeds.size != lines) {
            speeds = FloatArray(lines)
            busys = FloatArray(lines)
            phases = DoubleArray(lines)
        }
        if (bends.size != tiles) bends = FloatArray(tiles)
        speeds.fill(Float.NaN)
        val dt = if (last.isNaN()) 0f else (time - last).toFloat().coerceIn(0f, MAX_LOOP_STEP)
        last = time
        return dt
    }
}

/**
 * The trams, buses and trolleybuses on each line, kept between frames and
 * moved on round the line's timetable: how long each tile takes to cross,
 * slower in traffic where there's no lane kept for them, and a pause at each
 * stop, eased into and out of. Buses and trolleybuses also stop at the line
 * of each crossing with stop signs, and make the time up between, so the
 * round takes as long as without them. Each also stops at lights and for a
 * train at a level crossing, and queues behind the traffic ahead of it in
 * its lane, trams only where they share the street; the time held falls
 * behind the timetable as [Run.late], and it goes a little quicker until
 * it's caught up, so the round still takes as long as the sim has it. A line
 * that runs fewer, or stops running, has those over finish their run at its
 * start; one whose route changes carries each over to the same tile. Used on
 * the screen's thread only.
 */
internal class TransitFleet : Fleet<TransitFleet.Line>() {
    /** A line and its id, which stays the same when it changes. */
    class Line(val id: Int, val state: LineState)

    private var map: CityMap? = null
    private var linesSeen: Map<Int, LineState>? = null
    private var lines: List<Line> = emptyList()
    private var moving = FloatArray(0)
    private var pause = FloatArray(0)
    private var hold = FloatArray(0)
    private var starts = FloatArray(0)
    /** The run and route the timetable above is for, this frame. */
    private var tableFor: Run? = null
    private var tableTiles: IntArray? = null
    val spot = FloatArray(3)
    /** The traffic to queue behind and the crossings a train's on, this update, and the travel clock. */
    private var lanes: TripMovers? = null
    private var stopped: Tiles? = null
    private var time = 0.0
    /** Each one in a lane with the traffic after the last update, for the traffic and each other to queue behind. */
    val users = RoadUsers()
    /** What [placeAt] found: the route tile it's on, and whether it's standing at a stop or a stop sign. */
    private var placedTile = 0
    private var placedStanding = false
    /** What [roomAhead] found: the speed of the one ahead, and whether traffic held it rather than lights. */
    private var aheadV = 0f
    private var byTraffic = false

    /**
     * Brings the vehicles up to [states] on [map] and moves them on to [time],
     * fading by [real] seconds, queueing behind the traffic of [lanes] and
     * waiting short of the [stopped] tiles.
     */
    fun update(map: CityMap, states: Map<Int, LineState>, time: Double, real: Double, lanes: TripMovers? = null, stopped: Tiles? = null) {
        this.map = map
        this.lanes = lanes
        this.stopped = stopped
        this.time = time
        tableFor = null
        if (states !== linesSeen) {
            linesSeen = states
            lines = states.entries.map { Line(it.key, it.value) }
        }
        update(lines, Int.MAX_VALUE, time, real)
        noteUsers(map)
    }

    override fun tiles(route: Line) = route.state.route
    override fun wanted(route: Line, most: Int) = if (!route.state.running || route.state.route.size < 2) 0 else max(0, route.state.vehicles)
    override fun same(run: Run, route: Line) = (run.route as Line).id == route.id
    override val byPlace: Boolean get() = false
    override fun entry(run: Run): Double = 0.0
    override fun exit(run: Run): Double = 0.0
    override fun start(run: Run, n: Int, count: Int, time: Double): Double = (time / period(run) + n.toDouble() / count).mod(1.0)

    override fun period(run: Run): Double {
        table(run)
        return starts[run.tiles.size].toDouble()
    }

    /** Behind its phase by as long as it's late. */
    override fun drawnPhase(run: Run, i: Int): Double = run.phase[i] - run.late[i] / period(run)

    override fun carry(run: Run, i: Int, old: IntArray, oldPeriod: Double, phase: Double): Double {
        // Put on the timetable where it is, so it's on time from there.
        run.late[i] = 0f
        if (old.size < 2 || run.tiles.size < 2) return Double.NaN
        val near = floor(run.pos[i] + 0.5f).toInt().mod(old.size)
        val j = nearestOn(run.tiles, old[near], near.toFloat(), old.size)
        if (j < 0) return Double.NaN
        // As far across the same tile, by the time it takes to cross it.
        val across = (run.pos[i] + 0.5f - floor(run.pos[i] + 0.5f))
        val period = period(run)
        val at = starts[j] + across * moving[j] + (if (across >= 0.5f) pause[j] else 0f)
        return at / period
    }

    /** Works out [run]'s timetable, unless it's the one worked out last this frame. */
    private fun table(run: Run) {
        if (tableFor === run && tableTiles === run.tiles) return
        tableFor = run
        tableTiles = run.tiles
        val map = map ?: return
        val route = run.tiles
        val n = route.size
        if (starts.size < n + 1) {
            moving = FloatArray(n)
            pause = FloatArray(n)
            hold = FloatArray(n)
            starts = FloatArray(n + 1)
        }
        if (n < 2) {
            starts[n] = 1f
            return
        }
        val tram = (run.route as Line).state.mode == Mode.TRAM
        val speed = if (tram) TRAM_TILES else BUS_TILES
        val stopBit = if (tram) Stop.TRAM else Stop.BUS
        var moves = 0f
        var holds = 0f
        for (j in 0 until n) {
            val i = route[j]
            val busy = map.congestion[i].toInt() and 0xff
            val jammed = map.road[i].toInt() != 0 && map.lane[i].toInt() == 0
            moving[j] = 1f / speed / (if (jammed) 1f - min(0.75f, busy / 340f) else 1f)
            pause[j] = if (map.stop[i].toInt() and stopBit != 0) STOP_SECONDS else 0f
            val next = route[(j + 1) % n]
            hold[j] = if (!tram && map.control[next] == Junction.STOP && map.road[next].toInt() != 0 && map.road[i].toInt() != 0 && beside(map, i, next)) SIGN_SECONDS else 0f
            moves += moving[j]
            holds += hold[j]
        }
        // The holds taken out of the time moving, shortened if there'd be too little left.
        val most = moves * CATCH_UP
        val holdShare = if (holds > most) most / holds else 1f
        val moveShare = if (moves > 0f) 1f - holds * holdShare / moves else 1f
        starts[0] = 0f
        for (j in 0 until n) {
            moving[j] *= moveShare
            hold[j] *= holdShare
            starts[j + 1] = starts[j] + moving[j] + pause[j] + hold[j]
        }
    }

    /** Where on a route of [n] tiles one [at] seconds into the timetable is, in tiles, with [placedTile] and [placedStanding] set. */
    private fun placeAt(at: Float, n: Int): Float {
        var j = 0
        while (j < n - 1 && starts[j + 1] <= at) j++
        placedTile = j
        val into = at - starts[j]
        // On to the stop sign's line, its front just short of the crossing, braking to any hold there and pulling away.
        val sign = 1f - BUS_HALF - SIGN_SHORT
        val signEase = if (hold[j] > 0f) {
            min(min(STOP_EASE, 0.25f * hold[j] / moving[j]), if (pause[j] > 0f) sign - 0.5f - stopEase(moving[j], pause[j]) else 1f).coerceAtLeast(0f)
        } else {
            0f
        }
        val signFrom = pause[j] + (sign - signEase) * moving[j]
        val tt = into - signFrom
        if (hold[j] > 0f && tt >= 0f) {
            val atSign = tt >= 2 * signEase * moving[j] && tt < hold[j]
            val across = if (atSign) sign else sign - signEase + easedAcross(tt, moving[j], signEase, hold[j], signEase)
            placedStanding = atSign
            return j - 0.5f + across.coerceAtMost(1f)
        }
        val across = acrossStop(into, moving[j], pause[j])
        placedStanding = pause[j] > 0f && across == 0.5f
        return j - 0.5f + across
    }

    /**
     * Moves each of [run]'s vehicles on along its route, as [Run.pos] and
     * [Run.standing] have it: on the timetable as far behind as it's late,
     * braking for lights and the traffic ahead, and going through the
     * timetable a little quicker while it's late.
     */
    override fun placed(run: Run) {
        val n = run.tiles.size
        if (n < 2) return
        table(run)
        val map = map ?: return
        val period = starts[n]
        val dt = stepped.toFloat()
        val tram = (run.route as Line).state.mode == Mode.TRAM
        val half = if (tram) TRAM_HALF else BUS_HALF
        for (k in 0 until run.count) {
            if (!run.shown(k)) continue
            val base = (run.phase[k] * period).toFloat()
            // Where it was: the timetable this frame, less what it'd be late if it stood still. The timetable stands still for one fading out.
            val step = min(dt, ((run.phase[k] - run.placedPhase[k]).mod(1.0) * period).toFloat())
            run.placedPhase[k] = run.phase[k]
            val behind = run.late[k] + step
            val from = (base - behind).mod(period)
            val p0 = placeAt(from, n)
            if (dt <= 0f) {
                run.pos[k] = p0
                run.standing[k] = placedStanding || run.vel[k] < STILL_TILES
                continue
            }
            val speed = 1f / moving[placedTile]
            val room = roomAhead(run, k, p0, half, tram, map)
            // Up to a little quicker while it's late, eased, and no quicker than it can stop in the room it has.
            val want = 1f + min(LATE_MOST, run.late[k] * LATE_GAIN)
            val ease = TRANSIT_ACCEL / speed * dt
            var r = run.rate[k]
            r = if (r < want) min(want, r + ease) else max(want, r - ease)
            if (room < Float.MAX_VALUE / 2) r = min(r, stopIn(room + aheadV * aheadV / (2 * TRANSIT_DECEL), dt) / speed)
            r = r.coerceIn(0f, behind / dt)
            var p1 = placeAt((from + r * dt).mod(period), n)
            var gone = forward(p1 - p0, n)
            if (gone > max(0f, room) + ROOM_SLACK) {
                // Quicker here than the speed it braked by, onto a faster tile say: cut back to the room it has.
                r *= max(0f, room) / gone
                p1 = placeAt((from + r * dt).mod(period), n)
                gone = forward(p1 - p0, n)
                if (gone > max(0f, room) + ROOM_SLACK) {
                    r = 0f
                    p1 = p0
                    gone = 0f
                }
            }
            run.late[k] = max(0f, behind - r * dt)
            run.rate[k] = r
            run.vel[k] = gone / dt
            run.pos[k] = p1
            run.standing[k] = placedStanding || run.vel[k] < STILL_TILES
            run.lead[k] = room.coerceIn(0f, TRANSIT_LEAD)
            // Held by traffic too long, in a ring of queues say: it goes on through it for a while, so nothing locks up for good.
            val h = run.held[k]
            run.held[k] = when {
                h < 0f -> min(0f, h + dt)
                byTraffic && run.vel[k] < STILL_TILES -> if (h + dt > HELD_MOST) -THROUGH else h + dt
                else -> 0f
            }
        }
    }

    /**
     * How far vehicle [k] of [run], [half] tiles half-length and at [p] along
     * its route, can go before it must stand: at the line of the crossing
     * ahead if lights or a train hold it, or behind the one ahead in its lane
     * where it shares the street. [aheadV] and [byTraffic] say what it found.
     */
    private fun roomAhead(run: Run, k: Int, p: Float, half: Float, tram: Boolean, map: CityMap): Float {
        aheadV = 0f
        byTraffic = false
        var best = Float.MAX_VALUE
        val route = run.tiles
        val n = route.size
        val w = map.width
        val j = floor(p + 0.5f).toInt()
        for (step in 1..2) {
            val at = j + step
            val gap = at - 0.5f - half - SIGN_SHORT - p
            if (gap < -LINE_PAST) continue
            if (gap > LOOK_LIGHTS) break
            val here = route[(at - 1).mod(n)]
            val next = route[at.mod(n)]
            if (!besideOn(here, next, w)) continue
            if (heldAt(map, here, next, gap, run.vel[k])) {
                best = max(0f, gap)
                break
            }
        }
        val i = j.mod(n)
        val here = route[i]
        if (!shares(map, here, tram)) return best
        val u = p + 0.5f - j
        val prev = route[(i - 1).mod(n)]
        val next = route[(i + 1).mod(n)]
        val key = routeKey(prev, here, next, 0f, w)
        if (key < 0) return best
        val exit = routeKey(prev, here, next, 1f, w)
        val nextKey = if (besideOn(here, next, w) && shares(map, next, tram)) routeKey(here, next, route[(i + 2).mod(n)], 0f, w) else -1
        val chain = if (u >= 0.5f) exit else key
        val lanes = lanes
        if (run.held[k] < 0f) {
            // Going on through: the cars ahead pull over for it.
            lanes?.yieldTo(chain, exit, u, YIELD_REACH, nextKey, time)
            return best
        }
        val owner = owner(run, k)
        var r = users.room(chain, exit, u, half, nextKey, owner)
        var v = users.roomV
        if (lanes != null) {
            val q = lanes.laneRoom(chain, exit, u, half, nextKey, owner)
            if (q < r) {
                r = q
                v = lanes.roomV
            }
        }
        if (r < best) {
            best = r
            aheadV = v
            byTraffic = true
        }
        return best
    }

    /** Whether one coming from [here] has to wait at the line of [next], [gap] tiles on at [v] tiles a second: a train on it, or the lights. */
    private fun heldAt(map: CityMap, here: Int, next: Int, gap: Float, v: Float): Boolean {
        if (stopped?.contains(next) == true) return true
        if (map.control[next] != Junction.LIGHTS || map.road[next].toInt() == 0) return false
        return when (signal(next, here % map.width == next % map.width, time)) {
            // Green, once those across have cleared the crossing.
            LIGHT_GREEN -> lanes?.crossBusy(next, wayTo(here, next)) == true
            // Amber: on through if it's too close to stop.
            LIGHT_AMBER -> gap >= v * v / (2 * TRANSIT_DECEL)
            else -> true
        }
    }

    /** Notes where each is in the lanes, for [users]. */
    private fun noteUsers(map: CityMap) {
        users.clear()
        val w = map.width
        for (r in runs.indices) {
            val run = runs[r]
            val route = run.tiles
            val n = route.size
            if (n < 2) continue
            val tram = (run.route as Line).state.mode == Mode.TRAM
            val half = if (tram) TRAM_HALF else BUS_HALF
            for (k in 0 until run.count) {
                if (!run.shown(k)) continue
                val p = run.pos[k]
                val j = floor(p + 0.5f).toInt()
                val i = j.mod(n)
                val here = route[i]
                if (!shares(map, here, tram)) continue
                val u = p + 0.5f - j
                val key = routeKey(route[(i - 1).mod(n)], here, route[(i + 1).mod(n)], u, w)
                if (key >= 0) users.add(key, u, half, run.vel[k], owner(run, k))
            }
        }
    }

    /** A number of vehicle [k] of [run]'s own, among all trams, buses and service vehicles. */
    private fun owner(run: Run, k: Int) = run.seed * OWNERS + k
}

/** Whether a tram, or a bus if not [tram], on [tile] is in a lane with the traffic: on a road, and for a tram one with no lane kept for it. */
private fun shares(map: CityMap, tile: Int, tram: Boolean) = map.road[tile].toInt() != 0 && (!tram || map.lane[tile].toInt() == 0)

/** [d] tiles along a route [n] tiles round, forward. */
private fun forward(d: Float, n: Int) = if (d < -n / 2f) d + n else max(0f, d)

/** How fast a tram or bus can go this [dt] and still stop within [room] tiles. */
private fun stopIn(room: Float, dt: Float): Float {
    if (room <= 0f) return 0f
    return TRANSIT_DECEL * (sqrt(dt * dt + 2 * room / TRANSIT_DECEL) - dt)
}

/**
 * How far across a tile, 0 to 1, a tram or bus is [t] seconds onto it, when
 * crossing it takes [moving] seconds and it stops [pause] seconds in the
 * middle: at its speed, braking to a stand at the middle and pulling away
 * again, the time for that taken out of the pause.
 */
internal fun acrossStop(t: Float, moving: Float, pause: Float): Float {
    if (pause <= 0f || moving <= 0f) return (t / moving).coerceIn(0f, 1f)
    return easedAcross(t, moving, 0.5f, pause, stopEase(moving, pause)).coerceAtMost(1f)
}

/** Tiles each side of a stop of [pause] seconds that a tram or bus taking [moving] seconds a tile brakes and pulls away over: half the pause at least is left standing. */
private fun stopEase(moving: Float, pause: Float) = min(STOP_EASE, 0.25f * pause / moving)

/**
 * How far a tram or bus has gone in tiles [t] seconds on, at a tile every
 * [moving] seconds, stopping [wait] seconds at [at] tiles: braking over the
 * [ease] tiles before it and pulling away over those after, which takes twice
 * as long as at speed, the time for that taken out of the wait.
 */
internal fun easedAcross(t: Float, moving: Float, at: Float, wait: Float, ease: Float): Float {
    val v = 1f / moving
    if (wait <= 0f) return t * v
    val cruise = (at - ease) * moving
    val brake = 2 * ease * moving
    val stand = wait - brake
    return when {
        t < cruise -> t * v
        t < cruise + brake -> (t - cruise).let { at - ease + v * it - v / brake * it * it / 2 }
        t < cruise + brake + stand -> at
        t < cruise + 2 * brake + stand -> (t - cruise - brake - stand).let { at + v / brake * it * it / 2 }
        else -> at + ease + (t - cruise - 2 * brake - stand) * v
    }
}

/**
 * Calls [mark] for each crossing a tram, bus or trolleybus in [fleet] is on,
 * or about to come onto while moving and not held short of it, so road
 * traffic can wait for it to pass: the crossing, the way it came onto it, or
 * -1 if that's not known, and whether it's on it. Not interchanges, where the roads don't meet.
 */
internal inline fun markTransit(map: CityMap, fleet: TransitFleet, mark: (Int, Int, Boolean) -> Unit) {
    for (r in fleet.runs.indices) {
        val run = fleet.runs[r]
        val route = run.tiles
        val n = route.size
        if (n < 2) continue
        val half = if ((run.route as TransitFleet.Line).state.mode == Mode.TRAM) TRAM_HALF else BUS_HALF
        for (v in 0 until run.count) {
            if (!run.shown(v)) continue
            val pos = run.pos[v]
            val back = floor(pos - half + 0.5f).toInt()
            val body = floor(pos + half + 0.5f).toInt()
            val front = floor(pos + half + (if (run.standing[v]) 0f else run.lead[v]) + 0.5f).toInt()
            for (j in back..front) {
                val i = route[j.mod(n)]
                val control = map.control[i]
                if (control == Junction.NONE || control == Junction.INTERCHANGE || map.road[i].toInt() == 0) continue
                val prev = route[(j - 1).mod(n)]
                mark(i, if (besideOn(prev, i, map.width)) wayTo(prev, i) else -1, j <= body)
            }
        }
    }
}

/** Whether tiles [a] and [b] are side by side. */
private fun beside(map: CityMap, a: Int, b: Int) = abs(a % map.width - b % map.width) + abs(a / map.width - b / map.width) == 1

/** [count] of [seats] riders as heads in a row down the middle of a tram or bus [length] tiles long. */
private fun DrawScope.riders(at: Offset, t: Float, heading: Float, length: Float, seats: Int, count: Int, alpha: Float) {
    val inside = t * length * 0.72f
    val r = max(1f, t * 0.03f)
    rotate(heading, at) {
        for (k in 0 until count) {
            val x = at.x - inside / 2 + inside * (k + 0.5f) / seats
            drawCircle(RIDER, r, Offset(x, at.y), alpha)
        }
    }
}

/** A tram, bus or trolleybus centred on [at], [heading] degrees clockwise from east, its ends picked out. */
private fun DrawScope.car(at: Offset, t: Float, heading: Float, length: Float, width: Float, body: Color, ends: Color, alpha: Float) {
    val l = t * length
    val w = t * width
    rotate(heading, at) {
        val topLeft = Offset(at.x - l / 2, at.y - w / 2)
        drawRect(body, topLeft, Size(l, w), alpha)
        val end = Size(l * 0.12f, w)
        drawRect(ends, topLeft, end, alpha)
        drawRect(ends, Offset(topLeft.x + l - end.width, topLeft.y), end, alpha)
    }
}

/** The share of road traffic that's cars in [year]: they start to show up after 1905 and are most of it by the 1940s. */
internal fun carShare(year: Int) = ((year - 1905) / 40f).coerceIn(0f, 0.9f)

/**
 * A cart or car, or a [truck], picked by [seed] for [year], centred on [at],
 * [heading] degrees clockwise from east.
 */
internal fun DrawScope.roadVehicle(at: Offset, t: Float, heading: Float, year: Int, seed: Int, truck: Boolean, alpha: Float = 1f) {
    val motor = unit(seed * 5) < carShare(year)
    if (truck) lorry(at, t, heading, motor, alpha) else vehicle(at, t, heading, motor, seed, alpha)
}

/** The lights of the vehicle [roadVehicle] draws, at [x], [y] tiles, into [night]. */
internal fun roadVehicleLights(night: NightLights, x: Float, y: Float, at: Offset, t: Float, heading: Float, year: Int, seed: Int, truck: Boolean, alpha: Float = 1f) {
    val motor = unit(seed * 5) < carShare(year)
    if (truck) night.vehicle(x, y, at, t, heading, t * 0.4f, t * 0.15f, motor, alpha)
    else night.vehicle(x, y, at, t, heading, t * 0.28f, t * 0.13f, motor, alpha)
}

/** A goods wagon behind a horse, or a lorry with its cab ahead of the box. */
private fun DrawScope.lorry(at: Offset, t: Float, heading: Float, motor: Boolean, alpha: Float = 1f) {
    val length = t * 0.4f
    val width = t * 0.15f
    rotate(heading, at) {
        val topLeft = Offset(at.x - length / 2, at.y - width / 2)
        if (motor) {
            drawRect(BOX, topLeft, Size(length * 0.72f, width), alpha)
            drawRect(CAB, Offset(topLeft.x + length * 0.76f, topLeft.y + width * 0.08f), Size(length * 0.24f, width * 0.84f), alpha)
            drawRect(GLASS, Offset(topLeft.x + length * 0.9f, topLeft.y + width * 0.15f), Size(length * 0.08f, width * 0.7f), alpha)
        } else {
            drawRect(WAGON, topLeft, Size(length * 0.68f, width), alpha)
            drawRect(HORSE, Offset(topLeft.x + length * 0.72f, at.y - width * 0.25f), Size(length * 0.28f, width * 0.5f), alpha)
        }
    }
}

/** One vehicle centred on [at], [heading] degrees clockwise from east: a horse and cart, or a car. */
private fun DrawScope.vehicle(at: Offset, t: Float, heading: Float, car: Boolean, seed: Int, alpha: Float = 1f) {
    val length = t * 0.28f
    val width = t * 0.13f
    val body = if (car) CAR_COLOURS[(seed ushr 3).mod(CAR_COLOURS.size)] else CART_COLOURS[(seed ushr 3).mod(CART_COLOURS.size)]
    // Drawn facing east, then turned.
    rotate(heading, at) {
        val topLeft = Offset(at.x - length / 2, at.y - width / 2)
        drawRect(body, topLeft, Size(length, width), alpha)
        // The front: a horse ahead of a cart, or a windscreen.
        val front = if (car) 0.3f else 0.4f
        val part = Size(length * front, width * (if (car) 0.8f else 0.6f))
        drawRect(if (car) GLASS else HORSE, Offset(topLeft.x + length * (1 - front), topLeft.y + (width - part.height) / 2), part, alpha)
    }
}

private fun unit(n: Int): Float {
    var h = n * 374761393
    h = (h xor (h ushr 13)) * 1274126177
    return ((h xor (h ushr 16)) and 0xffff) / 65536f
}

/** Tiles a second on a clear road. */
private const val BASE_SPEED = 0.5f

/** Seconds on the travel clock a queue at lights takes to fade in or out, and the longest step the loopers take in a frame. */
private const val QUEUE_FADE = 1f
private const val MAX_LOOP_STEP = 0.4f

/** Cars down a lane repeat after this many places, longer than any row or column of road. */
private const val WRAP = 4096

/** Column lanes are numbered after the rows'. */
private const val LINES = 1 shl 16

/**
 * Where the two lanes run across a tile: either side of the centre line,
 * which is at the tile's middle, with room for a car between it and the curb.
 */
private const val NEAR = 0.65f
private const val FAR = 0.35f

/** How far right of the middle a lane is, round a bend. */
private const val LANE = NEAR - 0.5f

/** Each heading as degrees clockwise from east, by its number: none, north, east, south, west. */
private val DEGREES = floatArrayOf(0f, 270f, 0f, 90f, 180f)

/** Too small to see below this. */
private const val MIN_TILE_PX = 12f

/** Tiles a second a tram and a bus go along their line, and how far to the right of the middle a bus keeps. */
private const val TRAM_TILES = 0.55f
private const val BUS_TILES = 0.45f
private const val KERB = 0.15f

/** How long a tram or bus waits at a stop, in seconds at normal speed, and the most of a tile it brakes over coming into one. */
private const val STOP_SECONDS = 1.2f
private const val STOP_EASE = 0.2f

/** Half a tram's length and a bus's, in tiles, and how far ahead of one a crossing counts as taken. */
internal const val TRAM_HALF = 0.35f
internal const val BUS_HALF = 0.225f
internal const val TRANSIT_LEAD = 0.3f

/**
 * Held up in traffic or at lights: how fast a tram or bus picks up speed and
 * brakes, in tiles a second each second; how much quicker through the
 * timetable it goes for each second it's late, and the most; below what
 * speed in tiles a second it counts as standing; how far on it looks for
 * lights and how far past their line it still stops, in tiles; and how far
 * on it can be put past the room it had, as Float sums leave it.
 */
internal const val TRANSIT_ACCEL = 0.5f
internal const val TRANSIT_DECEL = 1.2f
private const val LATE_GAIN = 0.08f
private const val LATE_MOST = 0.4f
private const val STILL_TILES = 0.02f
internal const val LOOK_LIGHTS = 1.2f
internal const val LINE_PAST = 1e-3f
private const val ROOM_SLACK = 1e-4f

/** Seconds a tram or bus is held by traffic before it goes on through it, and for how long it does. */
private const val HELD_MOST = 20f
private const val THROUGH = 3f

/** Room for each line's vehicles in [TransitFleet]'s owner numbers. */
private const val OWNERS = 4096

/**
 * How long a bus or trolleybus stops at the line of a crossing with stop
 * signs, in seconds at normal speed, how far short of the crossing its front
 * stops, in tiles, and the most of its time moving taken back to make up for
 * those stops.
 */
private const val SIGN_SECONDS = 1f
private const val SIGN_SHORT = 0.02f
private const val CATCH_UP = 0.15f

/** Riders show once a tile is this big, and as heads in this many seats. */
private const val RIDERS_TILE_PX = 28f
private const val TRAM_SEATS = 6
private const val BUS_SEATS = 4
private val RIDER = Color(0xFF1E1A16)

private val TRAM_BODY = Color(0xFFE8DCC0)
private val TRAM_ENDS = Color(0xFF8E2A2A)
private val BUS_BODY = Color(0xFF2F7A5A)
private val TROLLEY_BODY = Color(0xFF2F5F9A)
private val POLE = Color(0xFF2A2A2E)
private val HORSE = Color(0xFF4E3322)
private val GLASS = Color(0xFF2B3440)
private val BOX = Color(0xFFB8B2A4)
private val CAB = Color(0xFF7A2A26)
private val WAGON = Color(0xFF6E5236)
private val CART_COLOURS = listOf(Color(0xFF8B6B45), Color(0xFF6E5236), Color(0xFFA07A4A), Color(0xFF3F3A34))
private val CAR_COLOURS = listOf(Color(0xFF26262A), Color(0xFF6B2330), Color(0xFF2E4A3A), Color(0xFF263A5A), Color(0xFFD9CFB0))
