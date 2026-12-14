package com.rm.infill.map

/**
 * Trams, buses and service vehicles out in a lane with the traffic, filled
 * once a frame and kept between frames, so cars queue behind them and they
 * behind each other. Each has its lane's chain as [laneKey] makes it, how far
 * on it is from where the lane comes onto its tile, in tiles, half its length,
 * its speed in tiles a second and an [owner] number of its own.
 */
internal class RoadUsers {
    var count = 0
        private set
    var key = IntArray(16)
        private set
    var pos = FloatArray(16)
        private set
    var half = FloatArray(16)
        private set
    var vel = FloatArray(16)
        private set
    var owner = IntArray(16)
        private set

    fun clear() {
        count = 0
    }

    fun add(key: Int, pos: Float, half: Float, vel: Float, owner: Int) {
        if (count == this.key.size) {
            val size = count * 2
            this.key = this.key.copyOf(size)
            this.pos = this.pos.copyOf(size)
            this.half = this.half.copyOf(size)
            this.vel = this.vel.copyOf(size)
            this.owner = this.owner.copyOf(size)
        }
        this.key[count] = key
        this.pos[count] = pos
        this.half[count] = half
        this.vel[count] = vel
        this.owner[count] = owner
        count++
    }

    /** The nearest in chain [key] further on than [p], leaving out [self], or -1. Looked through in order, as there are only ever a few. */
    fun ahead(key: Int, p: Float, self: Int): Int {
        var best = -1
        for (o in 0 until count) {
            if (this.key[o] != key || owner[o] == self || pos[o] <= p) continue
            if (best < 0 || pos[o] < pos[best]) best = o
        }
        return best
    }

    /** The speed of the one [room] last found ahead, in tiles a second, 0 for none. */
    var roomV = 0f
        private set
    /** The [owner] of that one, or -1 for none. */
    var roomOwner = -1
        private set

    /**
     * How far one [half] tiles half-length, [p] on in chain [key], can go
     * before it reaches the back of one of these ahead of it, leaving out [self]: in
     * [key], or round a turn in chain [exit], or else in chain [nextKey] on
     * the next tile if that's not -1. [roomV] is that one's speed.
     */
    fun room(key: Int, exit: Int, p: Float, half: Float, nextKey: Int, self: Int): Float {
        roomV = 0f
        roomOwner = -1
        if (count == 0) return Float.MAX_VALUE
        var o = ahead(key, p, self)
        if (o < 0 && exit != key) o = ahead(exit, p, self)
        if (o >= 0) {
            roomV = vel[o]
            roomOwner = owner[o]
            return pos[o] - this.half[o] - p - half - FOLLOW_ROOM
        }
        if (nextKey < 0) return Float.MAX_VALUE
        o = ahead(nextKey, -Float.MAX_VALUE, self)
        if (o < 0) return Float.MAX_VALUE
        roomV = vel[o]
        roomOwner = owner[o]
        return 1f - p + pos[o] - this.half[o] - half - FOLLOW_ROOM
    }
}

/** The room left between one in a queue and the one ahead, in tiles, as for the traffic. */
private const val FOLLOW_ROOM = 0.06f

/** A lane's chain: [tile], the [way] it's come onto it, 0 north to 3 west, and the lane, 0 the right, 1 the left of a one-way road, 2 a cycle lane. */
internal fun laneKey(tile: Int, way: Int, lane: Int) = (tile * 4 + way) * 3 + lane

/** Which way it is from tile [a] to the next tile [b]: 0 north, 1 east, 2 south, 3 west. */
internal fun wayTo(a: Int, b: Int): Int {
    val d = b - a
    return when {
        d == 1 -> 1
        d == -1 -> 3
        d > 0 -> 2
        else -> 0
    }
}

/**
 * Where a tram, bus or service vehicle on route tile [here], from [prev] and
 * on to [next] (either -1 at an end, or not beside it), [u] of the way across,
 * is in the lanes: its chain, by the way it came on, or past halfway round a
 * turn the way it leaves by. -1 if it can't be placed in one.
 */
internal fun routeKey(prev: Int, here: Int, next: Int, u: Float, width: Int): Int {
    val into = if (prev >= 0 && besideOn(prev, here, width)) wayTo(prev, here) else if (next >= 0 && besideOn(here, next, width)) wayTo(here, next) else return -1
    val out = if (next >= 0 && besideOn(here, next, width)) wayTo(here, next) else into
    return laneKey(here, if (u >= 0.5f) out else into, 0)
}

/** Whether tiles [a] and [b] on a map [width] across are side by side. */
internal fun besideOn(a: Int, b: Int, width: Int) = kotlin.math.abs(a % width - b % width) + kotlin.math.abs(a / width - b / width) == 1
