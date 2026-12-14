package com.rm.infill

import com.rm.infill.sim.City
import com.rm.infill.sim.TerrainOptions
import kotlinx.coroutines.runBlocking
import kotlin.test.assertEquals
import kotlin.test.Test
import kotlin.test.assertTrue

class ClockTest {
    /** How far before this month's last dawn the next month's first can be, in hours. */
    private val DAWN_SHIFT = -0.5f

    /** True if [b] is the same as [a] or a little later, round the clock. */
    private fun onFrom(a: Float, b: Float) = (b - a).mod(24f) < 12f

    @Test
    fun theHourNeverStepsBackAsADayIsHandedOver() {
        val month = 5
        val year = 1900
        for (day in 1 until City.daysIn(month, year)) {
            // The last of the day, then the next day counted as owed while the sim works on it, then reported back.
            val before = shownHour(day, month, year, 0, 0.95f)
            val owed = shownHour(day, month, year, 1, 0.02f)
            val reported = shownHour(day + 1, month, year, 0, 0.04f)
            assertTrue(onFrom(before, owed) && owed != before, "owed on day $day: $before then $owed")
            assertTrue(onFrom(owed, reported) && reported != owed, "reported on day $day: $owed then $reported")
        }
    }

    @Test
    fun theMonthsEndWaitsForTheSim() {
        val year = 1900
        for (month in 0 until 12) {
            val days = City.daysIn(month, year)
            val last = shownHour(days, month, year, 0, 0.9f)
            // Days on into the next month before the sim's said so: held at the end of this one.
            val waiting = shownHour(days, month, year, 2, 0.5f)
            val next = shownHour(1, (month + 1) % 12, if (month == 11) year + 1 else year, 1, 0.5f)
            assertTrue(onFrom(last, waiting), "month $month: $last then $waiting")
            // Each month's dawn is its own, so the new month can start a little before where the last one ended.
            assertTrue(onFrom(waiting + DAWN_SHIFT, next), "month $month: $waiting then $next")
        }
    }

    @Test
    fun theDaysComeOffTheCountBeforeTheNewMonthIsSaved() {
        val game = GameState(City(1, 32, 32, TerrainOptions(water = 0, trees = 0, river = false)).also { it.disasterLevel = 0 })
        val month = game.shownMonth
        val days = SimDays()
        // The rest of the month due at once: the sim reports a new month, and the save after it waits.
        days.due(City.daysIn(month, game.shownYear) - game.shownDay + 1)
        val before = shownHour(game.shownDay, month, game.shownYear, days.counted, 0.5f)
        var during = Float.NaN
        runBlocking {
            days.advance(game, {}) {
                assertEquals(0, days.counted, "still counted while the month's saved")
                during = shownHour(game.shownDay, game.shownMonth, game.shownYear, days.counted, 0.5f)
            }
        }
        assertTrue(game.shownMonth != month, "a new month")
        assertTrue(onFrom(before + DAWN_SHIFT, during), "$before then $during")
    }
}
