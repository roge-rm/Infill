package com.rm.infill.sim

import kotlin.concurrent.Volatile

/** Why skipping ahead stopped: the news it was, if it was news, or the advice. */
class SkipStop(val why: Why, val event: CityEvent? = null, val advice: Advice? = null) {
    enum class Why { YEAR, EVENT, DEBT, ADVICE, PLAYER }
}

/**
 * Watches a town run ahead and says when to stop: on 1 January, or on the day
 * something needs the player. [begin] notes how the town stood, then [day] is
 * asked after each day. [before] is how it stood before days the player hasn't
 * been told of yet, if there are any. It only looks, so the days come out as they always
 * would. Used with the town held, but for [cancel].
 */
class SkipAhead(private val before: Stand? = null) {
    /** What of a town's troubles were there already: debt and advice. */
    class Stand(city: City) {
        internal val inDebt = broke(city)
        internal val known: Set<AdviceKind> = city.advice.mapTo(HashSet()) { it.kind }.also {
            // The advice about debt comes up to a week after the debt.
            if (inDebt) it += AdviceKind.DEBT
        }
    }

    private var year = 0
    private var stood: Stand? = null

    /** News told on the screen after the skip was asked for, from days the sim had already. */
    @Volatile
    private var heard: CityEvent? = null

    /** Set from the screen's thread, and seen at the end of the day the sim's on. */
    @Volatile
    var cancelled = false
        private set

    fun cancel() {
        cancelled = true
    }

    /** Called from the screen's thread with news it shows: the skip stops for [e] if it's news to stop for. */
    fun hear(e: CityEvent) {
        if (e.kind in STOPS_FOR && heard == null) heard = e
    }

    /** Notes how [city] stands before the first day, or how it stood before days not told of yet, [untold]. Later calls do nothing. */
    fun begin(city: City, untold: Stand? = null) {
        if (stood != null) return
        year = city.year
        stood = before ?: untold ?: Stand(city)
    }

    /** Whether to stop now, with the [news] [city]'s last day brought, or null to go on. */
    fun day(city: City, news: List<CityEvent>): SkipStop? {
        val stood = checkNotNull(stood) { "begin first" }
        val event = (news + listOfNotNull(heard)).filter { it.kind in STOPS_FOR }.minByOrNull { STOPS_FOR.indexOf(it.kind) }
        if (event != null) return SkipStop(SkipStop.Why.EVENT, event = event)
        if (!stood.inDebt && broke(city)) return SkipStop(SkipStop.Why.DEBT)
        val advice = city.advice.firstOrNull { it.kind in SERIOUS && it.kind !in stood.known }
        if (advice != null) return SkipStop(SkipStop.Why.ADVICE, advice = advice)
        if (city.year > year) return SkipStop(SkipStop.Why.YEAR)
        if (cancelled) return SkipStop(SkipStop.Why.PLAYER)
        return null
    }

    companion object {
        private fun broke(city: City) = !city.sandbox && city.funds < 0

        /**
         * The news it stops for, the one to tell of first if a day brings more
         * than one. The disasters are the kinds the player can start, but for
         * fires and accidents at works, which a big town has often and its
         * crews see to.
         */
        val STOPS_FOR = listOf(
            EventKind.EraArrived, EventKind.ChallengeWon, EventKind.ChallengeLost,
            EventKind.ElectionLost, EventKind.ElectionWon, EventKind.ElectionNear, EventKind.OverseerIn,
            EventKind.NuclearAccident, EventKind.Earthquake, EventKind.StormSurge, EventKind.RiverFlood,
            EventKind.Epidemic, EventKind.Gale,
            EventKind.Petition, EventKind.GrantOffered,
        )

        /** The advice it stops for. The rest is about growth, and a town always has some of that. */
        val SERIOUS = setOf(
            AdviceKind.DEBT, AdviceKind.OVERSEEN, AdviceKind.POWER_SHORT, AdviceKind.WATER_SHORT, AdviceKind.NO_WAY_IN,
            AdviceKind.GARBAGE, AdviceKind.GARBAGE_FAR, AdviceKind.ELECTION, AdviceKind.UNHAPPY,
        )
    }
}
