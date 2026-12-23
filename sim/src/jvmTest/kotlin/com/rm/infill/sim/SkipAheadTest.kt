package com.rm.infill.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class SkipAheadTest {
    private fun city() = City(3, 32, 32, TerrainOptions(water = 0, trees = 0, river = false)).also { it.disasterLevel = 0 }

    private fun City.set(field: String, v: Any) = City::class.java.getDeclaredField(field).apply { isAccessible = true }.set(this, v)

    private fun begun(c: City) = SkipAhead().also { it.begin(c) }

    private fun news(kind: EventKind) = CityEvent(kind, -1, -1, null)

    @Test
    fun aQuietYearRunsToTheFirstOfJanuary() {
        val c = city()
        repeat(2) {
            val skip = begun(c)
            val from = c.year
            var stop: SkipStop? = null
            while (stop == null) {
                c.tick()
                val told = ArrayList<CityEvent>()
                c.takeEvents { e -> told += e }
                stop = skip.day(c, told)
            }
            assertEquals(SkipStop.Why.YEAR, stop.why)
            assertEquals(Triple(from + 1, 0, 1), Triple(c.year, c.month, c.day))
        }
    }

    @Test
    fun itStopsForNewsThatNeedsThePlayerAndNoOther() {
        val c = city()
        val skip = begun(c)
        for (kind in EventKind.entries) {
            val stop = skip.day(c, listOf(news(kind)))
            if (kind in SkipAhead.STOPS_FOR) assertEquals(SkipStop.Why.EVENT, stop?.why, "$kind") else assertNull(stop, "$kind")
        }
        // A fire and a petition on the day of a new era: the era's what's told.
        val era = news(EventKind.EraArrived)
        assertSame(era, skip.day(c, listOf(news(EventKind.FireStarted), news(EventKind.Petition), era))?.event)
    }

    @Test
    fun itStopsAsTheMoneyRunsOutButNotIfItHadAlready() {
        val c = city()
        val skip = begun(c)
        c.set("funds", -1L)
        assertEquals(SkipStop.Why.DEBT, skip.day(c, emptyList())?.why)
        assertNull(begun(c).day(c, emptyList()))
        // Money's no matter in a sandbox.
        c.set("funds", 5L)
        c.sandbox = true
        val free = begun(c)
        c.set("funds", -1L)
        assertNull(free.day(c, emptyList()))
    }

    @Test
    fun itStopsForNewSeriousAdvice() {
        val c = city()
        c.set("advice", listOf(Advice(AdviceKind.WATER_SHORT)))
        val skip = begun(c)
        assertNull(skip.day(c, emptyList()))
        c.set("advice", listOf(Advice(AdviceKind.WATER_SHORT), Advice(AdviceKind.ZONE_MORE), Advice(AdviceKind.HOARD)))
        assertNull(skip.day(c, emptyList()))
        c.set("advice", listOf(Advice(AdviceKind.WATER_SHORT), Advice(AdviceKind.POWER_SHORT)))
        assertEquals(AdviceKind.POWER_SHORT, assertNotNull(skip.day(c, emptyList())).advice?.kind)
    }

    @Test
    fun thePlayerStopsIt() {
        val c = city()
        val skip = begun(c)
        skip.cancel()
        assertEquals(SkipStop.Why.PLAYER, skip.day(c, emptyList())?.why)
    }
}
