package com.rm.infill.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.rm.infill.sim.CityMap
import com.rm.infill.sim.Junction
import com.rm.infill.sim.RoadType
import com.rm.infill.sim.TripSample
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The cars, trucks, walkers and cyclists out on the map, each following one
 * of last month's real trips from its start to its end. Routes are picked
 * from the sim's [TripSample] by how many took them, so busy roads get more.
 * Kept for the life of the map view and moved on by the travel clock, so
 * they stop when the game's paused. All of them move; only those on screen
 * are drawn.
 */
internal class TripMovers {
    /** One trip's way across the map, worked out when it sets off. Its arrays are used again for the next trip if they're long enough. */
    private class Mover {
        var kind = 0
        var seed = 0
        /** The route's tiles, start to end, the first [n] of [route]. */
        var n = 0
        var route = IntArray(0)
        /** Where it comes onto each of the route's tiles, in tiles from the start. */
        var enter = FloatArray(0)
        /** The first [count] points along its way, in tiles, and how far each is from the start. */
        var count = 0
        var xs = FloatArray(0)
        var ys = FloatArray(0)
        var along = FloatArray(0)
        /** For each stretch between two points: its heading in degrees clockwise from east, which of the route's tiles it's on, and whether that's in a tunnel. */
        var heading = FloatArray(0)
        var step = IntArray(0)
        var under = BooleanArray(0)
        /** Whether each of the route's tiles is in a tunnel, and whether it keeps to the left lane of a one-way road. */
        var tileUnder = BooleanArray(0)
        var left = false
        /** How far it's gone, in tiles, and the stretch that's on. */
        var dist = 0f
        var seg = 0
        /** Where the next stretch starts. */
        var segEnd = 0f
        /**
         * At the crossing on route tile [heldAt]: when it was first held at
         * the line on the travel clock, or -1, and whether it's been let through.
         */
        var heldAt = -1
        var held = -1.0
        var cleared = false
        /** Whether it came within [BRAKE] of the line there on green, so it goes on through amber. */
        var committed = false
        /** Whether it barely moved this frame, and since when it's barely moved on the travel clock, or -1. */
        var stuck = false
        var still = -1.0
        /** How far it's faded in, 0 to 1, over [fadeIn] real seconds, and whether it's fading out to leave the map. */
        var fade = 1f
        var fadeIn = FADE
        var leaving = false
        /** How fast it's going now, in tiles a second on the travel clock, easing toward its speed on the tile. */
        var v = 0f
        /** How far ahead of [dist] it's drawn, in tiles, after being put back at a line; eased away. */
        var shift = 0f
        /** When a service vehicle with its lights on last asked it to pull over, on the travel clock, or -1, and how far over it is, 0 to 1. */
        var yieldAt = -1.0
        var pull = 0f
        /**
         * One of the extras on a road over capacity, the route tile it fades
         * out on while still moving, once past the jam, or [n] or more for
         * none, and how far along its way that is.
         */
        var jam = false
        var stopAt = Int.MAX_VALUE
        var stop = Float.MAX_VALUE
        /**
         * Kept for the route tile [at] it's on, so a frame reads little: the
         * tile and whether it's in a tunnel, its speed there, its chain in
         * the queues or -1 off the road, where its lane on the tile starts in
         * its own distance and whether it's the route's last tile. Then the
         * next tile or -1, where it comes onto it, whether that's in a
         * tunnel and its chain there. [half] is half its length.
         */
        var at = -1
        var tile = 0
        var hereUnder = false
        var speed = 0f
        var key = -1
        var from = 0f
        var last = false
        var next = -1
        var edge = 0f
        var nextUnder = false
        var nextKey = -1
        var half = 0f
        /** Where on its tile it's halfway round a turn, and its chain from there on, in the lane it turns into; -1 going straight. */
        var turnAt = Float.MAX_VALUE
        var exitKey = -1
        /** The sample and route it was built from, to build it again if a crossing on its way changes. */
        var sample: TripSample? = null
        var r = 0
        /**
         * Its chain, and how far on it is in it. Past halfway round a turn,
         * and on its first tile, where it pulls out from the curb, that's
         * counted back from the tile's far side as for one going straight.
         */
        val chainKey get() = if (dist >= turnAt) exitKey else key
        val chainPos get() = if (dist >= turnAt || at == 0 && !last) 1f - (edge - dist) else dist - from
        val segs get() = count - 1
        val length get() = along[count - 1]
        val vehicle get() = kind == TripSample.CAR || kind == TripSample.TRUCK
        /** On the road with the traffic: a vehicle or a cyclist. */
        val rides get() = kind != TripSample.WALKER
    }

    private val movers = ArrayList<Mover>()
    /** Movers that have reached their ends, kept to set off again. */
    private val spare = ArrayList<Mover>()
    /** The travel clock and the real one at the last update. */
    private var last = Double.NaN
    private var lastReal = Double.NaN
    /** What [spawn] keeps of the walkers and cyclists it picks, by the hour and the weather, and how fast all go, set each update. */
    private var walkKeep = 1f
    private var bikeKeep = 1f
    private var pace = 1f
    /** Movers owed, building up while there's room, so they set off a few at a time. */
    private var due = 0f
    private var state = 0x2545F4914F6CDD1DL
    /** The tiles traffic waits short of this frame, kept between frames. */
    private var blocked = BooleanArray(0)
    /** The sample last used to fill an empty map, so it's tried once, and whether that's still going. */
    private var filled: TripSample? = null
    private var filling = false
    /** The setting last asked for, so fewer wanted has the extras fade out. */
    private var lastMost = -1
    /** Whether those filling the map fade in, as the game's running. */
    private var fillFades = true


    /**
     * Extras on roads over capacity, so a jam looks full: the sample the
     * table was made for, each route's running total of trips times how far
     * over capacity its tiles are, how many the jams call for on the whole
     * map, how many are out and how many are owed.
     */
    private var jamFor: TripSample? = null
    private var jamCum = LongArray(0)
    private var jamTotal = 0L
    private var jamCount = 0
    private var jams = 0
    private var jamDue = 0f
    /** The route tiles an extra about to be placed starts on and fades out on, as [jamStretch] picks them. */
    private var jamFrom = 0
    private var jamUntil = 0

    /**
     * Who's where, noted into [noting] as each mover moves and read from
     * [seen] the next frame, so each follows the one ahead of it in its lane
     * as they all were before any moved.
     */
    private class Notes {
        /**
         * Numbered by place in [movers]: each one's chain, by the tile it's
         * on, the way it came onto it and its lane, or -1 off the road;
         * whether it's standing still or nearly; how far it is onto its tile
         * and half its length, in tiles; if it's waiting at a stop sign,
         * since when and where; and the crossing with lights or a stop sign
         * its front or back reaches onto from another tile, as tile * 8, the
         * way it comes or came onto it * 2 and 1 if it turns left or back
         * there, or -1; and whether it turns left or back on its own tile.
         * [cameOf] is its chain by the way it came onto its tile, for
         * crossings, where [keyOf] has it in the lane it turns into.
         */
        var keyOf = IntArray(0)
        var cameOf = IntArray(0)
        var stuck = BooleanArray(0)
        var pos = FloatArray(0)
        var half = FloatArray(0)
        var waitOf = DoubleArray(0)
        var nextOf = IntArray(0)
        var reachOf = IntArray(0)
        var leftOf = BooleanArray(0)
        /** How fast it was going, in tiles a second. */
        var vel = FloatArray(0)
        /** For a walker on, stepping onto or waiting at a crossing with stop signs, the crossing * 4 and whose way it's in, as [walkWays] has it, or -1. */
        var walkOf = IntArray(0)

        fun room(n: Int) {
            if (n <= keyOf.size) return
            val room = n + n / 2 + 64
            keyOf = keyOf.copyOf(room)
            cameOf = cameOf.copyOf(room)
            stuck = stuck.copyOf(room)
            pos = pos.copyOf(room)
            half = half.copyOf(room)
            waitOf = waitOf.copyOf(room)
            nextOf = nextOf.copyOf(room)
            reachOf = reachOf.copyOf(room)
            leftOf = leftOf.copyOf(room)
            vel = vel.copyOf(room)
            walkOf = walkOf.copyOf(room)
        }

        fun copy(from: Int, to: Int) {
            keyOf[to] = keyOf[from]
            cameOf[to] = cameOf[from]
            stuck[to] = stuck[from]
            pos[to] = pos[from]
            half[to] = half[from]
            waitOf[to] = waitOf[from]
            nextOf[to] = nextOf[from]
            reachOf[to] = reachOf[from]
            leftOf[to] = leftOf[from]
            vel[to] = vel[from]
            walkOf[to] = walkOf[from]
        }
    }

    private var seen = Notes()
    private var noting = Notes()
    /**
     * The chains, hashed by chain into slots, each slot a list from the
     * furthest on to the least: [head] and [tail] its ends or -1, [link] the
     * next back and [back] the next forward. [started] lists the slots
     * in use, emptied before they're filled again. Chained at the start of
     * each frame from where all were before they moved, and again in
     * [chainedAt]'s frame from where they are after, for [crowded].
     */
    private var frame = 0
    private var head = IntArray(0)
    private var tail = IntArray(0)
    private var bits = 0
    private var link = IntArray(0)
    private var back = IntArray(0)
    private var started = IntArray(0)
    private var startedCount = 0
    private var chainedAt = 0
    /** At each stop sign: the earliest arrival still waiting this frame, and when the next can go, on the travel clock. */
    private var firstAt = DoubleArray(0)
    private var firstStamp = IntArray(0)
    private var freeAt = DoubleArray(0)
    /** On each crossing with lights or stop signs: the frame it was last marked in and which ways those on it came, as [mark] has them. */
    private var boxStamp = IntArray(0)
    private var boxWays = IntArray(0)
    /**
     * On each crossing with stop signs: the frame walkers were last marked on
     * it, and whose way they're in, bit 0 for traffic going north or south
     * and bit 1 east or west; and the earliest arrival of those waiting at
     * its curbs this frame, on the travel clock.
     */
    private var walkStamp = IntArray(0)
    private var walkWays = IntArray(0)
    private var walkFirstStamp = IntArray(0)
    private var walkFirst = DoubleArray(0)
    /** By tile and the way it's come onto: when a queue there last reached back to where it comes on, on the travel clock. */
    private var packedAt = DoubleArray(0)
    /**
     * The frame a tram, bus or service vehicle with its lights on was last on
     * or coming onto each crossing, and the ways they came onto it: bits 0-3
     * by way for those on it, 4-7 for those coming onto it.
     */
    private var transitAt = IntArray(0)
    private var transitWays = IntArray(0)
    /**
     * The trams, buses and service vehicles in a lane with the traffic, as
     * they were when this update started, each one's chain, place, half its
     * length and speed, listed by tile: [otherFirst] the first on each tile
     * stamped with this frame in [otherStamp], [otherNext] the next on it.
     */
    private var otherCount = 0
    private var otherKey = IntArray(0)
    private var otherPos = FloatArray(0)
    private var otherHalf = FloatArray(0)
    private var otherVel = FloatArray(0)
    private var otherNext = IntArray(0)
    private var otherStamp = IntArray(0)
    private var otherFirst = IntArray(0)
    /** The same, kept for [laneRoom] between updates. */
    private var transitUsers: RoadUsers? = null
    private var serviceUsers: RoadUsers? = null
    /** The map revision last looked at, and each tile's junction control then. */
    private var revisionSeen = 0
    private var controlSeen = ByteArray(0)

    /** Room for working out a mover's way, kept between builds. */
    private var px = FloatArray(0)
    private var py = FloatArray(0)
    private var pStep = IntArray(0)
    private var sideAt = FloatArray(0)
    private var count = 0
    private val spot = FloatArray(3)
    private var bSample: TripSample? = null
    private var bMap: CityMap? = null
    private var bRoute = IntArray(0)
    private var bFirst = 0
    private var bLast = 0
    private var bW = 0
    private var bEdge = 0f

    /**
     * Moves every mover on to [time] and starts new ones from [sample] while
     * there are fewer than [most] for a 128 tile square map. Vehicles wait
     * short of the [stopped] tiles, a level crossing with a train on it say,
     * stop for lights and stop signs, wait for a crossing to clear before
     * going onto it, wait for a tram or bus of [transit] or a service vehicle
     * of [services] with its lights on to cross, and queue behind the one
     * ahead, those trams, buses and service vehicles included. One held still for [STILL_MOST] seconds leaves the
     * map, so no jam lasts for good. When [revision] moves on, those with a
     * crossing ahead whose control has changed find their way again. Up to
     * a third of them are extras on roads over capacity last month, each
     * driving through the jam and fading out past it. How many are out goes
     * by the [hour], with more walkers at midday; when it's [wet] all go a
     * little slower and fewer walk or cycle. Those over the number wanted
     * finish their trips. Fades go by [real] seconds while the travel clock
     * moves; when the map fills they fade in over [FILL_FADE] seconds if
     * [running], or are there at once with the game paused.
     */
    fun update(sample: TripSample, map: CityMap, time: Double, real: Double, most: Int, stopped: Tiles, transit: TransitFleet? = null, services: ServiceTrips? = null, revision: Int = 0, hour: Float = 12f, wet: Boolean = false, running: Boolean = true) {
        val dt = if (last.isNaN()) 0f else (time - last).toFloat().coerceIn(0f, MAX_STEP)
        last = time
        val fadeDt = if (lastReal.isNaN() || dt <= 0f) 0f else (real - lastReal).toFloat().coerceIn(0f, MAX_STEP)
        lastReal = real
        walkKeep = byHour(WALKERS_BY_HOUR, hour) * (if (wet) WET_WALKERS else 1f)
        bikeKeep = if (wet) WET_WALKERS else 1f
        pace = if (wet) WET_PACE else 1f
        val busy = byHour(TRAFFIC_BY_HOUR, hour)
        fillFades = running
        val cap = (most.toLong() * map.size / AREA).toInt()
        if (sample.size > 0 && sample !== jamFor) jamTable(sample, map)
        val jamMost = if (sample.size == 0) 0 else min(jamCount, cap / JAM_SHARE)
        val wantMost = if (sample.size == 0) 0 else min(cap - jamMost, (sample.trips / TRIPS_EACH).toInt())
        val jamWant = (jamMost * busy).toInt()
        val want = (wantMost * busy).toInt()
        val lowered = most < lastMost
        lastMost = most
        if (sample.size == 0 || want == 0 && movers.isEmpty()) {
            movers.clear()
            spare.clear()
            filled = null
            filling = false
            due = 0f
            jams = 0
            jamDue = 0f
            return
        }
        // Graphics turned down: the extras fade out as they go on.
        if (lowered) for (k in wantMost + jamMost until movers.size) fadeOff(movers[k])
        if (blocked.size != map.size) {
            blocked = BooleanArray(map.size)
            firstAt = DoubleArray(map.size)
            firstStamp = IntArray(map.size)
            freeAt = DoubleArray(map.size)
            boxStamp = IntArray(map.size)
            boxWays = IntArray(map.size)
            walkStamp = IntArray(map.size)
            walkWays = IntArray(map.size)
            walkFirstStamp = IntArray(map.size)
            walkFirst = DoubleArray(map.size)
            packedAt = DoubleArray(map.size * 4).also { it.fill(-PACKED_HOLD.toDouble()) }
            transitAt = IntArray(map.size)
            transitWays = IntArray(map.size)
            otherStamp = IntArray(map.size)
            otherFirst = IntArray(map.size)
            controlSeen = map.control.copyOf()
        }
        if (revision != revisionSeen) {
            revisionSeen = revision
            recontrol(map)
        }
        for (s in 0 until stopped.size) blocked[stopped[s]] = true
        frame++
        if (transit != null) markTransit(map, transit) { tile, way, on -> markOther(tile, way, on) }
        services?.markLit(map, this)
        transitUsers = transit?.users
        serviceUsers = services?.users
        others()
        snapshot(map)
        // Last first, so one taken off swaps in one already moved.
        noting.room(movers.size)
        var k = movers.size - 1
        while (k >= 0) {
            val m = movers[k]
            if (move(k, m, map, dt, fadeDt, time)) note(noting, k, m, map) else retire(k, noting)
            k--
        }
        val was = seen
        seen = noting
        noting = was
        for (s in 0 until stopped.size) blocked[stopped[s]] = false
        // The extras fade in on the jams, a few at a time.
        if (jams < jamWant && jamTotal > 0L) {
            jamDue += dt * jamWant / SPREAD
            while (jamDue >= 1f && jams < jamWant) {
                spawn(sample, map, time, partway = false, jam = true)
                jamDue -= 1f
            }
        } else {
            jamDue = 0f
        }
        if (movers.size - jams == 0 && filled !== sample) {
            filled = sample
            filling = true
        }
        if (filling) {
            // Starting out, say just after loading: each somewhere along its way, a batch a frame.
            var budget = FILL_EACH_FRAME
            var failed = 0
            while (budget-- > 0 && movers.size - jams < want && failed < FILL_FAILS) if (!spawn(sample, map, time, partway = true)) failed++
            // Nothing can be built from this sample: stop until the next one.
            if (movers.size - jams >= want || failed >= FILL_FAILS) filling = false
            due = 0f
            return
        }
        if (movers.size - jams >= want) {
            due = 0f
            return
        }
        due += dt * want / SPREAD
        while (due >= 1f && movers.size - jams < want) {
            spawn(sample, map, time, partway = false)
            due -= 1f
        }
    }

    /** Lists the trams, buses and service vehicles in a lane with the traffic by tile, for [ahead]. */
    private fun others() {
        otherCount = 0
        val a = transitUsers
        val b = serviceUsers
        val total = (a?.count ?: 0) + (b?.count ?: 0)
        if (otherKey.size < total) {
            val room = total + total / 2 + 16
            otherKey = IntArray(room)
            otherPos = FloatArray(room)
            otherHalf = FloatArray(room)
            otherVel = FloatArray(room)
            otherNext = IntArray(room)
        }
        if (a != null) for (o in 0 until a.count) other(a.key[o], a.pos[o], a.half[o], a.vel[o])
        if (b != null) for (o in 0 until b.count) other(b.key[o], b.pos[o], b.half[o], b.vel[o])
    }

    private fun other(key: Int, pos: Float, half: Float, vel: Float) {
        val o = otherCount++
        otherKey[o] = key
        otherPos[o] = pos
        otherHalf[o] = half
        otherVel[o] = vel
        val tile = key / 12
        if (tile >= otherStamp.size) return
        if (otherStamp[tile] != frame) {
            otherStamp[tile] = frame
            otherFirst[tile] = -1
        }
        otherNext[o] = otherFirst[tile]
        otherFirst[tile] = o
    }

    /** The nearest of the others in chain [key] further on than [p], or -1. */
    private fun otherIn(key: Int, p: Float): Int {
        if (otherCount == 0) return -1
        val tile = key / 12
        if (otherStamp[tile] != frame) return -1
        var best = -1
        var o = otherFirst[tile]
        while (o >= 0) {
            if (otherKey[o] == key && otherPos[o] > p && (best < 0 || otherPos[o] < otherPos[best])) best = o
            o = otherNext[o]
        }
        return best
    }

    /** Whether one of the others in chain [key], put [shift] tiles on, is within [room] of [p] plus its own half length. */
    private fun otherNear(key: Int, p: Float, room: Float, shift: Float): Boolean {
        val tile = key / 12
        if (otherStamp[tile] != frame) return false
        var o = otherFirst[tile]
        while (o >= 0) {
            if (otherKey[o] == key && abs(otherPos[o] + shift - p) < otherHalf[o] + room) return true
            o = otherNext[o]
        }
        return false
    }

    /** Chains every mover by where it's noted in [seen] now, unless that's been done since the last moves. */
    private fun chainNow() {
        if (chainedAt == frame) return
        chainedAt = frame
        unchain(movers.size)
        for (k in 0 until movers.size) if (seen.keyOf[k] >= 0) chain(k)
    }

    /** The nearest mover in chain [key] further on than [p], from the chains as [chainNow] has them, or -1. */
    private fun moverIn(key: Int, p: Float): Int {
        val keyOf = seen.keyOf
        val pos = seen.pos
        var o = last(key)
        while (o >= 0 && (keyOf[o] != key || pos[o] <= p)) o = back[o]
        return o
    }

    /** The speed of the one [laneRoom] last found ahead, in tiles a second. */
    var roomV = 0f
        private set
    /** Its owner number if it's a tram, bus or service vehicle, or -1. */
    var roomOwner = -1
        private set

    /**
     * How far a tram, bus or service vehicle [half] tiles half-length can go
     * before it reaches the back of the one ahead in its lane, as all were
     * after the last update: [p] on in chain [key], past halfway round a turn
     * chain [exit], then chain [nextKey] on the next tile or -1. Cars and
     * trucks too if [cars], and the other trams, buses and service vehicles,
     * leaving out its own [owner]. [roomV] is that one's speed.
     */
    fun laneRoom(key: Int, exit: Int, p: Float, half: Float, nextKey: Int, owner: Int, cars: Boolean = true): Float {
        var best = Float.MAX_VALUE
        var v = 0f
        var who = -1
        val a = transitUsers
        if (a != null) {
            val r = a.room(key, exit, p, half, nextKey, owner)
            if (r < best) {
                best = r
                v = a.roomV
                who = a.roomOwner
            }
        }
        val b = serviceUsers
        if (b != null) {
            val r = b.room(key, exit, p, half, nextKey, owner)
            if (r < best) {
                best = r
                v = b.roomV
                who = b.roomOwner
            }
        }
        if (cars && movers.isNotEmpty()) {
            chainNow()
            var o = moverIn(key, p)
            if (o < 0 && exit != key) o = moverIn(exit, p)
            var r = if (o >= 0) seen.pos[o] - seen.half[o] - p - half - FOLLOW_GAP else Float.MAX_VALUE
            if (o < 0 && nextKey >= 0) {
                o = last(nextKey)
                if (o >= 0) r = 1f - p + seen.pos[o] - seen.half[o] - half - FOLLOW_GAP
            }
            if (o >= 0 && r < best) {
                best = r
                v = seen.vel[o]
                who = -1
            }
        }
        roomV = v
        roomOwner = who
        return best
    }

    /** Notes that a tram, bus or service vehicle is [on] crossing [tile], or coming onto it, going [way], or -1 if that's not known. */
    fun markOther(tile: Int, way: Int, on: Boolean) {
        if (transitAt[tile] != frame) {
            transitAt[tile] = frame
            transitWays[tile] = 0
        }
        if (way >= 0) transitWays[tile] = transitWays[tile] or (1 shl (way + if (on) 0 else 4))
    }

    /**
     * Whether someone who came onto crossing [tile] across the way of one
     * coming onto it going [way] was on it at the start of the last update,
     * or a tram, bus or service vehicle with its lights on was on it or, if
     * not [onlyOn], coming onto it.
     */
    fun crossBusy(tile: Int, way: Int, onlyOn: Boolean = false): Boolean {
        if (boxStamp.size <= tile) return false
        val across = (1 shl ((way + 1) % 4)) or (1 shl ((way + 3) % 4))
        if (boxStamp[tile] == frame && boxWays[tile] and across != 0) return true
        if (transitAt[tile] != frame) return false
        val ways = transitWays[tile]
        return (ways or if (onlyOn) 0 else ways ushr 4) and across != 0
    }

    /**
     * Has the cars and trucks in chain [key] from a little behind [p] to
     * [reach] tiles on, or in chain [exit] round a turn, and in chain
     * [nextKey] on the next tile, pull over to the curb and slow at [time],
     * for a service vehicle with its lights on coming through.
     */
    fun yieldTo(key: Int, exit: Int, p: Float, reach: Float, nextKey: Int, time: Double) {
        if (movers.isEmpty()) return
        chainNow()
        yieldIn(key, p - YIELD_BEHIND, p + reach, time)
        if (exit != key) yieldIn(exit, p - YIELD_BEHIND, p + reach, time)
        if (nextKey >= 0 && p + reach > 1f) yieldIn(nextKey, -1f, p + reach - 1f, time)
    }

    private fun yieldIn(key: Int, from: Float, to: Float, time: Double) {
        val keyOf = seen.keyOf
        val pos = seen.pos
        var o = head[slot(key)]
        while (o >= 0) {
            if (o < movers.size && keyOf[o] == key && pos[o] > from && pos[o] < to) {
                val m = movers[o]
                if (m.vehicle) m.yieldAt = time
            }
            o = link[o]
        }
    }

    /** How far over capacity tile [i] was last month, 0 if it wasn't, isn't a road or is shut. */
    private fun overload(map: CityMap, i: Int): Int {
        if (map.road[i].toInt() == 0 || map.closed(i)) return 0
        return max(0, (map.congestion[i].toInt() and 0xff) - JAM_OVER)
    }

    /** Works out the extras' table for [sample] on [map]'s congestion, which changes with it at the month end. */
    private fun jamTable(sample: TripSample, map: CityMap) {
        jamFor = sample
        if (jamCum.size < sample.size) jamCum = LongArray(sample.size)
        var sum = 0L
        for (r in 0 until sample.size) {
            val kind = sample.kind(r)
            if (kind == TripSample.CAR || kind == TripSample.TRUCK) {
                var load = 0L
                for (j in 0 until sample.length(r)) if (!sample.under(r, j)) load += overload(map, sample.tile(r, j))
                sum += load * sample.weight(r)
            }
            jamCum[r] = sum
        }
        jamTotal = sum
        // As many as the loopers had: one a lane for every 96 over capacity, a few short of it counting as one.
        var count = 0
        for (i in 0 until map.size) {
            val load = overload(map, i)
            if (load > 0) count += (load + JAM_ROUND) * 2
        }
        jamCount = if (sum > 0L) count / JAM_EACH else 0
    }

    /** The route of a trip through a jam, by its share of [jamTotal] from [roll]. */
    private fun pickJam(roll: Long, size: Int): Int {
        var lo = 0
        var hi = size - 1
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (jamCum[mid] > roll) hi = mid else lo = mid + 1
        }
        return lo
    }

    /**
     * For an extra on route [r] of [sample], picks the route tile it starts on
     * by how far over capacity each was, into [jamFrom], and the one it fades
     * out on past the jam, at least [JAM_MIN] tiles on and at most [JAM_RUN],
     * into [jamUntil]. False if the route doesn't touch the jam, or if a queue
     * on that stretch has backed up over a whole tile in the last
     * [PACKED_HOLD] seconds before [time], so a jam fills no faster than the
     * lights clear it. Read from the sample, before the way's built.
     */
    private fun jamStretch(sample: TripSample, r: Int, map: CityMap, time: Double): Boolean {
        // Only up to the first jump between tiles that don't touch, as [build] has it.
        val w = map.width
        var n = sample.length(r)
        for (j in 1 until n) {
            val a = sample.tile(r, j - 1)
            val b = sample.tile(r, j)
            if (abs(a % w - b % w) + abs(a / w - b / w) != 1) {
                n = j
                break
            }
        }
        if (n < 2) return false
        var sum = 0
        for (j in 0 until n) if (!sample.under(r, j)) sum += overload(map, sample.tile(r, j))
        if (sum == 0) return false
        var roll = (next() * sum).toInt()
        // Congestion can change on the sim thread between the two passes, at the month end: none picked then.
        var j = 0
        while (j < n) {
            if (!sample.under(r, j)) {
                roll -= overload(map, sample.tile(r, j))
                if (roll < 0) break
            }
            j++
        }
        if (j >= n) return false
        var k = j + 1
        while (k < n && k - j < JAM_RUN && (k - j < JAM_MIN || overload(map, sample.tile(r, k)) > 0)) k++
        jamFrom = j
        jamUntil = k
        for (i in j until k) {
            if (sample.under(r, i)) continue
            val w = if (i > 0) way(sample.tile(r, i - 1), sample.tile(r, i)) else way(sample.tile(r, 0), sample.tile(r, 1))
            val at = packedAt[sample.tile(r, i) * 4 + w]
            // A clock that's gone back, after loading say, leaves it clear.
            if (at <= time && time - at < PACKED_HOLD) return false
        }
        return true
    }

    /** Puts extra [m] somewhere on route tile [jamFrom] and has it fade out from [jamUntil]; false if its way as built stops short of it, at a ferry say. */
    private fun intoJam(m: Mover): Boolean {
        val j = jamFrom
        if (j >= m.n) return false
        val from = m.enter[j]
        val to = if (j < m.n - 1) m.enter[j + 1] else m.length
        m.dist = from + next().toFloat() * (to - from)
        m.stopAt = jamUntil
        m.stop = if (jamUntil >= m.n) Float.MAX_VALUE else m.enter[jamUntil]
        return true
    }

    /** Has [m] fade out as it goes on from where it is now, as an extra does past its jam. */
    private fun fadeOff(m: Mover) {
        m.stop = min(m.stop, m.dist)
        m.stopAt = min(m.stopAt, max(0, m.at))
    }

    /** Takes mover [k] off the map, keeping it to set off again, and its place in [into]. */
    private fun retire(k: Int, into: Notes = seen) {
        val m = movers[k]
        if (m.jam) jams--
        val last = movers.size - 1
        movers[k] = movers[last]
        movers.removeAt(last)
        into.copy(last, k)
        if (spare.size < SPARE) spare.add(m)
    }

    /**
     * Builds again the way of each mover with a crossing on its way on whose
     * control has changed, a new roundabout say, from the same share of the
     * way across the tile it's on; one that can't be built again leaves.
     */
    private fun recontrol(map: CityMap) {
        val control = map.control
        var any = false
        for (i in 0 until map.size) if (controlSeen[i] != control[i]) {
            any = true
            break
        }
        if (!any) return
        var k = movers.size - 1
        while (k >= 0) {
            val m = movers[k]
            var changed = false
            for (j in max(0, m.at) until m.n) if (controlSeen[m.route[j]] != control[m.route[j]]) {
                changed = true
                break
            }
            if (changed) {
                if (rebuild(m, map)) {
                    lineUp(k, m, map)
                    note(seen, k, m, map)
                } else {
                    retire(k)
                }
            }
            k--
        }
        control.copyInto(controlSeen)
    }

    /**
     * Puts [m], number [k] in [movers], back at the line if it's only just
     * over it at a crossing that's now got lights or stop signs, so it stops
     * there, unless the one behind it in its lane is too close. One further
     * on is on the crossing and clears it, as [reach] has the others wait for it.
     */
    private fun lineUp(k: Int, m: Mover, map: CityMap) {
        val next = m.next
        if (next < 0 || m.nextUnder || controlSeen[next] == map.control[next] || !signed(map.control[next])) return
        val line = line(m)
        val was = m.dist
        if (was <= line || was >= line + BRAKE || line < m.enter[m.at]) return
        m.dist = line
        m.seg = 0
        m.at = -1
        settle(m, map)
        // Drawn where it was, easing back to the line.
        m.shift = was - line
        val key = m.chainKey
        if (key < 0) return
        val p = m.chainPos
        val keyOf = seen.keyOf
        val pos = seen.pos
        for (o in 0 until movers.size) {
            if (o == k || keyOf[o] != key || pos[o] > p + (was - line)) continue
            if (pos[o] + seen.half[o] + m.half + FOLLOW_GAP > p) {
                // No room: it stays where it was and clears the crossing.
                m.dist = was
                m.shift = 0f
                m.seg = 0
                m.at = -1
                settle(m, map)
                return
            }
        }
    }

    private fun rebuild(m: Mover, map: CityMap): Boolean {
        val sample = m.sample ?: return false
        val j = max(0, m.at)
        val n = m.n
        val start = m.enter[j]
        val end = if (j < n - 1) m.enter[j + 1] else m.length
        val share = if (end > start) ((m.dist - start) / (end - start)).coerceIn(0f, 1f) else 0f
        val still = m.still
        if (!build(sample, m.r, map, m.seed, m) || m.n != n) return false
        val to = if (j < n - 1) m.enter[j + 1] else m.length
        m.dist = m.enter[j] + share * (to - m.enter[j])
        m.stop = if (m.stopAt >= m.n) Float.MAX_VALUE else m.enter[m.stopAt]
        m.still = still
        settle(m, map)
        return true
    }

    /** Notes where [m], number [k] in [movers], is into [notes], for the next frame's queues. */
    private fun note(notes: Notes, k: Int, m: Mover, map: CityMap) {
        notes.room(k + 1)
        notes.keyOf[k] = m.chainKey
        notes.cameOf[k] = m.key
        notes.stuck[k] = m.stuck
        notes.pos[k] = m.chainPos
        notes.half[k] = m.half
        val waiting = m.held >= 0f && !m.cleared && m.next >= 0 && m.heldAt == m.at + 1 && map.control[m.next] == Junction.STOP
        notes.waitOf[k] = if (waiting) m.held else -1.0
        notes.nextOf[k] = m.next
        notes.reachOf[k] = reach(m, map)
        notes.leftOf[k] = m.at >= 0 && left(m, m.at)
        notes.vel[k] = m.v
        notes.walkOf[k] = if (m.kind == TripSample.WALKER) walking(m, map, waiting) else -1
    }

    /**
     * For walker [m], the crossing with stop signs it's on and not yet back
     * on the pavement at the far side of, or stepping onto, or [waiting] at
     * the curb of, * 4 and whose way it's in, as [Notes.walkOf] has it, or -1.
     */
    private fun walking(m: Mover, map: CityMap, waiting: Boolean): Int {
        if (m.at < 0) return -1
        val j = m.at
        if (!m.hereUnder && map.control[m.tile] == Junction.STOP) {
            val end = if (m.last) m.length else m.edge
            val u = if (end > m.from) (m.dist - m.from) / (end - m.from) else 0f
            if (u < 1f - ROAD_FROM) return m.tile * 4 + walkWay(m, j)
        }
        // Waiting at the curb, or stepped off it.
        val off = m.next >= 0 && m.dist > line(m) && map.control[m.next] == Junction.STOP
        return if ((waiting || off) && !m.nextUnder) m.next * 4 + walkWay(m, j + 1) else -1
    }

    /** Whose way walker [m] is in on route tile [j]: bit 0 for traffic going north or south, bit 1 east or west, both if it turns there. */
    private fun walkWay(m: Mover, j: Int): Int {
        val tile = m.route[j]
        if (m.n < 2) return 3
        val into = if (j > 0) way(m.route[j - 1], tile) else way(tile, m.route[1])
        val out = if (j < m.n - 1) way(tile, m.route[j + 1]) else into
        return if (into != out) 3 else if (into % 2 == 0) 2 else 1
    }

    /** Whether a walker is on crossing [next] in the way of [m] coming onto it from route tile [j], or got to its curb before [m] got to the line. */
    private fun walkers(m: Mover, j: Int, next: Int): Boolean {
        if (walkFirstStamp[next] == frame && walkFirst[next] < m.held) return true
        if (walkStamp[next] != frame) return false
        val w = way(m.route[j], next)
        val turns = j + 2 < m.n && way(next, m.route[j + 2]) != w
        return walkWays[next] and (if (turns) 3 else if (w % 2 == 0) 1 else 2) != 0
    }

    /** Whether [m] turns left or back on route tile [j]: across the way of those coming the other way. */
    private fun left(m: Mover, j: Int): Boolean {
        if (j <= 0 || j >= m.n - 1) return false
        val into = way(m.route[j - 1], m.route[j])
        val out = way(m.route[j], m.route[j + 1])
        return out == (into + 3) % 4 || out == (into + 2) % 4
    }

    /** The crossing with lights or a stop sign that [m]'s front or back reaches onto from the tile it's on, as [Notes.reachOf] has it, or -1. */
    private fun reach(m: Mover, map: CityMap): Int {
        if (!m.rides || m.at < 0 || m.hereUnder) return -1
        val next = m.next
        if (next >= 0 && !m.nextUnder && m.dist + m.half > m.edge + LINE_SLACK && signed(map.control[next])) {
            return next * 8 + way(m.tile, next) * 2 + if (left(m, m.at + 1)) 1 else 0
        }
        val j = m.at
        if (j > 0 && !m.tileUnder[j - 1] && m.dist - m.half < m.from) {
            val prev = m.route[j - 1]
            if (signed(map.control[prev])) return prev * 8 + (if (j > 1) way(m.route[j - 2], prev) else way(prev, m.tile)) * 2 + if (left(m, j - 1)) 1 else 0
        }
        return -1
    }

    private fun signed(control: Byte) = control == Junction.LIGHTS || control == Junction.STOP

    private fun slot(key: Int) = (key * -1640531535) ushr (32 - bits)

    /**
     * Chains every mover on the road by its tile, the way it came onto it and
     * its lane, for [ahead], from where they were noted, and marks which ways
     * those on each crossing with lights or stop signs came onto it, and
     * where walkers are on and at crossings with stop signs.
     */
    private fun snapshot(map: CityMap) {
        val count = movers.size
        unchain(count)
        val keyOf = seen.keyOf
        for (k in 0 until count) {
            // Reaching onto a crossing from the tile before or after it.
            val reach = seen.reachOf[k]
            if (reach >= 0) mark(reach / 8, reach / 2 % 4, reach % 2 == 1)
            val walk = seen.walkOf[k]
            if (walk >= 0) {
                val tile = walk / 4
                val wait = seen.waitOf[k]
                if (tile == seen.nextOf[k] && wait >= 0f) {
                    // Waiting at the curb: it takes its turn with the traffic by when it got there.
                    if (walkFirstStamp[tile] != frame || wait < walkFirst[tile]) walkFirst[tile] = wait
                    walkFirstStamp[tile] = frame
                } else {
                    markWalk(tile, walk % 4)
                }
            }
            val key = keyOf[k]
            if (key < 0) continue
            chain(k)
            val came = seen.cameOf[k]
            val tile = came / 12
            if (signed(map.control[tile])) mark(tile, came / 3 % 4, seen.leftOf[k])
            // Waiting at a stop sign: the earliest there goes first.
            val wait = seen.waitOf[k]
            if (wait >= 0f) {
                val next = seen.nextOf[k]
                if (firstStamp[next] != frame || wait < firstAt[next]) firstAt[next] = wait
                firstStamp[next] = frame
            }
        }
    }

    /** Notes that someone's on crossing [tile] come onto it going [way], and whether they turn [left] or back there: bits 0-3 by way, 4-7 by way for those turning left. */
    private fun mark(tile: Int, way: Int, left: Boolean) {
        if (boxStamp[tile] != frame) {
            boxStamp[tile] = frame
            boxWays[tile] = 0
        }
        boxWays[tile] = boxWays[tile] or (1 shl way) or (if (left) 1 shl (4 + way) else 0)
    }

    /** Notes that a walker's on crossing [tile] in the way of [ways], as [walkWays] has them. */
    private fun markWalk(tile: Int, ways: Int) {
        if (walkStamp[tile] != frame) {
            walkStamp[tile] = frame
            walkWays[tile] = 0
        }
        walkWays[tile] = walkWays[tile] or ways
    }

    /** Empties the slots, with room for [count] movers in them. */
    private fun unchain(count: Int) {
        for (c in 0 until startedCount) {
            head[started[c]] = -1
            tail[started[c]] = -1
        }
        startedCount = 0
        if (link.size < count) {
            val room = count + count / 2 + 16
            link = link.copyOf(room)
            back = back.copyOf(room)
            started = started.copyOf(room)
        }
        // Four slots or more a mover, so few chains share one.
        if (head.size < count * 4 || head.isEmpty()) {
            var b = 10
            while ((1 shl b) < count * 4) b++
            bits = b
            head = IntArray(1 shl b).also { it.fill(-1) }
            tail = IntArray(1 shl b).also { it.fill(-1) }
        }
    }

    /** Chains number [k] of [movers] by where it's noted in [seen]. */
    private fun chain(k: Int) {
        if (link.size <= k) {
            val room = k + k / 2 + 16
            link = link.copyOf(room)
            back = back.copyOf(room)
            started = started.copyOf(room)
        }
        val pos = seen.pos
        val at = slot(seen.keyOf[k])
        val p = pos[k]
        // In behind the last one as far on or further, looking from the back.
        var o = tail[at]
        if (o < 0) started[startedCount++] = at
        while (o >= 0 && pos[o] < p) o = back[o]
        val after = if (o >= 0) link[o] else head[at]
        back[k] = o
        link[k] = after
        if (o >= 0) link[o] = k else head[at] = k
        if (after >= 0) back[after] = k else tail[at] = k
    }

    /** Whether anyone's in chain [key]. */
    private fun anyIn(key: Int): Boolean {
        val keyOf = seen.keyOf
        var o = head[slot(key)]
        while (o >= 0) {
            if (keyOf[o] == key) return true
            o = link[o]
        }
        return false
    }

    /** Finds the stretch [m] is on now and, if it's come onto a new tile, notes the tile and what's ahead of it. */
    private fun settle(m: Mover, map: CityMap) {
        while (m.seg < m.segs - 1 && m.along[m.seg + 1] <= m.dist) m.seg++
        m.segEnd = if (m.seg < m.segs - 1) m.along[m.seg + 1] else Float.MAX_VALUE
        val j = m.step[m.seg]
        if (j == m.at) return
        m.at = j
        val tile = m.route[j]
        m.tile = tile
        m.hereUnder = m.tileUnder[j]
        m.last = j == m.n - 1
        m.from = if (j == 0) -0.5f else m.enter[j]
        m.key = if (!m.rides || m.hereUnder) -1 else key(m, tile, if (j > 0) way(m.route[j - 1], tile) else way(tile, m.route[1]), map)
        var speed = when (m.kind) {
            TripSample.WALKER -> WALK_TILES
            TripSample.CYCLIST -> BIKE_TILES
            else -> ROAD_TILES * (1f - min(0.75f, (map.congestion[tile].toInt() and 0xff) / 340f))
        }
        if (m.rides && !m.hereUnder && map.control[tile] == Junction.ROUNDABOUT) speed *= ROUND_SLOW
        // Walkers step out briskly over a crossing with stop signs, where traffic waits for them.
        if (!m.rides && !m.hereUnder && map.control[tile] == Junction.STOP) speed *= WALK_BRISK
        m.speed = speed
        m.next = if (m.last) -1 else m.route[j + 1]
        m.edge = if (m.last) 0f else m.enter[j + 1]
        m.nextUnder = !m.last && m.tileUnder[j + 1]
        m.nextKey = if (m.last || m.nextUnder || !m.rides) -1 else key(m, m.next, way(tile, m.next), map)
        // Not round a roundabout, where those on it give way by the road they came from.
        val turns = m.rides && !m.hereUnder && j > 0 && !m.last && way(m.route[j - 1], tile) != way(tile, m.next) && map.control[tile] != Junction.ROUNDABOUT
        m.exitKey = if (turns) key(m, tile, way(tile, m.next), map) else -1
        m.turnAt = if (turns) (m.from + m.edge) / 2 else Float.MAX_VALUE
    }

    /** The chain for [m] on [tile], come onto it going [way]: by its lane, its own for cyclists, the left of a one-way road, or the right. */
    private fun key(m: Mover, tile: Int, way: Int, map: CityMap): Int {
        val lane = when {
            m.kind == TripSample.CYCLIST -> 2
            m.left && map.roadHeading[tile].toInt() != 0 -> 1
            else -> 0
        }
        return (tile * 4 + way) * 3 + lane
    }

    /**
     * How far [m], number [k] in [movers], can go before it reaches the one
     * ahead of it in its lane, on its tile or the next, as they were at the
     * start of the frame; the most there is if nobody's ahead. Short of
     * halfway round a turn, that's the one ahead in the lane it turns into.
     */
    private fun ahead(k: Int, m: Mover): Float {
        var most = chainAhead(k, m)
        leadV = if (leader >= 0) seen.vel[leader] else 0f
        val key = seen.keyOf[k]
        if (key < 0 || otherCount == 0) return most
        // A tram, bus or service vehicle ahead in its lane, as they were when this update started.
        val p = seen.pos[k]
        var o = otherIn(key, p)
        var r = if (o >= 0) m.dist - p + otherPos[o] - otherHalf[o] - m.half - FOLLOW_GAP else Float.MAX_VALUE
        val exit = m.exitKey
        if (o < 0 && exit >= 0 && key != exit) {
            val q = 1f - (m.edge - m.dist)
            o = otherIn(exit, q)
            if (o >= 0) r = m.dist - q + otherPos[o] - otherHalf[o] - m.half - FOLLOW_GAP
        }
        if (o < 0 && m.nextKey >= 0) {
            o = otherIn(m.nextKey, -Float.MAX_VALUE)
            if (o >= 0) r = m.edge + otherPos[o] - otherHalf[o] - m.half - FOLLOW_GAP
        }
        if (o >= 0 && r < most) {
            most = r
            leadV = otherVel[o]
        }
        return most
    }

    /** [ahead] among the movers only, with [leader] the one found. */
    private fun chainAhead(k: Int, m: Mover): Float {
        leader = -1
        val keyOf = seen.keyOf
        val key = keyOf[k]
        if (key < 0) return Float.MAX_VALUE
        val pos = seen.pos
        var o = back[k]
        while (o >= 0 && keyOf[o] != key) o = back[o]
        leader = o
        if (o >= 0) return m.dist - pos[k] + pos[o] - seen.half[o] - m.half - FOLLOW_GAP
        val exit = m.exitKey
        if (exit >= 0 && key != exit) {
            val p = 1f - (m.edge - m.dist)
            o = last(exit)
            while (o >= 0 && (keyOf[o] != exit || pos[o] <= p)) o = back[o]
            leader = o
            if (o >= 0) return m.dist - p + pos[o] - seen.half[o] - m.half - FOLLOW_GAP
        }
        val key2 = m.nextKey
        if (key2 < 0) return Float.MAX_VALUE
        // Nobody ahead on this tile: the last one onto the next, the way this one's going.
        o = last(key2)
        leader = o
        if (o < 0) return Float.MAX_VALUE
        return m.edge + pos[o] - seen.half[o] - m.half - FOLLOW_GAP
    }

    /** The one [ahead] last found in the lane ahead, or -1, and the speed of whoever's ahead, 0 for nobody. */
    private var leader = -1
    private var leadV = 0f

    /** The least far on in chain [key], or -1 if nobody's in it. */
    private fun last(key: Int): Int {
        val keyOf = seen.keyOf
        var o = tail[slot(key)]
        while (o >= 0 && keyOf[o] != key) o = back[o]
        return o
    }

    /**
     * Whether [m], at the line of the crossing [next] from route tile [j], has
     * to wait for the crossing to clear: someone's on it, even partly, who
     * came from across its way, or from the other way when either of them
     * turns left, or the lane it leaves by is stopped on the crossing or too
     * close past it. A ring of queues that locks up waiting is undone by
     * [STILL_MOST].
     */
    private fun boxed(m: Mover, map: CityMap, j: Int, next: Int): Boolean {
        if (boxStamp[next] == frame) {
            val w = way(m.route[j], next)
            val ways = boxWays[next]
            val other = (w + 2) % 4
            if (ways and ((1 shl ((w + 1) % 4)) or (1 shl ((w + 3) % 4))) != 0) return true
            if (ways and (if (left(m, j + 1)) 1 shl other else 1 shl (4 + other)) != 0) return true
        }
        if (j + 2 >= m.n || m.tileUnder[j + 2]) return false
        val exit = m.route[j + 2]
        val out = way(next, exit)
        val on = last(key(m, next, out, map))
        if (on >= 0 && seen.stuck[on]) return true
        val o = last(key(m, exit, out, map))
        return o >= 0 && seen.stuck[o] && seen.pos[o] - seen.half[o] - FOLLOW_GAP < 2 * m.half
    }

    /**
     * Moves [m], number [k] in [movers], on by [dt] seconds to [time], fading
     * by [fadeDt] real seconds; false once it's at its end.
     */
    private fun move(k: Int, m: Mover, map: CityMap, dt: Float, fadeDt: Float, time: Double): Boolean {
        // Given up: it fades where it stands, still in the way, then goes.
        if (m.leaving) {
            m.fade -= fadeDt / FADE
            return m.fade > 0f
        }
        // An extra past its jam fades as it goes on.
        if (m.dist >= m.stop) {
            m.fade -= fadeDt / FADE
            if (m.fade <= 0f) return false
        } else if (m.fade < 1f) {
            m.fade = min(1f, m.fade + fadeDt / m.fadeIn)
        }
        if (m.shift > 0f) m.shift = max(0f, m.shift - fadeDt * SHIFT_BACK)
        val j = m.at
        if (m.heldAt != j + 1) {
            m.heldAt = j + 1
            m.held = -1.0
            m.cleared = false
            m.committed = false
        }
        // Pulled over for a service vehicle with its lights on: slow, then back out once it's by.
        val yielding = m.yieldAt >= 0.0 && time >= m.yieldAt && time - m.yieldAt < YIELD_HOLD
        m.pull = if (yielding) min(1f, m.pull + dt * PULL_RATE) else max(0f, m.pull - dt * PULL_RATE)
        val speed = (if (yielding) min(m.speed, YIELD_TILES) else m.speed) * pace
        val next = m.next
        val edge = m.edge
        val most = if (m.rides) ahead(k, m) else Float.MAX_VALUE
        // Vehicles and cyclists ease toward their speed, and brake in time for the line or the one ahead.
        var v = speed
        if (m.rides) {
            v = m.v
            v = if (v < speed) min(speed, v + ACCEL * dt) else max(speed, v - DECEL * dt)
            var room = most - m.dist
            room += leadV * leadV / (2 * DECEL)
            if (next >= 0) room = min(room, stopBy(m, map, j, next, time) - m.dist)
            if (room < Float.MAX_VALUE / 2) v = min(v, stopping(room, dt))
        }
        var d = m.dist + dt * v
        // Only near the next tile is there anything to stop for.
        if (next >= 0 && d > edge - m.half - BRAKE) {
            // Waiting short of a level crossing with a train on it, a bridge that's up or a crossing a tram or bus is on. One already past where it'd wait carries on through.
            val wait = edge - QUEUE_GAP - m.half
            if (m.rides && m.dist <= wait && (blocked[next] || transitAt[next] == frame && !m.nextUnder)) {
                d = min(d, wait)
            } else if (!m.cleared && !m.nextUnder) {
                // At the line: its front at the edge of the crossing, or a walker at the curb.
                val line = line(m)
                // Within BRAKE of the line on green: too close to stop if it turns amber.
                if (m.rides && !m.committed && m.held < 0f && m.dist > line - BRAKE && map.control[next] == Junction.LIGHTS &&
                    signal(next, m.tile % map.width == next % map.width, time) == LIGHT_GREEN
                ) m.committed = true
                // Crossing the line this frame, or braked to a stand just short of it.
                if (m.dist <= line && (d > line || m.dist >= line - AT_LINE) && waits(m, map, j, next, time)) {
                    d = max(m.dist, min(d, line))
                    if (m.held < 0f) m.held = time
                }
            } else if (m.rides && !m.nextUnder && map.control[next] == Junction.STOP) {
                // Let go at a stop sign but held short of the crossing, by the one ahead say: a walker who's stepped out since goes first.
                val line = line(m)
                if (m.dist <= line && d > line && walkers(m, j, next)) d = max(m.dist, line)
            }
        }
        if (d > most) d = max(m.dist, most)
        // No faster than it went, after anything that held it.
        if (m.rides) m.v = if (dt > 0f) min(v, (d - m.dist) / dt) else v
        m.stuck = d - m.dist < dt * speed * STUCK
        m.dist = d
        if (d >= m.length) return false
        // Held still too long, in a ring of queues that's locked up say: it fades and goes, which frees the rest.
        if (dt > 0f) {
            if (!m.stuck) m.still = -1.0
            else if (m.still < 0f || m.still > time) m.still = time
            else if (time - m.still > STILL_MOST) m.leaving = true
        }
        // Held in a queue that reaches back to where its lane comes onto the tile: nobody new sets off this way for a while.
        if (m.stuck && m.key >= 0 && d - m.from - m.half < PACKED_BACK) packedAt[m.key / 3] = time
        if (d >= m.segEnd) settle(m, map)
        // Gone at a road that's been taken up since last month.
        return !m.vehicle || m.hereUnder || map.road[m.tile].toInt() != 0
    }

    /**
     * Where [m], a vehicle or cyclist on route tile [j], would have to stand
     * for the crossing at [next] as things are now, so it can brake for it: a
     * little short of a level crossing that's shut, at its line if the lights
     * or a stop sign hold it or a roundabout's busy, or a long way on if
     * nothing does. Looks at what [waits] looks at without changing anything.
     */
    private fun stopBy(m: Mover, map: CityMap, j: Int, next: Int, time: Double): Float {
        val wait = m.edge - QUEUE_GAP - m.half
        if (m.dist <= wait && (blocked[next] || transitAt[next] == frame && !m.nextUnder)) return wait
        if (m.nextUnder) return Float.MAX_VALUE
        val line = line(m)
        if (m.dist > line || line - m.dist > LOOK_STOP) return Float.MAX_VALUE
        if (m.cleared) {
            return if (map.control[next] == Junction.STOP && walkers(m, j, next)) line else Float.MAX_VALUE
        }
        val holds = when (map.control[next]) {
            Junction.LIGHTS -> lightsHold(m, map, j, next, time)
            Junction.STOP -> true
            Junction.ROUNDABOUT -> roundaboutBusy(m, next, j, time)
            else -> false
        }
        return if (holds) line else Float.MAX_VALUE
    }

    /** How fast [m] can go this [dt] and still stop within [room] tiles, braking at [DECEL]. */
    private fun stopping(room: Float, dt: Float): Float {
        if (room <= 0f) return 0f
        return DECEL * (sqrt(dt * dt + 2 * room / DECEL) - dt)
    }

    /** Whether the lights at [next] hold [m], a vehicle or cyclist coming from route tile [j], at [time]. */
    private fun lightsHold(m: Mover, map: CityMap, j: Int, next: Int, time: Double): Boolean {
        val vertical = m.route[j] % map.width == next % map.width
        return when (signal(next, vertical, time)) {
            LIGHT_GREEN -> boxed(m, map, j, next)
            LIGHT_AMBER -> m.held >= 0f || !m.committed || boxed(m, map, j, next)
            else -> true
        }
    }

    /** Whether someone's going round the roundabout at [next] ahead of [m] from the road to its left, and it's not waited too long for them. */
    private fun roundaboutBusy(m: Mover, next: Int, j: Int, time: Double): Boolean {
        val key = (next * 4 + (way(m.route[j], next) + 1) % 4) * 3
        return (m.held < 0f || time - m.held < ROUND_MOST) && (anyIn(key) || anyIn(key + 1) || anyIn(key + 2))
    }

    /**
     * Whether [m], on route tile [j] and about to cross its line onto the
     * crossing at [next], has to wait there at [time]. Lights go by the way
     * it comes in, whichever way it turns; on amber it stops unless it was
     * already within [BRAKE] of the line on green. At a stop sign it waits a
     * moment, then goes once those there before it have and no walker's in
     * its way; a walker waits for vehicles there before it and on the
     * crossing. At a roundabout it gives way to those already on it from the
     * road to its left, but not for ever.
     */
    private fun waits(m: Mover, map: CityMap, j: Int, next: Int, time: Double): Boolean {
        when (map.control[next]) {
            Junction.LIGHTS -> {
                if (!m.rides) {
                    // Walkers cross on green only.
                    val vertical = m.route[j] % map.width == next % map.width
                    return signal(next, vertical, time) != LIGHT_GREEN
                }
                return lightsHold(m, map, j, next, time)
            }
            Junction.STOP -> {
                if (!m.rides) {
                    // It waits while a vehicle's on the crossing, and for those at the line before it, unless they've waited so long they must be locked in.
                    val since = if (m.held < 0f) time else m.held
                    val before = firstStamp[next] == frame && firstAt[next] < since && time - firstAt[next] < WALK_MOST
                    if (boxStamp[next] == frame && boxWays[next] != 0 || before) return true
                    // Out on it at once, so traffic deciding later this frame sees it.
                    markWalk(next, walkWay(m, j + 1))
                    m.cleared = true
                    return false
                }
                if (m.held < 0f) return true
                val free = freeAt[next]
                // A clock that's gone back, after loading say, leaves it free.
                val clear = free <= time || free > time + CROSS_GAP
                val first = firstStamp[next] != frame || m.held <= firstAt[next]
                if (time - m.held < STOP_WAIT || !clear || !first || boxed(m, map, j, next) || walkers(m, j, next)) return true
                freeAt[next] = time + CROSS_GAP
                // On it at once, so walkers deciding later this frame see it.
                mark(next, way(m.route[j], next), left(m, j + 1))
                m.cleared = true
                return false
            }
            Junction.ROUNDABOUT -> {
                if (!m.rides) return false
                // Those on it from the road to its left, going round ahead of it, in any lane.
                val on = roundaboutBusy(m, next, j, time)
                if (!on) m.cleared = true
                return on
            }
            else -> return false
        }
    }

    /** Where [m] waits for the next tile: its front at the edge of it, or a walker at the curb. */
    private fun line(m: Mover) = if (m.rides) m.edge - m.half else m.edge - CURB_GAP

    /**
     * Starts a trip picked from [sample] by weight at [time], at its start or,
     * if [partway], somewhere along it; or if [jam], an extra picked by how
     * far over capacity its way is, fading in on a tile that's over.
     */
    private fun spawn(sample: TripSample, map: CityMap, time: Double, partway: Boolean, jam: Boolean = false): Boolean {
        val mid = partway || jam
        repeat(if (jam) JAM_TRIES else TRIES) {
            val r = if (jam) pickJam((next() * jamTotal).toLong().coerceIn(0L, jamTotal - 1), sample.size) else pickKept(sample)
            if (r < 0) return@repeat
            if (jam && !jamStretch(sample, r, map, time)) return@repeat
            val into = if (spare.isEmpty()) Mover() else spare.removeAt(spare.size - 1)
            if (!build(sample, r, map, (state ushr 32).toInt(), into)) {
                spare.add(into)
                return@repeat
            }
            into.jam = jam
            into.stopAt = Int.MAX_VALUE
            into.stop = Float.MAX_VALUE
            if (jam && !intoJam(into)) {
                spare.add(into)
                return@repeat
            }
            if (partway) into.dist = next().toFloat() * into.length
            settle(into, map)
            // Not on a crossing it'd have stopped or given way at: back on the tile before it.
            if (mid && into.at > 0 && controlled(into, map)) {
                into.dist = max(0f, into.enter[into.at] - LINE_SLACK)
                into.seg = 0
                into.at = -1
                settle(into, map)
            }
            // Not past the line of a crossing it'd stop at, so it still stops there: back at the line.
            if (mid && into.next >= 0 && !into.nextUnder && map.control[into.next] != Junction.NONE && into.dist > line(into)) {
                into.dist = max(0f, line(into))
                into.seg = 0
                into.at = -1
                settle(into, map)
            }
            // Nor setting off from the curb on such a crossing, which it'd then ignore: another trip instead.
            if (controlled(into, map)) {
                spare.add(into)
                return@repeat
            }
            // Not on top of one already there, at the back of a queue say: another trip instead.
            // Nor into a queue ahead of it that's backed up, so a jam fills no faster than the lights clear it; an extra's own stretch was looked at before.
            if (into.chainKey >= 0 && crowded(into, map) || into.rides && !jam && packed(into, time)) {
                spare.add(into)
                return@repeat
            }
            // Fading in where it pulls out from a stand, or over a second at speed when the map fills.
            into.fade = if (partway && !fillFades) 1f else 0f
            into.fadeIn = if (partway) FILL_FADE else FADE
            into.v = if (mid) into.speed * pace else 0f
            into.shift = 0f
            into.yieldAt = -1.0
            into.pull = 0f
            into.leaving = false
            movers.add(into)
            if (jam) jams++
            note(seen, movers.size - 1, into, map)
            if (into.chainKey >= 0 && chainedAt == frame) chain(movers.size - 1)
            return true
        }
        return false
    }

    /**
     * A route from [sample] by weight, a walker's or cyclist's kept only as
     * often as [walkKeep] and [bikeKeep] say; -1 if none was kept.
     */
    private fun pickKept(sample: TripSample): Int {
        val total = sample.totalWeight
        repeat(KIND_TRIES) {
            val r = sample.pick((next() * total).toLong().coerceIn(0L, total - 1))
            val keep = when (sample.kind(r)) {
                TripSample.WALKER -> walkKeep
                TripSample.CYCLIST -> bikeKeep
                else -> 1f
            }
            if (keep >= 1f || next() < keep) return r
        }
        return -1
    }

    /** Whether [m] is on a crossing with lights, stop signs or a roundabout. */
    private fun controlled(m: Mover, map: CityMap): Boolean {
        val control = map.control[m.tile]
        return !m.hereUnder && (signed(control) || control == Junction.ROUNDABOUT)
    }

    /** Whether a queue on the way ahead of [m] has reached back over a whole tile in the last [PACKED_HOLD] seconds before [time]. */
    private fun packed(m: Mover, time: Double): Boolean {
        val route = m.route
        for (j in max(0, m.at) until m.n) {
            if (m.tileUnder[j]) continue
            val w = if (j > 0) way(route[j - 1], route[j]) else way(route[0], route[1])
            val at = packedAt[route[j] * 4 + w]
            // A clock that's gone back, after loading say, leaves it clear.
            if (at <= time && time - at < PACKED_HOLD) return true
        }
        return false
    }

    /** Whether one of [movers] is where [m] would be in its lane, from the chains as they are after this frame's moves. */
    private fun crowded(m: Mover, map: CityMap): Boolean {
        chainNow()
        val p = m.chainPos
        val key = m.chainKey
        // A tram, bus or service vehicle there, or reaching onto its tile from the one before or after.
        if (otherCount > 0) {
            val room = m.half + FOLLOW_GAP
            if (otherNear(key, p, room, 0f)) return true
            if (m.nextKey >= 0 && otherNear(m.nextKey, p, room, m.edge - m.dist + p)) return true
            val j = m.at
            if (j > 0 && !m.tileUnder[j - 1]) {
                val prev = m.route[j - 1]
                val came = key(m, prev, if (j > 1) way(m.route[j - 2], prev) else way(prev, m.tile), map)
                if (otherNear(came, p, room, -1f)) return true
            }
        }
        val keyOf = seen.keyOf
        var o = head[slot(key)]
        while (o >= 0) {
            if (keyOf[o] == key && abs(seen.pos[o] - p) < seen.half[o] + m.half + FOLLOW_GAP) return true
            o = link[o]
        }
        return false
    }

    /**
     * Route [r]'s way across the map, into [m]: through each tile's middle,
     * kept to its lane or pavement, round each turn in a quarter circle, out
     * from the curb by a lot at its start and in to one at its end. False if
     * it can't be driven now, a road on it shut for works say.
     */
    private fun build(sample: TripSample, r: Int, map: CityMap, seed: Int, m: Mover): Boolean {
        val kind = sample.kind(r)
        val w = map.width
        // Only up to the first jump between tiles that don't touch, on a ferry say.
        var n = sample.length(r)
        for (j in 1 until n) {
            val a = sample.tile(r, j - 1)
            val b = sample.tile(r, j)
            if (abs(a % w - b % w) + abs(a / w - b / w) != 1) {
                n = j
                break
            }
        }
        if (n < 2) return false
        val vehicle = kind == TripSample.CAR || kind == TripSample.TRUCK
        if (vehicle) for (j in 0 until n) if (!sample.under(r, j) && map.closed(sample.tile(r, j))) return false
        if (m.route.size < n) {
            m.route = IntArray(n)
            m.enter = FloatArray(n)
            m.tileUnder = BooleanArray(n)
        }
        val route = m.route
        for (j in 0 until n) {
            route[j] = sample.tile(r, j)
            m.tileUnder[j] = sample.under(r, j)
        }
        var first = 0
        var last = n - 1
        if (vehicle) {
            while (first < n && !(sample.under(r, first) || map.road[route[first]].toInt() != 0)) first++
            while (last > first && !(sample.under(r, last) || map.road[route[last]].toInt() != 0)) last--
            if (first >= n) return false
        }
        // Which side it keeps to: a walker either pavement, a vehicle either lane of a one-way road.
        val left = (seed ushr 7 and 1) == 0
        if (sideAt.size < n) sideAt = FloatArray(n)
        for (j in 0 until n) sideAt[j] = when (kind) {
            TripSample.WALKER -> if (left) -PAVEMENT else PAVEMENT
            TripSample.CYCLIST -> KERB
            else -> if (left && map.roadHeading[route[j]].toInt() != 0) -LANE else LANE
        }
        val cap = n * (2 * ARC + 3) + 2 * PULL + 4
        if (px.size < cap) {
            px = FloatArray(cap)
            py = FloatArray(cap)
            pStep = IntArray(cap)
        }
        count = 0
        bSample = sample
        bMap = map
        bRoute = route
        bFirst = first
        bLast = last
        bW = w
        bEdge = if (kind == TripSample.WALKER) LOT_EDGE else KERB_EDGE
        for (j in first..last) {
            val prev = if (j > 0) route[j - 1] else -1
            val next = if (j < n - 1) route[j + 1] else -1
            val out = if (j == 0 && first < last) lot(r, j, next, ahead = true) else -1
            val into = if (j == n - 1 && last > first) lot(r, j, prev, ahead = false) else -1
            if (out >= 0) {
                pull(j, -1, next, PULL_TO, out, inward = false)
                continue
            }
            if (into >= 0) {
                add(prev, j, -1, 0f)
                pull(j, prev, -1, 1f - PULL_TO, into, inward = true)
                continue
            }
            // From the middle of the route's first tile to the middle of its last, or from and to the curb by a lot.
            val from = if (j == 0) 0.5f else 0f
            val to = if (j == n - 1) 0.5f else 1f
            if (kind != TripSample.WALKER && prev >= 0 && next >= 0 && map.control[route[j]] == Junction.ROUNDABOUT && !sample.under(r, j)) {
                ring(j, prev, next)
            } else if (prev >= 0 && prev == next) {
                // Turning back: in to the middle, round a small loop to the other side, and out the way it came.
                add(prev, j, next, 0f)
                val s = sideAt[j]
                val cx = route[j] % w + 0.5f
                val cy = route[j] / w + 0.5f
                val h = atan2((route[j] / w - prev / w).toFloat(), (route[j] % w - prev % w).toFloat())
                val a0 = atan2(s * cos(h), -s * sin(h))
                val sweep = if (s > 0f) -PI.toFloat() else PI.toFloat()
                for (k in 0..2 * ARC) {
                    val a = a0 + sweep * k / (2 * ARC)
                    put(cx + abs(s) * cos(a), cy + abs(s) * sin(a), j)
                }
                if (j == last) add(prev, j, next, 1f)
            } else if (prev >= 0 && next >= 0 && next - route[j] != route[j] - prev) {
                for (k in 0 until ARC) add(prev, j, next, k / ARC.toFloat())
                if (j == last) add(prev, j, next, 1f)
            } else {
                add(prev, j, next, from)
                // Halfway too where its lane changes, so it moves across over the tiles either side.
                if (j > first && sideAt[j - 1] != sideAt[j] || j < last && sideAt[j + 1] != sideAt[j]) add(prev, j, next, 0.5f)
                if (j == last) add(prev, j, next, to)
            }
        }
        bSample = null
        bMap = null
        if (count < 2) return false
        if (m.xs.size < count) {
            m.xs = FloatArray(count)
            m.ys = FloatArray(count)
            m.along = FloatArray(count)
            m.heading = FloatArray(count - 1)
            m.step = IntArray(count - 1)
            m.under = BooleanArray(count - 1)
        }
        val along = m.along
        along[0] = 0f
        for (s in 0 until count) {
            m.xs[s] = px[s]
            m.ys[s] = py[s]
        }
        for (s in 0 until count - 1) {
            val dx = px[s + 1] - px[s]
            val dy = py[s + 1] - py[s]
            along[s + 1] = along[s] + sqrt(dx * dx + dy * dy)
            m.heading[s] = atan2(dy, dx) * 180f / PI.toFloat()
            m.step[s] = pStep[s]
            m.under[s] = sample.under(r, pStep[s])
        }
        // Each tile starts at its first point; one with none starts where the tile before did.
        val enter = m.enter
        enter.fill(-1f, 0, n)
        enter[0] = 0f
        for (s in 1 until count) if (pStep[s] != pStep[s - 1]) enter[pStep[s]] = along[s]
        for (j in 1 until n) if (enter[j] < enter[j - 1]) enter[j] = enter[j - 1]
        m.kind = kind
        m.seed = seed
        m.sample = sample
        m.r = r
        m.left = left
        m.n = n
        m.count = count
        m.dist = 0f
        m.seg = 0
        m.heldAt = -1
        m.held = -1.0
        m.cleared = false
        m.committed = false
        m.stuck = false
        m.still = -1.0
        m.at = -1
        m.half = halfLength(kind)
        return true
    }

    /** Across a tile it moves from halfway between its side and the last tile's to halfway to the next's, so a change of lane is smooth. */
    private fun side(j: Int, u: Float): Float {
        val here = sideAt[j]
        return if (u < 0.5f) {
            val edge = if (j > bFirst) (sideAt[j - 1] + here) / 2 else here
            edge + (here - edge) * u * 2
        } else {
            val edge = if (j < bLast) (here + sideAt[j + 1]) / 2 else here
            here + (edge - here) * (u - 0.5f) * 2
        }
    }

    /**
     * Round the roundabout on route tile [j], from [prev] to [next]: in along
     * its lane to the ring, anticlockwise round the island, since traffic
     * keeps right, and out along its lane. Turning back goes most of the way round.
     */
    private fun ring(j: Int, prev: Int, next: Int) {
        val w = bW
        val here = bRoute[j]
        val cx = here % w + 0.5f
        val cy = here / w + 0.5f
        // In and out on the side the tiles either side end on, so there's no jump.
        val sIn = side(j, 0f)
        val sOut = side(j, 1f)
        // The way in and out, and right of each: (-y, x) with y down the map.
        val ix = (here % w - prev % w).toFloat()
        val iy = (here / w - prev / w).toFloat()
        val ox = (next % w - here % w).toFloat()
        val oy = (next / w - here / w).toFloat()
        put(cx - ix * 0.5f - iy * sIn, cy - iy * 0.5f + ix * sIn, j)
        ringInto(prev, here, next, w, sideAt[j], spot)
        val radius = spot[0]
        val from = spot[1]
        val sweep = spot[2]
        val points = max(2, ceil(-sweep / (PI.toFloat() / 2) * ARC).toInt())
        for (k in 0..points) {
            val a = from + sweep * k / points
            put(cx + radius * cos(a), cy + radius * sin(a), j)
        }
        put(cx + ox * 0.5f - oy * sOut, cy + oy * 0.5f + ox * sOut, j)
    }

    /** Adds a point unless it's where the last one is. */
    private fun put(x: Float, y: Float, j: Int) {
        if (count > 0 && abs(px[count - 1] - x) < 1e-4f && abs(py[count - 1] - y) < 1e-4f) return
        px[count] = x
        py[count] = y
        pStep[count] = j
        count++
    }

    private fun add(prev: Int, j: Int, next: Int, u: Float) {
        pointThroughInto(prev, bRoute[j], next, u, bW, side(j, u), spot)
        put(spot[0], spot[1], j)
    }

    /**
     * The side of tile [j] with a building on it, away from [other], as a
     * step across packed by [pack]: its own side first so it doesn't cross
     * the road, then north, east, south and west; -1 if none.
     */
    private fun lot(r: Int, j: Int, other: Int, ahead: Boolean): Int {
        if (bSample!!.under(r, j)) return -1
        val w = bW
        val x = bRoute[j] % w
        val y = bRoute[j] / w
        val dx = if (ahead) other % w - x else x - other % w
        val dy = if (ahead) other / w - y else y - other / w
        val keep = if (sideAt[j] < 0f) -1 else 1
        if (building(x, y, -dy * keep, dx * keep, other)) return pack(-dy * keep, dx * keep)
        for (h in 0 until 4) if (building(x, y, LOT_DX[h], LOT_DY[h], other)) return pack(LOT_DX[h], LOT_DY[h])
        return -1
    }

    private fun building(x: Int, y: Int, sx: Int, sy: Int, other: Int): Boolean {
        val map = bMap!!
        val nx = x + sx
        val ny = y + sy
        if (!map.inside(nx, ny)) return false
        val i = map.index(nx, ny)
        return i != other && map.road[i].toInt() == 0 && map.building[i] != 0
    }

    private fun pack(sx: Int, sy: Int) = (sx + 1) * 3 + sy + 1

    /** From the curb on the [toward] ([pack]ed) side of tile [j] to its lane at [u] along it, or back if [inward], the swing across eased. */
    private fun pull(j: Int, prev: Int, next: Int, u: Float, toward: Int, inward: Boolean) {
        val w = bW
        val here = bRoute[j]
        val cx = here % w + 0.5f
        val cy = here / w + 0.5f
        val other = if (next >= 0) next else prev
        val dx = (if (next >= 0) other % w - here % w else here % w - other % w).toFloat()
        val dy = (if (next >= 0) other / w - here / w else here / w - other / w).toFloat()
        pointThroughInto(prev, here, next, u, w, side(j, u), spot)
        val lx = spot[0]
        val ly = spot[1]
        val edge = if (bEdge == KERB_EDGE && bMap!!.road[here] == DIRT_ID) DIRT_EDGE else bEdge
        val kx = (toward / 3 - 1) * edge
        val ky = (toward % 3 - 1) * edge
        // Along the way and across it, to the right.
        val fk = kx * dx + ky * dy
        val sk = -kx * dy + ky * dx
        val fl = (lx - cx) * dx + (ly - cy) * dy
        val sl = -(lx - cx) * dy + (ly - cy) * dx
        for (k in 0..PULL) {
            val f = (if (inward) PULL - k else k) / PULL.toFloat()
            val fa = fk + (fl - fk) * f
            val sa = sk + (sl - sk) * ease(f)
            put(cx + fa * dx - sa * dy, cy + fa * dy + sa * dx, j)
        }
    }

    /** Each mover on screen where it is now, as it looked in [year], its lights into [night] if it's dark. */
    fun DrawScope.draw(map: CityMap, camera: Camera, year: Int, behind: (Float, Float) -> Boolean = { _, _ -> false }, night: NightLights? = null) {
        val t = camera.tilePx
        if (t < MIN_VEHICLE_PX) return
        val topLeft = camera.screenToTile(Offset.Zero, size)
        val bottomRight = camera.screenToTile(Offset(size.width, size.height), size)
        for (k in 0 until movers.size) {
            val m = movers[k]
            if (m.count < 2) continue
            // Where it's drawn, a little on from where it is if it's easing back to a line.
            val at = min(m.dist + m.shift, m.length)
            var s = m.seg
            while (s < m.segs - 1 && m.along[s + 1] <= at) s++
            if (m.under[s]) continue
            if (!m.vehicle && t < MIN_PEOPLE_PX) continue
            val a = m.along[s]
            val span = m.along[s + 1] - a
            val u = if (span > 0f) ((at - a) / span).coerceIn(0f, 1f) else 0f
            var cx = m.xs[s] + (m.xs[s + 1] - m.xs[s]) * u
            var cy = m.ys[s] + (m.ys[s + 1] - m.ys[s]) * u
            if (m.pull > 0f) {
                // Over toward the curb, on its right.
                val h = m.heading[s] * PI.toFloat() / 180f
                val off = ease(m.pull) * PULL_SIDE
                cx -= sin(h) * off
                cy += cos(h) * off
            }
            if (cx < topLeft.x - 1 || cx > bottomRight.x + 1 || cy < topLeft.y - 1 || cy > bottomRight.y + 1) continue
            if (behind(cx, cy)) continue
            val spot = camera.tileToScreen(cx, cy, size)
            // Fading out over the last of its way.
            val alpha = m.fade * ((m.length - m.dist) / ARRIVE_FADE).coerceIn(0f, 1f)
            if (m.kind == TripSample.WALKER) {
                person(spot, t, year, m.seed, alpha)
                continue
            }
            val heading = headingAt(m, at, s, cx, cy)
            if (m.kind == TripSample.CYCLIST) {
                rider(spot, t, heading, year, m.seed, alpha)
            } else {
                roadVehicle(spot, t, heading, year, m.seed, truck = m.kind == TripSample.TRUCK, alpha = alpha)
                if (night != null) roadVehicleLights(night, cx, cy, spot, t, heading, year, m.seed, truck = m.kind == TripSample.TRUCK, alpha = alpha)
            }
        }
    }

    /**
     * Which way [m], drawn [d] tiles along its way on stretch [seg] at [cx],
     * [cy], faces: toward the point [LOOK_AHEAD] tiles on, so it turns
     * smoothly round the points of a bend. Its stretch's own heading right at
     * the end of its way.
     */
    private fun headingAt(m: Mover, d: Float, seg: Int, cx: Float, cy: Float): Float {
        val target = min(d + LOOK_AHEAD, m.length)
        var e = seg
        while (e < m.segs - 1 && m.along[e + 1] <= target) e++
        val a = m.along[e]
        val span = m.along[e + 1] - a
        val v = if (span > 0f) ((target - a) / span).coerceIn(0f, 1f) else 0f
        val dx = m.xs[e] + (m.xs[e + 1] - m.xs[e]) * v - cx
        val dy = m.ys[e] + (m.ys[e + 1] - m.ys[e]) * v - cy
        if (dx * dx + dy * dy < LOOK_LEAST * LOOK_LEAST) return m.heading[seg]
        return atan2(dy, dx) * 180f / PI.toFloat()
    }

    /** From 0 up to 1, from this view's own generator, which leaves the sim's alone. */
    private fun next(): Double {
        state = state xor (state shl 13)
        state = state xor (state ushr 7)
        state = state xor (state shl 17)
        return (state ushr 11).toDouble() / (1L shl 53).toDouble()
    }
}

/** The map area [Graphics.movers] is for, 128 tiles square. */
private const val AREA = 128L * 128L

/** At most one mover for so many of last month's trips, so a small town isn't crowded. */
private const val TRIPS_EACH = 5L

/** Seconds at normal speed for a town's worth of movers to set off, so they don't all go at once. */
private const val SPREAD = 4f

/** Routes tried before giving up on starting a mover this time, fewer for an extra, as there are many of them due each second. */
private const val TRIES = 4
private const val JAM_TRIES = 2

/** Picks a try makes for a route whose walker or cyclist is kept. */
private const val KIND_TRIES = 4

/**
 * How busy the roads are by the hour, 0 to 1, from midnight: quiet from 2 to
 * 5, the most near 8 and 17. And the share of walkers kept by the hour,
 * the most at midday.
 */
private val TRAFFIC_BY_HOUR = floatArrayOf(
    0.35f, 0.25f, 0.2f, 0.2f, 0.2f, 0.25f, 0.45f, 0.8f, 1f, 0.85f, 0.7f, 0.7f,
    0.75f, 0.7f, 0.7f, 0.8f, 0.95f, 1f, 0.85f, 0.65f, 0.55f, 0.5f, 0.45f, 0.4f,
)
private val WALKERS_BY_HOUR = floatArrayOf(
    0.3f, 0.25f, 0.2f, 0.2f, 0.2f, 0.25f, 0.4f, 0.55f, 0.6f, 0.65f, 0.75f, 0.9f,
    1f, 1f, 0.9f, 0.75f, 0.65f, 0.65f, 0.6f, 0.55f, 0.5f, 0.45f, 0.4f, 0.35f,
)

/** [table], one value an hour from midnight, at [hour], between the hours in a straight line. */
internal fun byHour(table: FloatArray, hour: Float): Float {
    val h = hour.mod(24f)
    val a = h.toInt().coerceIn(0, 23)
    val u = h - a
    return table[a] + (table[(a + 1) % 24] - table[a]) * u
}

/** In rain or snow: how fast everyone goes, and the share of walkers and cyclists kept. */
private const val WET_PACE = 0.85f
private const val WET_WALKERS = 0.5f

/**
 * The longest step a mover takes in one frame, in seconds, so a clock that
 * jumps doesn't send it on. Over the frame loop's own cap at the fastest
 * pace, so it keeps up with the lights.
 */
private const val MAX_STEP = 0.4f

/** Tiles a second: a vehicle on a clear road, as [drawVehicles] has them, on foot and cycling. */
private const val ROAD_TILES = 0.5f
private const val WALK_TILES = 0.12f
private const val BIKE_TILES = 0.3f

/**
 * How far right of the middle each keeps, in tiles: a vehicle in its lane
 * and a cyclist at the curb as [drawVehicles] and the pavements have them,
 * and a walker on the pavement, either side.
 */
private const val LANE = 0.15f
private const val KERB = 0.25f
private const val PAVEMENT = 0.35f

/** Points round a quarter turn. */
private const val ARC = 6

/** Points pulling out from the curb or in to it, and how far along the first or last tile it's in its lane. */
private const val PULL = 6
private const val PULL_TO = 0.8f

/** How far from a tile's middle a vehicle stops at the curb, and a walker leaves or reaches the lot, in tiles. */
private const val KERB_EDGE = 0.32f
private const val LOT_EDGE = 0.5f

/** On dirt roads, which have a verge by the walkers, the curb point is closer in. */
private const val DIRT_EDGE = 0.24f
private val DIRT_ID = RoadType.DIRT.id

/** North, east, south and west, the order a tile's sides are looked at for a lot. */
private val LOT_DX = intArrayOf(0, 1, 0, -1)
private val LOT_DY = intArrayOf(-1, 0, 1, 0)

/**
 * Extras for jams: over how much congestion a road counts as over capacity,
 * what's added to each tile's overload and how much overload each one is
 * for, both lanes counted, so a lane gets one for every 96 over. They take
 * up at most a third of all movers, and each goes on for so many tiles past
 * where it starts, the most while it's still in the jam.
 */
private const val JAM_OVER = 128
private const val JAM_ROUND = 16
private const val JAM_EACH = 96
private const val JAM_SHARE = 3
private const val JAM_MIN = 2
private const val JAM_RUN = 6

/** Movers set off part-way along their trips in one frame when the map fills. */
private const val FILL_EACH_FRAME = 300

/** Spawns in a row that find no route before filling the map gives up on this sample. */
private const val FILL_FAILS = 8

/** Movers kept back to set off again. */
private const val SPARE = 64

/** How far short of a level crossing the first vehicle's front waits, in tiles. */
private const val QUEUE_GAP = 0.12f

/** The room left between one in a queue and the one ahead, and how far short of the crossing a walker waits at the curb, in tiles. */
private const val FOLLOW_GAP = 0.06f
private const val CURB_GAP = 0.02f

/** Half the length of each kind, in tiles: a cart or car, a lorry and a bicycle. */
private fun halfLength(kind: Int) = when (kind) {
    TripSample.TRUCK -> 0.2f
    TripSample.CYCLIST -> 0.09f
    TripSample.WALKER -> 0.05f
    else -> 0.14f
}

/** How far past its line in tiles one held there can be and not count as on the crossing, as Float sums put it a hair over. */
private const val LINE_SLACK = 1e-3f

/** On amber, one this close to the line in tiles goes on through. */
private const val BRAKE = 0.15f

/** The share of its speed below which one counts as stopped, and the longest it stays stopped before leaving the map, in seconds. */
private const val STUCK = 0.5f
private const val STILL_MOST = 25f

/**
 * Pulling over for a service vehicle with its lights on: how long one stays
 * over after it was last asked, in seconds, how fast it gets over and back,
 * in shares a second, how far over it goes, in tiles, how fast it creeps on
 * meanwhile, in tiles a second, and how far behind the service vehicle's
 * middle one still pulls over, in tiles.
 */
private const val YIELD_HOLD = 1f
private const val PULL_RATE = 1.5f
private const val PULL_SIDE = 0.1f
private const val YIELD_TILES = 0.08f
private const val YIELD_BEHIND = 0.5f

/** Real seconds to fade in on setting off from the curb, and out on giving up. */
private const val FADE = 0.5f

/** Real seconds for the map's traffic to fade in when it fills, after loading say. */
internal const val FILL_FADE = 1f

/**
 * How fast a vehicle or cyclist picks up speed and brakes, in tiles a second
 * each second on the travel clock: about a second to get going, and a stop
 * from full speed in a tenth of a tile.
 */
private const val ACCEL = 0.6f
private const val DECEL = 1.2f

/** How close to its line in tiles one braked to a stand counts as at it, and how far ahead of the line it starts to look at what's there. */
private const val AT_LINE = 0.01f
private const val LOOK_STOP = 0.6f

/** How fast one put back at a line eases back to it on screen, in tiles a real second. */
private const val SHIFT_BACK = 0.5f

/** Tiles from the end of its way over which one fades out on arriving. */
private const val ARRIVE_FADE = 0.3f

/** How far ahead along its way one faces, in tiles, and the least of that to go by before it's the stretch's own heading. */
private const val LOOK_AHEAD = 0.1f
private const val LOOK_LEAST = 0.02f

/**
 * A queue whose last one is held this close to where its lane comes onto the
 * tile, in tiles, has filled the tile; for so many seconds after, no trip
 * sets off through it.
 */
private const val PACKED_BACK = 0.3f
private const val PACKED_HOLD = 5f

/** Seconds at a stop sign before going, and after one goes before the next can. */
private const val STOP_WAIT = 1f
private const val CROSS_GAP = 0.8f

/** How much faster walkers go over a crossing with stop signs, and the last share of their way across it that's back on the pavement. */
private const val WALK_BRISK = 2f
private const val ROAD_FROM = 0.3f

/** A walker at a stop sign gives way to a vehicle that got there first, unless that vehicle's been held there this long, in seconds. */
private const val WALK_MOST = 10f

/** How far out from a roundabout's middle traffic goes round, in tiles, past the island, plus how far right it keeps. */
private const val RING = 0.2f

/**
 * Round the roundabout on tile [here] from [prev] to [next], keeping [side]
 * tiles right of the way, into [out]: the ring's radius, the angle it comes
 * onto the ring at and the sweep round to where it leaves, in radians,
 * negative since it goes anticlockwise, as traffic keeps right. Turning back
 * goes most of the way round.
 */
internal fun ringInto(prev: Int, here: Int, next: Int, width: Int, side: Float, out: FloatArray) {
    val radius = RING + abs(side)
    val reach = sqrt(radius * radius - side * side)
    val ix = (here % width - prev % width).toFloat()
    val iy = (here / width - prev / width).toFloat()
    val ox = (next % width - here % width).toFloat()
    val oy = (next / width - here / width).toFloat()
    val from = atan2(-iy * reach + ix * side, -ix * reach - iy * side)
    val to = atan2(oy * reach + ox * side, ox * reach - oy * side)
    // Anticlockwise on the map is the angle going down, with y down.
    var sweep = to - from
    while (sweep >= 0f) sweep -= 2 * PI.toFloat()
    while (sweep < -2 * PI.toFloat()) sweep += 2 * PI.toFloat()
    out[0] = radius
    out[1] = from
    out[2] = sweep
}

/**
 * As [pointThroughInto], for a roundabout on tile [here]: [u] of the way
 * along, by length, from the edge by [prev] in along its lane, round the
 * ring as [ringInto] has it and out to the edge by [next], into [out] as x,
 * y and heading in degrees.
 */
internal fun pointRoundInto(prev: Int, here: Int, next: Int, u: Float, width: Int, side: Float, out: FloatArray) {
    ringInto(prev, here, next, width, side, out)
    val radius = out[0]
    val from = out[1]
    val sweep = out[2]
    val cx = here % width + 0.5f
    val cy = here / width + 0.5f
    val ix = (here % width - prev % width).toFloat()
    val iy = (here / width - prev / width).toFloat()
    val ox = (next % width - here % width).toFloat()
    val oy = (next / width - here / width).toFloat()
    // In from the edge to the ring, round it, and out from the ring to the edge.
    val inX = cx - ix * 0.5f - iy * side
    val inY = cy - iy * 0.5f + ix * side
    val onX = cx + radius * cos(from)
    val onY = cy + radius * sin(from)
    val offX = cx + radius * cos(from + sweep)
    val offY = cy + radius * sin(from + sweep)
    val outX = cx + ox * 0.5f - oy * side
    val outY = cy + oy * 0.5f + ox * side
    val a = sqrt((onX - inX) * (onX - inX) + (onY - inY) * (onY - inY))
    val b = -sweep * radius
    val c = sqrt((outX - offX) * (outX - offX) + (outY - offY) * (outY - offY))
    var d = u.coerceIn(0f, 1f) * (a + b + c)
    if (d < a) {
        val f = if (a > 0f) d / a else 0f
        out[0] = inX + (onX - inX) * f
        out[1] = inY + (onY - inY) * f
        out[2] = atan2(onY - inY, onX - inX) * 180f / PI.toFloat()
        return
    }
    d -= a
    if (d < b) {
        val angle = from + sweep * (d / b)
        out[0] = cx + radius * cos(angle)
        out[1] = cy + radius * sin(angle)
        // Going anticlockwise, the way runs a quarter turn back from the radius.
        out[2] = (angle - PI.toFloat() / 2) * 180f / PI.toFloat()
        return
    }
    d -= b
    val f = if (c > 0f) (d / c).coerceAtMost(1f) else 1f
    out[0] = offX + (outX - offX) * f
    out[1] = offY + (outY - offY) * f
    out[2] = atan2(outY - offY, outX - offX) * 180f / PI.toFloat()
}

/** Speed round a roundabout, as a share of the road's, and the longest wait to get on it in seconds. */
private const val ROUND_SLOW = 0.6f
private const val ROUND_MOST = 2f

/** Too small to see below these. */
private const val MIN_VEHICLE_PX = 12f
private const val MIN_PEOPLE_PX = 20f

/** Which way it is from tile [a] to the next tile [b]: 0 north, 1 east, 2 south, 3 west. */
private fun way(a: Int, b: Int): Int {
    val d = b - a
    return when {
        d == 1 -> 1
        d == -1 -> 3
        d > 0 -> 2
        else -> 0
    }
}
