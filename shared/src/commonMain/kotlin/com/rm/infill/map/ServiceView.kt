package com.rm.infill.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.toArgb
import com.rm.infill.sim.Balance
import com.rm.infill.sim.Callout
import com.rm.infill.sim.CalloutKind
import com.rm.infill.sim.CityMap
import com.rm.infill.sim.Junction
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The service vehicles out on the roads: each callout from the sim is driven
 * once, along its route and through its stops, then it's gone. Each eases
 * into and out of its stops, and fades in as it sets off and out as it gets
 * back. Without its lights on it stops at lights and queues in traffic; with
 * them it goes down the middle of the road, the cars ahead pull over for it,
 * and it goes through red lights slowly. Kept for the life of the map view;
 * moved on by the travel clock, so they stop when the game's paused.
 */
internal class ServiceTrips {
    private class Trip(val c: Callout) {
        /** Where it is along the route, in tiles from the start. */
        var pos = 0f
        var wait = 0f
        /** How fast it's going now, in tiles a second. */
        var v = 0f
        /** The next of its stops. */
        var next = 0
        /** Whether its lights are on, how far right of the middle of the road it is, in tiles, and how long it's been held by traffic, in seconds, or below 0 while it goes on through it. */
        var lights = false
        var side = KERB
        var held = 0f
        /** On its way out, lights on if it's urgent. */
        val out get() = next == 0
    }

    private val trips = ArrayList<Trip>()
    private var newest = 0
    private var last = Double.NaN
    private val point = FloatArray(3)
    /** Each one out in a lane after the last update, for the traffic to queue behind. */
    val users = RoadUsers()
    /** What [roomAhead] found: how far to the line of lights it goes through slowly, or MAX_VALUE. */
    private var creep = Float.MAX_VALUE

    /**
     * Picks up new callouts and moves every trip on to [time], in [year],
     * through the traffic of [lanes] and waiting short of the [stopped] tiles.
     */
    fun update(callouts: List<Callout>, map: CityMap, time: Double, year: Int, lanes: TripMovers? = null, stopped: Tiles? = null) {
        val dt = if (last.isNaN()) 0f else (time - last).toFloat().coerceIn(0f, MAX_STEP)
        last = time
        for (k in callouts.indices) {
            val c = callouts[k]
            if (c.id <= newest) continue
            if (trips.size < MOST) trips += Trip(c)
            newest = c.id
        }
        // Last first, so taking one out leaves those still to look at where they were.
        var k = trips.size - 1
        while (k >= 0) {
            val t = trips[k--]
            val c = t.c
            t.lights = lit(t, map, year)
            // Over to the curb while it's stopped, out toward the middle with its lights on.
            val side = if (t.wait > 0f) PARK_SIDE else if (t.lights) LIT_SIDE else KERB
            t.side = if (t.side < side) min(side, t.side + dt * SIDE_RATE) else max(side, t.side - dt * SIDE_RATE)
            if (t.wait > 0f) {
                t.wait -= dt
                // A fire engine stays till the fire's out.
                if (c.kind == CalloutKind.FIRE && map.fire[c.at] > 0) t.wait = max(t.wait, HOLD)
                continue
            }
            val speed = when {
                horseDrawn(c.kind, year) -> if (c.urgent && t.out) HORSE_URGENT_TILES else SLOW_TILES
                t.lights -> URGENT_TILES
                else -> SLOW_TILES
            }
            // Easing toward its speed, and braking in time for its next stop or the end.
            val stop = c.stops.getOrNull(t.next)
            val end = (c.route.size - 1).toFloat()
            var v = if (t.v < speed) min(speed, t.v + ACCEL * dt) else max(speed, t.v - DECEL * dt)
            var room = (stop?.toFloat() ?: end) - t.pos
            room = min(room, roomAhead(t, map, lanes, stopped, time) + aheadV * aheadV / (2 * DECEL))
            v = min(v, if (room <= 0f) 0f else DECEL * (sqrt(dt * dt + 2 * room / DECEL) - dt))
            // Slowly through a red light.
            if (creep < Float.MAX_VALUE) v = min(v, sqrt(CREEP_TILES * CREEP_TILES + 2 * DECEL * max(0f, creep)))
            // Held by traffic too long: on through it for a while, so nothing locks up for good.
            t.held = when {
                t.held < 0f -> min(0f, t.held + dt)
                byTraffic && v < STILL_TILES -> if (t.held + dt > HELD_MOST) -THROUGH else t.held + dt
                else -> 0f
            }
            t.v = v
            t.pos += dt * v
            if (stop != null && t.pos >= stop - ARRIVED) {
                t.pos = stop.toFloat()
                t.wait = DWELL[c.kind.ordinal]
                t.next++
                t.v = 0f
            }
            if (t.pos >= end - ARRIVED) trips.removeAt(k + 1)
        }
        noteUsers(map, time, lanes)
    }

    /** What [roomAhead] found: the speed of the one ahead, and whether traffic held it rather than lights. */
    private var aheadV = 0f
    private var byTraffic = false

    /**
     * How far [t] can go before it must stand: at the line of a crossing a
     * train's on, or of lights that hold it, or behind the traffic ahead in
     * its lane. With its lights on it only waits at a red light for those
     * across to clear the crossing, and not for long, and [creep] is how far
     * it is to the line.
     */
    private fun roomAhead(t: Trip, map: CityMap, lanes: TripMovers?, stopped: Tiles?, time: Double): Float {
        aheadV = 0f
        byTraffic = false
        creep = Float.MAX_VALUE
        val c = t.c
        val route = c.route
        val n = route.size
        val w = map.width
        val half = LENGTH[c.kind.ordinal] / 2
        val j = floor(t.pos + 0.5f).toInt().coerceIn(0, n - 1)
        var best = Float.MAX_VALUE
        for (step in 1..2) {
            val at = j + step
            if (at > n - 1) break
            val gap = at - 0.5f - half - LINE_SHORT - t.pos
            if (gap < -LINE_PAST) continue
            if (gap > LOOK_LIGHTS) break
            val here = route[at - 1]
            val next = route[at]
            if (!besideOn(here, next, w)) continue
            if (stopped?.contains(next) == true) {
                best = max(0f, gap)
                break
            }
            if (map.control[next] != Junction.LIGHTS || map.road[next].toInt() == 0) continue
            val way = wayTo(here, next)
            val light = signal(next, here % w == next % w, time)
            val holds = if (t.lights) {
                if (light != LIGHT_GREEN) creep = min(creep, gap)
                // Waits only for those already on the crossing, and not for long.
                t.held >= 0f && lanes?.crossBusy(next, way, onlyOn = true) == true
            } else {
                when (light) {
                    LIGHT_GREEN -> lanes?.crossBusy(next, way) == true
                    LIGHT_AMBER -> gap >= t.v * t.v / (2 * DECEL)
                    else -> true
                }
            }
            if (holds) {
                best = max(0f, gap)
                byTraffic = t.lights
                break
            }
        }
        if (lanes == null) return best
        val prev = if (j > 0) route[j - 1] else -1
        val here = route[j]
        val next = if (j < n - 1) route[j + 1] else -1
        val u = t.pos + 0.5f - j
        val key = routeKey(prev, here, next, 0f, w)
        if (key < 0) return best
        val exit = routeKey(prev, here, next, 1f, w)
        val nextKey = if (next >= 0 && besideOn(here, next, w)) routeKey(here, next, if (j < n - 2) route[j + 2] else -1, 0f, w) else -1
        val chain = if (u >= 0.5f) exit else key
        if (t.held < 0f) {
            // Going on through: the cars ahead pull over for it.
            lanes.yieldTo(chain, exit, u, YIELD_REACH, nextKey, time)
            return best
        }
        // With its lights on the cars pull over for it, so only trams, buses and other service vehicles hold it.
        val r = lanes.laneRoom(chain, exit, u, half, nextKey, owner(t), cars = !t.lights)
        if (r < best) {
            best = r
            aheadV = lanes.roomV
            // Behind one with its lights on, or going on through, it waits as long as it takes.
            byTraffic = !through(lanes.roomOwner)
        }
        return best
    }

    /** Notes where each is in the lanes, for [users], and has the cars ahead of each with its lights on pull over at [time]. */
    private fun noteUsers(map: CityMap, time: Double, lanes: TripMovers?) {
        users.clear()
        val w = map.width
        for (k in trips.indices) {
            val t = trips[k]
            // Stopped at the curb, out of the traffic's way.
            if (t.wait > 0f) continue
            val route = t.c.route
            val n = route.size
            val j = floor(t.pos + 0.5f).toInt().coerceIn(0, n - 1)
            val here = route[j]
            if (map.road[here].toInt() == 0) continue
            val prev = if (j > 0) route[j - 1] else -1
            val next = if (j < n - 1) route[j + 1] else -1
            val u = t.pos + 0.5f - j
            val key = routeKey(prev, here, next, u, w)
            if (key < 0) continue
            users.add(key, u, LENGTH[t.c.kind.ordinal] / 2, t.v, owner(t))
            if (t.lights && lanes != null) {
                val nextKey = if (next >= 0 && besideOn(here, next, w)) routeKey(here, next, if (j < n - 2) route[j + 2] else -1, 0f, w) else -1
                lanes.yieldTo(key, routeKey(prev, here, next, 1f, w), u, YIELD_REACH, nextKey, time)
            }
        }
    }

    /**
     * Marks in [lanes] each crossing a service vehicle with its lights on is
     * on or about to come onto, so traffic across waits for it.
     */
    fun markLit(map: CityMap, lanes: TripMovers) {
        for (k in trips.indices) {
            val t = trips[k]
            if (!t.lights || t.wait > 0f) continue
            val route = t.c.route
            val n = route.size
            val half = LENGTH[t.c.kind.ordinal] / 2
            val back = floor(t.pos - half + 0.5f).toInt().coerceIn(0, n - 1)
            val body = floor(t.pos + half + 0.5f).toInt()
            val front = floor(t.pos + half + TRANSIT_LEAD + 0.5f).toInt().coerceIn(0, n - 1)
            for (j in back..front) {
                val i = route[j]
                val control = map.control[i]
                if (control == Junction.NONE || control == Junction.INTERCHANGE || map.road[i].toInt() == 0) continue
                lanes.markOther(i, if (j > 0 && besideOn(route[j - 1], i, map.width)) wayTo(route[j - 1], i) else -1, j <= body)
            }
        }
    }

    /** Whether [owner] is a service vehicle with its lights on or going on through traffic. */
    private fun through(owner: Int): Boolean {
        if (owner >= 0) return false
        for (k in trips.indices) {
            val t = trips[k]
            if (owner(t) == owner) return t.lights || t.held < 0f
        }
        return false
    }

    /** A number of [t]'s own among all trams, buses and service vehicles, below 0 so none share one. */
    private fun owner(t: Trip) = -t.c.id - 1

    /**
     * Whether a trip has its lights going: a fire engine out to the fire and
     * while it burns, an ambulance all the way to hospital, a police car on
     * an urgent call. Nothing drawn by a horse has any.
     */
    private fun lit(trip: Trip, map: CityMap, year: Int): Boolean {
        val c = trip.c
        if (horseDrawn(c.kind, year)) return false
        val there = trip.next == 1 && trip.wait > 0f
        return when (c.kind) {
            CalloutKind.FIRE -> trip.out || there && map.fire[c.at] > 0
            CalloutKind.AMBULANCE -> true
            CalloutKind.POLICE -> c.urgent && (trip.out || there)
            CalloutKind.GARBAGE -> false
        }
    }

    /** Each trip's vehicle where it is now, as it was in [year]; zoomed out too far to draw them, just the lights. */
    fun DrawScope.draw(map: CityMap, camera: Camera, year: Int, seconds: Double, behind: (Float, Float) -> Boolean = { _, _ -> false }, night: NightLights? = null) {
        val t = camera.tilePx
        if (t < MIN_GLOW_PX) return
        val topLeft = camera.screenToTile(Offset.Zero, size)
        val bottomRight = camera.screenToTile(Offset(size.width, size.height), size)
        // Lights flash twice a second of real time, [seconds], whatever the game's speed.
        val flash = floor(seconds * 4).mod(2.0) < 1.0
        for (k in trips.indices) {
            val trip = trips[k]
            val c = trip.c
            val route = c.route
            val n = route.size
            val i = floor(trip.pos + 0.5f).toInt().coerceIn(0, n - 1)
            val u = (trip.pos + 0.5f - i).coerceIn(0f, 1f)
            pointThroughInto(if (i > 0) route[i - 1] else -1, route[i], if (i < n - 1) route[i + 1] else -1, u, map.width, trip.side, point)
            val cx = point[0]
            val cy = point[1]
            val heading = point[2]
            if (cx < topLeft.x - 1 || cx > bottomRight.x + 1 || cy < topLeft.y - 1 || cy > bottomRight.y + 1) continue
            // Behind a building, lights and all.
            if (behind(cx, cy)) continue
            val spot = camera.tileToScreen(cx, cy, size)
            val lights = trip.lights
            val shows = night != null && night.shows(cx, cy)
            // Fading in as it sets off and out as it gets back.
            val alpha = min(trip.pos, n - 1 - trip.pos).let { (it / FADE_TILES).coerceIn(0f, 1f) }
            if (t < MIN_TILE_PX) {
                if (lights) {
                    val radius = max(MIN_GLOW_RADIUS, t * 0.45f)
                    val colour = if (flash) RED else second(c.kind)
                    glow(spot, radius, colour, alpha)
                    if (shows) nightGlow(night, spot.x, spot.y, radius, colour, alpha)
                }
                continue
            }
            vehicle(spot, t, heading, c.kind, year, if (lights) flash else null, alpha)
            if (shows) nightLights(night, cx, cy, spot, t, heading, c.kind, year, if (lights) flash else null, alpha)
        }
    }
}

/**
 * A fire engine, ambulance, police car or garbage truck centred on [at],
 * [heading] degrees clockwise from east, drawn by a horse before its motor
 * came in. [flash] is which of its lights is lit, null with them off.
 */
private fun DrawScope.vehicle(at: Offset, t: Float, heading: Float, kind: CalloutKind, year: Int, flash: Boolean?, alpha: Float) {
    val horse = horseDrawn(kind, year)
    val length = t * LENGTH[kind.ordinal]
    val width = t * 0.17f
    rotate(heading, at) {
        val left = at.x - length / 2
        val top = at.y - width / 2
        val body = if (kind == CalloutKind.POLICE && year >= WHITE_POLICE_YEAR) POLICE_LATE else BODY[kind.ordinal]
        if (horse) {
            // The cart behind, the horse ahead of it.
            val cart = length * 0.6f
            drawRect(body, Offset(left, top), Size(cart, width), alpha = alpha)
            drawRect(HORSE, Offset(left + cart + length * 0.05f, at.y - width * 0.25f), Size(length * 0.35f, width * 0.5f), alpha = alpha)
            if (kind == CalloutKind.FIRE) drawRect(BRASS, Offset(left + cart * 0.55f, at.y - width * 0.3f), Size(cart * 0.3f, width * 0.6f), alpha = alpha)
            return@rotate
        }
        drawRect(body, Offset(left, top), Size(length, width), alpha = alpha)
        // The cab at the front.
        val cab = length * if (kind == CalloutKind.POLICE) 0.3f else 0.22f
        drawRect(GLASS, Offset(left + length - cab, top + width * 0.12f), Size(cab * 0.7f, width * 0.76f), alpha = alpha)
        when (kind) {
            // A ladder down its back.
            CalloutKind.FIRE -> drawRect(LADDER, Offset(left + length * 0.08f, at.y - width * 0.15f), Size(length * 0.6f, width * 0.3f), alpha = alpha)
            CalloutKind.AMBULANCE -> {
                val s = width * 0.5f
                drawRect(CROSS, Offset(left + length * 0.3f - s / 2, at.y - s / 6), Size(s, s / 3), alpha = alpha)
                drawRect(CROSS, Offset(left + length * 0.3f - s / 6, at.y - s / 2), Size(s / 3, s), alpha = alpha)
            }
            CalloutKind.POLICE -> drawRect(GLASS, Offset(left + length * 0.12f, top + width * 0.12f), Size(length * 0.2f, width * 0.76f), alpha = alpha)
            CalloutKind.GARBAGE -> drawRect(BIN, Offset(left + length * 0.06f, top + width * 0.1f), Size(length * 0.66f, width * 0.8f), alpha = alpha)
        }
        if (flash != null) {
            val r = max(1.5f, width * 0.3f)
            val x = left + length - cab - r
            val near = Offset(x, at.y - width * 0.3f)
            val far = Offset(x, at.y + width * 0.3f)
            // Whichever's lit glows out over the road around it.
            glow(if (flash) near else far, t * 0.4f, if (flash) RED else second(kind), alpha)
            drawCircle(if (flash) LIT_RED else DIM, r, near, alpha = alpha)
            drawCircle(if (flash) DIM else LIT_SECOND[kind.ordinal], r, far, alpha = alpha)
        }
    }
}

/** The lights [vehicle] draws, into [night]: its headlights, and its flashing lights and their glow. */
private fun nightLights(night: NightLights, x: Float, y: Float, at: Offset, t: Float, heading: Float, kind: CalloutKind, year: Int, flash: Boolean?, alpha: Float) {
    val horse = horseDrawn(kind, year)
    val length = t * LENGTH[kind.ordinal]
    val width = t * 0.17f
    night.vehicle(x, y, at, t, heading, length, width, motor = !horse, alpha = alpha)
    if (horse || flash == null) return
    // Where [vehicle] puts them, ahead of the middle and either side.
    val cab = length * if (kind == CalloutKind.POLICE) 0.3f else 0.22f
    val r = max(1.5f, width * 0.3f)
    val along = length / 2 - cab - r
    val side = if (flash) -width * 0.3f else width * 0.3f
    night.turn(heading)
    val lx = night.ax(at, along, side)
    val ly = night.ay(at, along, side)
    nightGlow(night, lx, ly, t * 0.4f, if (flash) RED else second(kind), alpha)
    night.lamp(lx, ly, r, (if (flash) LIT_RED else LIT_SECOND[kind.ordinal]).toArgb(), alpha)
}

/** [glow], into [night]. */
private fun nightGlow(night: NightLights, x: Float, y: Float, radius: Float, colour: Color, alpha: Float) {
    val c = colour.toArgb()
    night.lamp(x, y, radius, c, 0.18f * alpha)
    night.lamp(x, y, radius * 0.6f, c, 0.3f * alpha)
    night.lamp(x, y, radius * 0.3f, c, 0.55f * alpha)
}

/** A soft glow of [colour], [radius] across, centred on [at], at [alpha]. */
private fun DrawScope.glow(at: Offset, radius: Float, colour: Color, alpha: Float) {
    drawCircle(colour, radius, at, alpha = 0.18f * alpha)
    drawCircle(colour, radius * 0.6f, at, alpha = 0.3f * alpha)
    drawCircle(colour, radius * 0.3f, at, alpha = 0.55f * alpha)
}

/** The other of a vehicle's two lights: blue for the police, white for an ambulance, red again for a fire engine. */
private fun second(kind: CalloutKind) = when (kind) {
    CalloutKind.POLICE -> BLUE
    CalloutKind.AMBULANCE -> WHITE
    else -> RED
}

/** Whether [kind] was still drawn by a horse in [year]. */
private fun horseDrawn(kind: CalloutKind, year: Int) = year < when (kind) {
    CalloutKind.FIRE -> Balance.MOTOR_FIRE_YEAR
    CalloutKind.AMBULANCE -> MOTOR_AMBULANCE_YEAR
    CalloutKind.POLICE -> Balance.PATROL_CAR_YEAR
    CalloutKind.GARBAGE -> MOTOR_TRUCK_YEAR
}

/** Too small to see below this, though lights still show down to the next, as a glow at least so big. */
private const val MIN_TILE_PX = 12f
private const val MIN_GLOW_PX = 3f
private const val MIN_GLOW_RADIUS = 4f

/** Trips at once, at most; more callouts than this wait for none and aren't shown. */
private const val MOST = 60

/**
 * The longest step a trip takes in one frame, in seconds, so a clock that
 * jumps doesn't send it on. Over the frame loop's own cap at the fastest
 * pace, so it keeps up with the lights.
 */
private const val MAX_STEP = 0.4f

/**
 * How fast it picks up speed and brakes, in tiles a second each second, how
 * close to a stop in tiles counts as there, and over how many tiles from the
 * start and end of its way it fades in and out.
 */
private const val ACCEL = 1f
private const val DECEL = 2f
private const val ARRIVED = 0.002f
private const val FADE_TILES = 0.4f

/** How far right of the middle of the road it keeps, with its lights on and stopped, and how fast it moves over, in tiles a second. */
private const val KERB = 0.15f
private const val LIT_SIDE = 0.04f
private const val PARK_SIDE = 0.3f
private const val SIDE_RATE = 0.4f

/**
 * With its lights on: how fast it goes through a red light, in tiles a
 * second, and how far ahead of its middle the cars pull over for it, in tiles.
 */
private const val CREEP_TILES = 0.25f
internal const val YIELD_REACH = 1.2f

/**
 * How far short of a crossing its front stops at the line, in tiles; below
 * what speed in tiles a second it counts as held; how long traffic holds it
 * before it goes on through, and for how long, in seconds.
 */
private const val LINE_SHORT = 0.02f
private const val STILL_TILES = 0.02f
private const val HELD_MOST = 20f
private const val THROUGH = 3f

/** Tiles a second: with lights on, a horse at the gallop, and otherwise. */
private const val URGENT_TILES = 1.1f
private const val HORSE_URGENT_TILES = 0.7f
private const val SLOW_TILES = 0.45f

/** Seconds at a stop, by kind, and how long a fire engine waits each time it looks to see if the fire's out. */
private val DWELL = floatArrayOf(2f, 3f, 4f, 0.8f)
private const val HOLD = 0.5f

/** Each kind's length, in tiles. */
private val LENGTH = floatArrayOf(0.5f, 0.38f, 0.32f, 0.45f)

/** When ambulances and garbage trucks got motors; police cars go white with a stripe from the 1960s. */
private const val MOTOR_AMBULANCE_YEAR = 1912
private const val MOTOR_TRUCK_YEAR = 1920
private const val WHITE_POLICE_YEAR = 1965

private val BODY = listOf(Color(0xFFC0281E), Color(0xFFEDEBE4), Color(0xFF1E2840), Color(0xFF4F6B3A))
private val POLICE_LATE = Color(0xFFE8E8EC)
private val GLASS = Color(0xFF2B3440)
private val HORSE = Color(0xFF4E3322)
private val BRASS = Color(0xFFC9A44A)
private val LADDER = Color(0xFFBFC3C7)
private val CROSS = Color(0xFFC0281E)
private val BIN = Color(0xFF3B4F2C)
private val RED = Color(0xFFFF3B30)
private val BLUE = Color(0xFF3B6BFF)
private val WHITE = Color(0xFFFFF4E0)
private val LIT_RED = Color(0xFFFF6A5E)
private val LIT_SECOND = listOf(LIT_RED, Color(0xFFFFFFFF), Color(0xFF6F92FF), LIT_RED)
private val DIM = Color(0xFF3A2A2A)
