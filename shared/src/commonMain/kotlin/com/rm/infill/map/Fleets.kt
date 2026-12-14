package com.rm.infill.map

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * One route's vehicles for a [Fleet]: where each is round the route's cycle,
 * 0 until 1, moved on a little each frame, so a new month's timetable or a
 * change to the route carries them on from where they are.
 */
internal class Run {
    /** The route as the sim has it now, and its tiles. */
    var route: Any? = null
    var tiles = IntArray(0)
    /** Picks colours and sound keys and the like, different for each run the fleet has made. */
    var seed = 0
    /** Slots in use, up to the last not gone. */
    var count = 0
    var phase = DoubleArray(4)
    var state = ByteArray(4)
    /** How far each has faded in, 0 to 1. */
    var alpha = FloatArray(4)
    /** Whether it's still the sim's, or its route's gone and its vehicles fade where they are. */
    var kept = true
    /** For trams and buses: where each is along the route in tiles, as [TransitFleet] places them, and whether it's standing. */
    var pos = FloatArray(4)
    var standing = BooleanArray(4)
    /**
     * For trams and buses held up in traffic or at lights: how many seconds
     * each is behind its place on the timetable, how fast it's going through
     * the timetable now, 1 on time, its speed in tiles a second, how far ahead
     * of its front it claims a crossing, in tiles, and how long it's been held
     * by traffic, in seconds, or below 0 while it goes on through it.
     */
    var late = FloatArray(4)
    var rate = FloatArray(4)
    var vel = FloatArray(4)
    var lead = FloatArray(4)
    var held = FloatArray(4)
    /** Each one's phase when it was last placed, so the time the timetable moved on since is known. */
    var placedPhase = DoubleArray(4)

    fun room(n: Int) {
        if (n <= phase.size) return
        val size = max(n, phase.size * 2)
        phase = phase.copyOf(size)
        state = state.copyOf(size)
        alpha = alpha.copyOf(size)
        pos = pos.copyOf(size)
        standing = standing.copyOf(size)
        late = late.copyOf(size)
        rate = rate.copyOf(size)
        vel = vel.copyOf(size)
        lead = lead.copyOf(size)
        held = held.copyOf(size)
        placedPhase = placedPhase.copyOf(size)
    }

    /** Has slot [i] on time and going at [rate] through the timetable, as a vehicle new to it. */
    fun fresh(i: Int, rate: Float) {
        late[i] = 0f
        this.rate[i] = rate
        vel[i] = 0f
        lead[i] = 0f
        held[i] = 0f
        placedPhase[i] = phase[i]
    }

    /** Whether slot [i] has a vehicle in it, to draw. */
    fun shown(i: Int) = state[i] != GONE

    companion object {
        /** None in the slot; going round; finishing its run before it goes; at its end, fading out. */
        const val GONE: Byte = 0
        const val RUNNING: Byte = 1
        const val LEAVING: Byte = 2
        const val FADING: Byte = 3
    }
}

/**
 * The trains, ships or trams and buses on the map, kept between frames, each
 * moving on round its route's cycle by the travel clock. When the sim's
 * routes change, each is matched to the run it was before, by [same] or else
 * by its place in the list, and a changed route carries its vehicles over by
 * [carry]. A route that's gone has its vehicles fade where they are. More
 * wanted start at the [entry] point, the line's end, fading in; fewer, and
 * those over finish their run to the [exit] point and fade out there. The
 * first lot after loading are spread round by [start]. Used on the screen's
 * thread only.
 */
internal abstract class Fleet<R : Any> {
    val runs = ArrayList<Run>()
    /** How many of [runs] are the sim's routes, in its order; the rest are fading. */
    var routeCount = 0
        private set
    private var routesSeen: List<R>? = null
    private var started = false
    /** Each new run's seed, only ever going up, so a new route never shares one with a run still fading. */
    private var seeds = 0
    private var lastTime = Double.NaN
    private var lastReal = Double.NaN
    /** Seconds on the travel clock this update moved on by. */
    protected var stepped = 0.0
        private set

    abstract fun tiles(route: R): IntArray
    /** How many vehicles [route] has. */
    abstract fun wanted(route: R, most: Int): Int
    /** Whether [run] is for [route], as it was before. */
    abstract fun same(run: Run, route: R): Boolean
    /** Whether a route not matched by [same] can take on the run in its place in the list, carried over. */
    open val byPlace: Boolean get() = true
    /** Seconds on the travel clock a round of [run] takes, as it is now. */
    abstract fun period(run: Run): Double
    /** Where in the cycle a new vehicle starts, and where one finishing its run stops. */
    abstract fun entry(run: Run): Double
    abstract fun exit(run: Run): Double
    /** Where vehicle [n] of [count] on [run] is at [time], straight after loading. */
    abstract fun start(run: Run, n: Int, count: Int, time: Double): Double
    /** Vehicle [i] of [run], at [phase] on the route [old], put on the run's route as it is now: its new phase, or NaN if it can't be found there. */
    abstract fun carry(run: Run, i: Int, old: IntArray, oldPeriod: Double, phase: Double): Double
    /** Where in the cycle vehicle [i] of [run] is drawn, for spacing new ones. */
    open fun drawnPhase(run: Run, i: Int): Double = run.phase[i]
    /** Called after each run is moved on, to place its vehicles. */
    open fun placed(run: Run) {}

    /** Brings the runs up to [routes] with [most] the most a route can have, and moves every vehicle on to [time], fading by [real] seconds. */
    fun update(routes: List<R>, most: Int, time: Double, real: Double) {
        val dt = if (lastTime.isNaN()) 0.0 else (time - lastTime).coerceIn(0.0, MAX_STEP)
        val fade = if (lastReal.isNaN()) 0f else (real - lastReal).toFloat().coerceIn(0f, MAX_STEP.toFloat())
        lastTime = time
        lastReal = real
        stepped = dt
        if (routes !== routesSeen) match(routes, most, time)
        for (k in 0 until routeCount) want(runs[k], wanted(routes[k], most))
        var r = runs.size - 1
        while (r >= 0) {
            val run = runs[r]
            move(run, dt, fade)
            placed(run)
            if (!run.kept && run.count == 0) runs.removeAt(r)
            r--
        }
        started = true
    }

    /** Matches the runs to [routes], in their order, the rest left to fade. */
    private fun match(routes: List<R>, most: Int, time: Double) {
        routesSeen = routes
        val before = ArrayList(runs)
        val oldCount = routeCount
        val taken = BooleanArray(before.size)
        val found = arrayOfNulls<Run>(routes.size)
        for (k in routes.indices) {
            for (o in 0 until oldCount) if (!taken[o] && same(before[o], routes[k])) {
                val run = before[o]
                taken[o] = true
                found[k] = run
                val tiles = tiles(routes[k])
                if (!run.tiles.contentEquals(tiles)) {
                    // The same line with its route changed: carried on from where they are.
                    val old = run.tiles
                    val oldPeriod = period(run)
                    run.route = routes[k]
                    run.tiles = tiles
                    moveOver(run, old, oldPeriod)
                }
                run.route = routes[k]
                break
            }
        }
        if (byPlace) for (k in routes.indices) {
            if (found[k] != null || k >= oldCount || taken[k]) continue
            // In the same place in the list: the same route changed, carried on from where they are.
            val run = before[k]
            taken[k] = true
            found[k] = run
            val old = run.tiles
            val oldPeriod = period(run)
            run.route = routes[k]
            run.tiles = tiles(routes[k])
            moveOver(run, old, oldPeriod)
        }
        runs.clear()
        for (k in routes.indices) {
            val run = found[k] ?: Run().also { run ->
                run.route = routes[k]
                run.tiles = tiles(routes[k])
                run.seed = seeds++
                if (!started) {
                    // Straight after loading: spread round as the clock has them.
                    val n = wanted(routes[k], most)
                    run.room(n)
                    for (i in 0 until n) {
                        run.phase[i] = start(run, i, n, time)
                        run.state[i] = Run.RUNNING
                        run.alpha[i] = 1f
                        run.fresh(i, 1f)
                    }
                    run.count = n
                }
            }
            run.tiles = tiles(routes[k])
            runs.add(run)
        }
        routeCount = routes.size
        for (o in before.indices) {
            val run = before[o]
            if (o < oldCount && taken[o]) continue
            // Its route's gone: what's on it fades where it is.
            run.kept = false
            for (i in 0 until run.count) if (run.state[i] != Run.GONE) run.state[i] = Run.FADING
            runs.add(run)
        }
    }

    /** Carries [run]'s vehicles from the route [old], [oldPeriod] seconds round, to the route it has now. */
    protected fun moveOver(run: Run, old: IntArray, oldPeriod: Double) {
        for (i in 0 until run.count) {
            if (run.state[i] == Run.GONE) continue
            val p = carry(run, i, old, oldPeriod, run.phase[i])
            if (p.isNaN()) {
                // Nowhere on the new route: it fades in again where its place in the cycle puts it.
                run.alpha[i] = 0f
            } else {
                run.phase[i] = p.mod(1.0)
            }
        }
    }

    /**
     * Has [wanted] of [run]'s slots running: new ones at the line's end, and
     * those over finishing their runs. A new one starts only once those on
     * the run are far enough either side of the entry, one a frame, so they
     * come in spaced round the cycle.
     */
    private fun want(run: Run, wanted: Int) {
        run.room(wanted)
        val entry = entry(run)
        val slots = max(run.count, wanted)
        run.count = slots
        for (i in 0 until slots) {
            if (i < wanted) {
                when (run.state[i]) {
                    Run.GONE -> if (clear(run, entry, wanted)) {
                        run.state[i] = Run.RUNNING
                        run.phase[i] = entry
                        run.alpha[i] = 0f
                        run.fresh(i, 0f)
                    }
                    Run.LEAVING, Run.FADING -> run.state[i] = Run.RUNNING
                }
            } else if (run.state[i] == Run.RUNNING) {
                run.state[i] = Run.LEAVING
            }
        }
    }

    /** Whether a new vehicle can start at [entry] on [run]: none of those on it within 1/[wanted] of the cycle ahead of it, or half that behind. */
    private fun clear(run: Run, entry: Double, wanted: Int): Boolean {
        val gap = 1.0 / wanted
        for (i in 0 until run.count) {
            if (run.state[i] == Run.GONE) continue
            val ahead = (drawnPhase(run, i) - entry).mod(1.0)
            if (ahead < gap || 1.0 - ahead < gap / 2) return false
        }
        return true
    }

    /** Moves [run]'s vehicles on [dt] seconds round the cycle, fading by [fade] real seconds. */
    private fun move(run: Run, dt: Double, fade: Float) {
        val step = if (dt > 0.0) dt / max(MIN_PERIOD, period(run)) else 0.0
        val exit = exit(run)
        var last = -1
        for (i in 0 until run.count) {
            when (run.state[i]) {
                Run.GONE -> continue
                Run.FADING -> {
                    run.alpha[i] -= fade / FADE_OUT
                    if (run.alpha[i] <= 0f) {
                        run.alpha[i] = 0f
                        run.state[i] = Run.GONE
                        continue
                    }
                }
                else -> {
                    val from = run.phase[i]
                    // Finishing its run: it stops at the exit and fades there.
                    if (run.state[i] == Run.LEAVING && (exit - from).mod(1.0) < step) {
                        run.phase[i] = exit
                        run.state[i] = Run.FADING
                    } else {
                        run.phase[i] = (from + step).mod(1.0)
                    }
                    if (run.state[i] != Run.FADING && run.alpha[i] < 1f) run.alpha[i] = min(1f, run.alpha[i] + fade / FADE_IN)
                }
            }
            last = i
        }
        run.count = last + 1
    }
}

/** The share of the way along [u] is, 0 to 1, where [ease] puts it at [y]: [ease] undone. */
internal fun unease(y: Float): Float = 0.5f - sin(asin((1f - 2f * y).coerceIn(-1f, 1f)) / 3f)

/**
 * The place in [tiles] of the one nearest [near] that's [tile], or -1 if
 * it's not there; [near] scaled from a route [oldSize] long, so on a route
 * that runs out and back the nearer of the two is found.
 */
internal fun nearestOn(tiles: IntArray, tile: Int, near: Float, oldSize: Int): Int {
    val aim = if (oldSize > 1) near * (tiles.size - 1) / (oldSize - 1) else near
    var best = -1
    var bestOff = Float.MAX_VALUE
    for (j in tiles.indices) if (tiles[j] == tile) {
        val off = abs(j - aim)
        if (off < bestOff) {
            bestOff = off
            best = j
        }
    }
    return best
}

/** The longest step a fleet takes in one frame, in seconds, and the shortest round it'll go by. */
private const val MAX_STEP = 0.4
private const val MIN_PERIOD = 0.5

/** Real seconds a vehicle takes to fade in at the line's end, and out at the end of its last run. */
private const val FADE_IN = 0.8f
private const val FADE_OUT = 0.8f
