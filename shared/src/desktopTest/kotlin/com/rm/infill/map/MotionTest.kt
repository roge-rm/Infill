package com.rm.infill.map

import com.rm.infill.sim.Balance
import com.rm.infill.sim.TrainRoute
import kotlin.math.abs
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MotionTest {
    @Test
    fun easingUndoes() {
        for (k in 0..20) {
            val u = k / 20f
            assertEquals(u, unease(ease(u)), 1e-4f)
        }
    }

    @Test
    fun aBusBrakesIntoAStopAndPullsAwayWithNoJump() {
        val moving = 2.2f
        val pause = 1.2f
        var last = 0f
        var t = 0f
        var stood = 0f
        while (t <= moving + pause) {
            val x = acrossStop(t, moving, pause)
            assertTrue(x >= last - 1e-5f, "goes back at $t")
            assertTrue(x - last < 0.02f, "jumps at $t")
            if (x == 0.5f) stood += 0.001f
            last = x
            t += 0.001f
        }
        assertEquals(1f, acrossStop(moving + pause, moving, pause), 1e-3f)
        assertTrue(stood >= pause / 2 - 0.01f, "stands $stood s")
        // With no stop, straight across at its speed.
        assertEquals(0.5f, acrossStop(1.1f, moving, 0f), 1e-5f)
    }

    @Test
    fun aBusEasesIntoAStopSignAndKeepsItsTime() {
        val moving = 2.2f
        val hold = 1f
        val ease = 0.1f
        var last = 0f
        var t = 0f
        while (t <= moving + hold) {
            val x = easedAcross(t, moving, 0.5f, hold, ease)
            assertTrue(x >= last - 1e-5f, "goes back at $t")
            assertTrue(x - last < 0.02f, "jumps at $t")
            last = x
            t += 0.001f
        }
        // Across the tile in the time it took before, the hold included.
        assertEquals(1f, easedAcross(moving + hold, moving, 0.5f, hold, ease), 1e-4f)
    }

    private fun route(load: Int) = TrainRoute(IntArray(20) { it }, passengers = true, load = load)

    @Test
    fun trainsCarryOnThroughANewMonth() {
        val fleet = TrainFleet()
        var time = 100.0
        fleet.update(listOf(route(0)), 4, time, time)
        val before = fleet.runs[0].phase[0]
        // Next month: the same line, a new route object and more trains.
        val busier = listOf(route(Balance.TRAIN_LOAD * 30 * 2))
        time += 0.1
        fleet.update(busier, 4, time, time)
        val run = fleet.runs[0]
        assertTrue(abs(run.phase[0] - before) < 0.01, "the first train goes on from where it was")
        // The new ones come in one at a time as the way clears, standing at the near end, fading in.
        val at = TrainAt()
        var shown = 0
        repeat(3000) {
            if (it > 0) {
                time += 0.1
                fleet.update(busier, 4, time, time)
            }
            for (i in 0 until run.count) if (run.shown(i) && run.alpha[i] == 0f) {
                fleet.place(run, i, at)
                assertEquals(0f, at.head, 1e-3f)
            }
            shown = (0 until run.count).count { i -> run.shown(i) }
        }
        assertEquals(3, shown)
        // And go round spaced out, none stacked on another.
        for (i in 0 until 3) for (j in i + 1 until 3) {
            val apart = (run.phase[i] - run.phase[j]).mod(1.0)
            assertTrue(min(apart, 1 - apart) > 0.15, "trains $i and $j are ${min(apart, 1 - apart)} apart")
        }
    }

    @Test
    fun surplusTrainsFinishTheirRunAndGo() {
        val fleet = TrainFleet()
        var time = 0.0
        val busy = route(Balance.TRAIN_LOAD * 30 * 2)
        fleet.update(listOf(busy), 4, time, time)
        assertEquals(3, fleet.runs[0].count)
        val quiet = listOf(route(0))
        val at = TrainAt()
        var gone = false
        repeat(2000) {
            time += 0.1
            fleet.update(quiet, 4, time, time)
            val run = fleet.runs[0]
            // Each one leaving is only ever taken off standing at the near end.
            for (i in 1 until run.count) if (run.state[i] == Run.FADING) {
                fleet.place(run, i, at)
                assertEquals(0f, at.head, 1e-3f)
            }
            if (run.count == 1) gone = true
        }
        assertTrue(gone)
    }

    @Test
    fun aLongerLineCarriesTrainsOverByTile() {
        val fleet = TrainFleet()
        val time = 3.0
        fleet.update(listOf(route(0)), 4, time, time)
        val at = TrainAt()
        val run = fleet.runs[0]
        fleet.place(run, 0, at)
        val tile = run.tiles[(at.head + 0.5f).toInt()]
        // The line's extended at its far end.
        fleet.update(listOf(TrainRoute(IntArray(30) { it }, passengers = true, load = 0)), 4, time, time)
        fleet.place(fleet.runs[0], 0, at)
        assertEquals(tile, fleet.runs[0].tiles[(at.head + 0.5f).toInt()])
    }
}
