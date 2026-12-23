package com.rm.infill

import com.rm.infill.sim.Action
import com.rm.infill.sim.BuildingType
import com.rm.infill.sim.City
import com.rm.infill.sim.CityEvent
import com.rm.infill.sim.EventKind
import com.rm.infill.platform.Escape
import com.rm.infill.ui.SkipSticks
import com.rm.infill.sim.Density
import com.rm.infill.sim.SaveGame
import com.rm.infill.sim.SkipAhead
import com.rm.infill.sim.SkipStop
import com.rm.infill.sim.TerrainOptions
import com.rm.infill.sim.Zone
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class SkipTest {
    private fun City.setFunds(v: Long) = City::class.java.getDeclaredField("funds").apply { isAccessible = true }.setLong(this, v)

    /** A street of homes, shops and works with power, grown for two years. */
    private fun town(): GameState {
        val c = City(7, 64, 64, TerrainOptions(water = 0, trees = 0, river = false))
        c.everything = true
        c.setFunds(5_000_000)
        val m = c.map
        fun does(a: Action) = assertTrue(c.apply(a).ok)
        does(Action.BuildRoad(Action.roadPath(m, 0, 30, 60, 30, true)))
        does(Action.PlaceZone(5, 28, 40, 29, Zone.RESIDENTIAL, Density.HIGH))
        does(Action.PlaceZone(5, 31, 18, 32, Zone.COMMERCIAL))
        does(Action.PlaceZone(24, 31, 40, 32, Zone.INDUSTRIAL))
        does(Action.PlaceBuilding(BuildingType.COAL_PLANT, 50, 25))
        does(Action.BuildPowerLine(Action.roadPath(m, 51, 27, 5, 27, true)))
        does(Action.BuildPowerLine(Action.roadPath(m, 51, 27, 51, 33, true)))
        does(Action.BuildPowerLine(Action.roadPath(m, 50, 33, 5, 33, true)))
        while (c.year < 1902) c.tick()
        c.takeEvents { }
        return GameState(c)
    }

    /** Skips on until it says to stop, as the screen does. */
    private suspend fun GameState.skipOn(onEvent: (CityEvent) -> Unit = {}): SkipStop {
        val skip = SkipAhead()
        while (true) skip(skip, onEvent)?.let { return it }
    }

    @Test
    fun aYearSkippedIsTheSameAsAYearPlayed() {
        runBlocking {
            val played = town()
            val skipped = town()
            val from = played.city.stats.population
            // A day or a few at a time, as frames hand them over at the slower speeds.
            var k = 0
            while (played.city.year < 1903) played.advance(minOf(1 + k++ % 4, City.daysIn(played.city.month, played.city.year) - played.city.day + 1))
            while (skipped.city.year < 1903) skipped.skipOn()
            assertTrue(from > 0)
            assertEquals(Triple(1, 0, 1903), Triple(skipped.shownDay, skipped.shownMonth, skipped.shownYear))
            assertEquals(played.city.day, skipped.city.day)
            assertContentEquals(SaveGame.write(played.city), SaveGame.write(skipped.city))
        }
    }

    @Test
    fun itStopsOnTheDayItHappens() {
        runBlocking {
            val game = GameState(City(1, 32, 32, TerrainOptions(water = 0, trees = 0, river = false)).also { it.disasterLevel = 0 })
            val between = game.city.between
            // The money goes on the tenth, part way through a lot of days.
            game.city.between = {
                between()
                if (game.city.month == 3 && game.city.day == 10) game.city.setFunds(-1)
            }
            val stop = game.skipOn()
            assertEquals(SkipStop.Why.DEBT, stop.why)
            assertEquals(3 to 11, game.shownMonth to game.shownDay)
            assertEquals(11, game.city.day)
            assertNotNull(messageOf(stop, game.shownYear))
        }
    }

    /** Has [does] run once between two steps of the next turn of a month, a few steps in. */
    private fun GameState.midTurn(does: () -> Unit) {
        val between = city.between
        var steps = 0
        city.between = {
            between()
            if (city.midDay && ++steps == 20) does()
        }
    }

    /** Raises [kind] as the town would. */
    private fun City.raise(kind: EventKind) {
        val events = City::class.java.getDeclaredField("events").apply { isAccessible = true }.get(this)
        events.javaClass.getMethod("plusAssign", CityEvent::class.java).apply { isAccessible = true }.invoke(events, CityEvent(kind, -1, -1, null))
    }

    private suspend fun GameState.month() = advance(City.daysIn(city.month, city.year) - city.day + 1)

    @Test
    fun aSaveInAMonthsTurnWaitsForTheEndOfIt() {
        runBlocking {
            val never = town()
            val saved = town()
            var inTurn = false
            var bytes: ByteArray? = null
            val soon = CompletableDeferred<ByteArray>()
            var waited = 0L
            val saver = Thread {
                // It does get the town in the middle of the turn, but doesn't save it then.
                saved.locked { inTurn = saved.city.midDay }
                val from = System.nanoTime()
                saved.saveSoon(50.milliseconds) { soon.complete(it) }
                waited = (System.nanoTime() - from) / 1_000_000
                bytes = saved.saveBytes()
            }
            saved.midTurn {
                saver.start()
                saved.lock.unlock()
                while (!inTurn && saver.isAlive) Thread.sleep(1)
                saved.lock.lock()
                // Long enough that the hurried save gives up waiting.
                Thread.sleep(200)
            }
            saved.month()
            saver.join()
            never.month()
            assertTrue(inTurn)
            assertTrue(waited < 190, "waited $waited ms")
            val hurried = withTimeout(10_000) { soon.await() }
            assertContentEquals(SaveGame.write(never.city), bytes)
            assertContentEquals(bytes, hurried)
            // [City.everything] is for tests, and isn't saved.
            val loaded = GameState(SaveGame.read(bytes!!).also { it.everything = true })
            repeat(3) { loaded.month(); never.month() }
            assertContentEquals(SaveGame.write(never.city), SaveGame.write(loaded.city))
        }
    }

    /** The rest of the month sent to the sim, dropped as a skip's asked for partway through its turn. Gives what stops the skip. */
    private suspend fun droppedThenSkipped(game: GameState, told: (CityEvent) -> Unit, turn: City.() -> Unit): SkipStop = coroutineScope {
        val began = CompletableDeferred<Unit>()
        game.midTurn {
            game.city.turn()
            began.complete(Unit)
            Thread.sleep(30)
        }
        val lot = launch(start = CoroutineStart.UNDISPATCHED) { game.month() }
        began.await()
        val skip = SkipAhead(game.untold)
        lot.cancelAndJoin()
        assertEquals(1, game.city.day)
        var stop: SkipStop? = null
        while (stop == null) stop = game.skip(skip, told)
        stop
    }

    private fun bare() = GameState(City(1, 32, 32, TerrainOptions(water = 0, trees = 0, river = false)).also { it.disasterLevel = 0 })

    @Test
    fun whatTheSimHadAlreadyStopsASkipAtOnce() {
        runBlocking {
            val news = bare()
            val told = ArrayList<EventKind>()
            val petition = droppedThenSkipped(news, { told += it.kind }) { raise(EventKind.Petition) }
            assertEquals(EventKind.Petition, petition.event?.kind)
            assertTrue(EventKind.Petition in told)
            assertEquals(1, news.city.day)
            val broke = bare()
            val debt = droppedThenSkipped(broke, {}) { setFunds(-1) }
            assertEquals(SkipStop.Why.DEBT, debt.why)
            assertEquals(1, broke.city.day)
        }
    }

    @Test
    fun newsShownAsASkipBeginsStopsIt() {
        runBlocking {
            val game = bare()
            val day = game.city.day
            val skip = SkipAhead(game.untold)
            skip.hear(CityEvent(EventKind.EraArrived, -1, -1, null))
            assertEquals(EventKind.EraArrived, game.skip(skip)?.event?.kind)
            assertEquals(day, game.city.day)
        }
    }

    @Test
    fun debtThatWasThereAndToldDoesNotStopASkip() {
        runBlocking {
            val game = bare()
            game.advance(1)
            game.city.setFunds(-1)
            assertEquals(null, game.untold)
            assertEquals(null, game.skip(SkipAhead(game.untold)))
        }
    }

    @Test
    fun eitherStickStopsASkipAndRestsTillLetGo() {
        val s = SkipSticks()
        // Held since before it: nothing, during or after.
        assertFalse(s.moved(left = true, right = false, skipping = false))
        assertFalse(s.moved(left = true, right = false, skipping = true))
        // The other one is a fresh push.
        assertTrue(s.moved(left = true, right = true, skipping = true))
        assertFalse(s.moved(left = true, right = false, skipping = false))
        assertTrue(s.spent)
        assertFalse(s.moved(left = false, right = false, skipping = false))
        assertFalse(s.spent)
        assertFalse(s.moved(left = true, right = false, skipping = false))
        assertFalse(s.spent)
    }

    @Test
    fun escIsFreeAgainOnceTheWindowsLostTheKeys() {
        var stopped = 0
        val handler = { stopped++; Escape.spend() }
        Escape.handlers += handler
        try {
            Escape.press()
            Escape.press()
            assertEquals(1, stopped)
            Escape.letGo()
            Escape.press()
            assertEquals(2, stopped)
        } finally {
            Escape.handlers -= handler
            Escape.letGo()
        }
    }
}
