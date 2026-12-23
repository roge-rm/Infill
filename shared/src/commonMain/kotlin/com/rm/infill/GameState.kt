package com.rm.infill

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.rm.infill.platform.SimLock
import com.rm.infill.platform.simDispatcher
import com.rm.infill.sim.Action
import com.rm.infill.sim.City
import com.rm.infill.sim.CityEvent
import com.rm.infill.sim.Plan
import com.rm.infill.sim.SaveGame
import com.rm.infill.sim.SkipAhead
import com.rm.infill.sim.SkipStop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * The city as the UI sees it. The town's days are worked out on their own
 * thread ([advance]), so the screen never waits on the turn of the month;
 * changes from the screen go through [apply] and the like, which hold the
 * town's [lock] while they work, and move [revision] on so anything showing
 * the city is drawn again. The tiles changed are kept for the map to rebake.
 */
@Stable
class GameState(val city: City) {
    /** Goes up with every change to the city. Read it to be redrawn when the city changes. */
    var revision by mutableIntStateOf(0)
        private set

    /** Held by whatever changes the town or reads it whole. See [SimLock]. */
    val lock = SimLock()

    private val changed = ArrayList<Int>()

    // Whether [changed] holds a change the player made: an action, undo or redo.
    private var edited = false

    /** What the days raised, waiting for the screen to take it. */
    private val events = ArrayList<CityEvent>()

    /** How the town stood before the days whose news the player hasn't had, or null if it's all told. For a skip started just then. */
    @Volatile
    var untold: SkipAhead.Stand? = null
        private set

    /**
     * The town's day, month and year as the last [advance] left them, for the
     * screen's clock. The sim moves [City.day] on its own thread, so read from
     * the screen it can run ahead of the days still counted as owed to it.
     * Set on the screen's thread only.
     */
    var shownDay = city.day
        private set
    var shownMonth = city.month
        private set
    var shownYear = city.year
        private set

    /** The date as the sim left it, written under the lock and taken on the screen's thread. */
    private val reached = intArrayOf(city.day, city.month, city.year)

    init {
        // The month's long: between its steps the town lets go, so an action from the screen needn't wait it out.
        city.between = {
            lock.unlock()
            lock.lock()
        }
        city.refreshViews()
    }

    /** Runs [block] holding the town's lock, waiting for it if the sim has it. */
    inline fun <T> locked(block: () -> T): T {
        lock.lock()
        try {
            return block()
        } finally {
            lock.unlock()
        }
    }

    /** Runs [block] if the town's free now, and gives null if the sim has it. */
    inline fun <T> tryLocked(block: () -> T): T? {
        if (!lock.tryLock()) return null
        try {
            return block()
        } finally {
            lock.unlock()
        }
    }

    /** What reads the town again as the player changes it. Used on the screen's thread only. */
    private val watching = ArrayList<() -> Unit>()

    /** Runs [read] with the town held after each change of the player's, so it shows without waiting for the sim again. Gives how to stop it. */
    fun onEdit(read: () -> Unit): () -> Unit {
        watching += read
        return { watching -= read }
    }

    fun apply(action: Action): Plan {
        val plan = locked {
            city.apply(action).also { plan ->
                if (plan.ok) {
                    // Tiles it changed beyond its own, such as the paths to what it cleared.
                    city.takeTownChanges { changed += it }
                    for (i in plan.changes) changed += i
                    edited = true
                    city.refreshViews()
                    watching.forEach { it() }
                }
            }
        }
        revision++
        return plan
    }

    /** What [action] would do, for the preview while dragging. */
    fun plan(action: Action): Plan = locked { city.plan(action) }

    val canUndo get() = revision.let { city.canUndo }
    val canRedo get() = revision.let { city.canRedo }

    fun undo(): Plan? = changing { city.undo() }

    fun redo(): Plan? = changing { city.redo() }

    private fun changing(step: () -> Plan?): Plan? {
        val plan = locked {
            step()?.also { plan ->
                if (plan.ok) {
                    for (i in plan.changes) changed += i
                    edited = true
                }
                city.refreshViews()
                watching.forEach { it() }
            }
        }
        revision++
        return plan
    }

    /** Events an action raised, such as people forced out by a clearing, told at once rather than with the next day's. */
    fun takeEvents(onEvent: (CityEvent) -> Unit) {
        val got = tryLocked {
            city.takeEvents { events += it }
            // In the middle of a month's turn there's more to come of it.
            if (!city.midDay) untold = null
            events.toList().also { events.clear() }
        } ?: return
        got.forEach(onEvent)
    }

    /**
     * Moves the town on [days] days on the sim's own thread, then lets the
     * screen know once, back on its thread. Events raised go to [onEvent].
     * Says whether a new month came in.
     */
    suspend fun advance(days: Int, onEvent: (CityEvent) -> Unit = {}): Boolean {
        if (days <= 0) return false
        val newMonth = onSim {
            val before = city.month
            if (untold == null) untold = SkipAhead.Stand(city)
            repeat(days) { city.tick() }
            city.takeEvents { events += it }
            city.month != before
        }
        revision++
        takeEvents(onEvent)
        return newMonth
    }

    /**
     * Moves the town on as [advance] does, a day at a time with [skip]
     * watching, and stops on the day it says to, or before the first if days
     * the sim had already brought something to stop for. Otherwise it stops after
     * [SKIP_LOT] or as the month turns, for the screen to show how far it's
     * got. Gives why it's to stop, if it is, once the news is told.
     */
    suspend fun skip(skip: SkipAhead, onEvent: (CityEvent) -> Unit = {}): SkipStop? {
        val stop = onSim {
            skip.begin(city, untold)
            city.takeEvents { events += it }
            val from = TimeSource.Monotonic.markNow()
            var stop = skip.day(city, events)
            while (stop == null) {
                // Lets the screen in between the days.
                city.between()
                val news = ArrayList<CityEvent>()
                city.tick()
                city.takeEvents { news += it }
                events += news
                stop = skip.day(city, news)
                if (city.day == 1 || from.elapsedNow() >= SKIP_LOT) break
            }
            stop
        }
        revision++
        takeEvents(onEvent)
        return stop
    }

    /** Runs [work] on the sim's own thread with the town held, then notes the date it reached. */
    private suspend fun <T> onSim(work: () -> T): T =
        try {
            withContext(simDispatcher) {
                locked {
                    work().also {
                        city.takeTownChanges { changed += it }
                        reached[0] = city.day
                        reached[1] = city.month
                        reached[2] = city.year
                    }
                }
            }
        } finally {
            // Back on the screen's thread, cancelled or not, so the caller can stop counting these days as owed at once.
            shownDay = reached[0]
            shownMonth = reached[1]
            shownYear = reached[2]
        }

    /**
     * Runs [block] holding the town at the end of a day, waiting for the sim to
     * finish the one it's on, the turn of a month included. Not from inside
     * [locked], or the sim could never finish.
     */
    fun <T> whole(block: () -> T): T {
        while (true) locked { if (!city.midDay) return block() }
    }

    /** [whole], or null without running [block] if the sim isn't done [within] this long. */
    private fun <T : Any> wholeWithin(within: Duration, block: () -> T): T? {
        val from = TimeSource.Monotonic.markNow()
        while (true) {
            val left = (within - from.elapsedNow()).inWholeMilliseconds
            if (left <= 0 || !lock.tryLock(left)) return null
            try {
                if (!city.midDay) return block()
            } finally {
                lock.unlock()
            }
        }
    }

    /** The town written out for saving, at the end of a day. */
    fun saveBytes(): ByteArray = whole { SaveGame.write(city) }

    /**
     * Saves with [write], for when there's little time: the town's waited for
     * no longer than [within]. If the sim's still in a month's turn then, it's
     * saved on the sim's thread as soon as that's done.
     */
    fun saveSoon(within: Duration, write: (ByteArray) -> Unit) {
        val bytes = wholeWithin(within) { SaveGame.write(city) }
        if (bytes != null) write(bytes) else CoroutineScope(simDispatcher).launch { write(saveBytes()) }
    }

    /** The same, worked out on the sim's thread so the screen carries on meanwhile. */
    suspend fun saveBytesAway(): ByteArray = withContext(simDispatcher) { saveBytes() }

    /** Changes that aren't actions: taxes, funding and the toll. */
    private fun setting(change: () -> Unit) {
        locked {
            change()
            watching.forEach { it() }
        }
        revision++
    }

    fun setTollRate(cents: Int) = setting { city.setTollRate(cents) }

    /** Passes or repeals a town-wide law. */
    fun setOrdinance(o: com.rm.infill.sim.Ordinance, on: Boolean) = setting { city.setOrdinance(o, on) }

    /** Starts a disaster now, if the town has what it needs for one. */
    fun startDisaster(kind: com.rm.infill.sim.DisasterKind) = setting { city.startDisaster(kind) }

    /** The guided first town's step, -1 to put it away. */
    fun setGuide(step: Int) = setting { city.guide = step }

    /** Whether the town holds elections. */
    fun setElections(on: Boolean) = setting { city.elections = on }

    /** Sells a bond of [years] of income, if the town can. */
    fun sellBond(years: Int) = setting { city.sellBond(years) }

    /** Tax rates in percent; any left out stay as they are. */
    fun setTaxes(r: Int = city.residentialTax, c: Int = city.commercialTax, i: Int = city.industrialTax) = setting {
        city.residentialTax = r
        city.commercialTax = c
        city.industrialTax = i
    }

    /** Service funding in percent; any left out stay as they are. */
    fun setFunding(
        police: Int = city.policeFunding, fire: Int = city.fireFunding, parks: Int = city.parkFunding,
        schools: Int = city.schoolFunding, health: Int = city.healthFunding, relief: Int = city.reliefFunding,
    ) = setting {
        city.reliefFunding = relief
        // No more than the overseer allows, if it's in.
        val cap = city.fundingCap()
        city.policeFunding = police.coerceAtMost(cap)
        city.fireFunding = fire.coerceAtMost(cap)
        city.parkFunding = parks.coerceAtMost(cap)
        city.schoolFunding = schools.coerceAtMost(cap)
        city.healthFunding = health.coerceAtMost(cap)
    }

    /**
     * Hands over the tiles changed since the last call, as map indices, and
     * calls [byPlayer] if the player made any of them (an action, undo or
     * redo). None this frame if the sim has the town, and then false.
     */
    fun takeChanges(byPlayer: () -> Unit = {}, each: (Int) -> Unit): Boolean {
        var mine = false
        val got = tryLocked {
            mine = edited
            edited = false
            changed.toIntArray().also { changed.clear() }
        } ?: return false
        if (mine) byPlayer()
        for (i in got) each(i)
        return true
    }
}

/** How long the days of a skip run before the screen's shown them. It changes only how often it's shown, never the days. */
private val SKIP_LOT = 100.milliseconds
