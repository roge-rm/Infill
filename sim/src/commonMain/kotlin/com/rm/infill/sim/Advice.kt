package com.rm.infill.sim

/** What's holding the town back, for the status line: the worst first. */
enum class AdviceKind {
    /** Money's run out. */
    DEBT,

    /** So far into debt the overseer has the books: nothing new can be built until it's paid. */
    OVERSEEN,

    /** Not enough power for what the town draws. */
    POWER_SHORT,

    /** Not enough water for what the town uses. */
    WATER_SHORT,

    /** No way for newcomers to get in: no road to the edge, station on a line out, port or airport. */
    NO_WAY_IN,

    /** On an island with works and no port to send their goods off it. */
    NO_PORT,

    /** A zone is wanted and there's none of it to grow on. */
    ZONE_MORE,

    /** A zone is wanted, its lots are there, but nothing can grow on them, and why. */
    NO_ROAD,
    NO_POWER,
    NO_WATER,
    NO_SEWER,
    NO_STAFF,
    UNAPPEALING,

    /** Shops, works, offices or farms short of staff because workers can't get there: no road from the homes, too far or jammed. */
    UNREACHED,

    /** Shops, works, offices or farms long short of staff because the town hasn't the workers. */
    FEW_WORKERS,

    /** Homes are wanted, but nothing can grow where they're zoned for want of leisure nearby: parks, sport and culture. */
    LEISURE,

    /** Garbage isn't being taken away. */
    GARBAGE,

    /** Garbage isn't being taken away though the dumps have room: they're too far off. */
    GARBAGE_FAR,

    /** The town's flooded and its storm drains, if any, lead nowhere: no outfall or pond. */
    FLOODING,

    /** People are sleeping rough, more than shelters take in. */
    ROUGH_SLEEPERS,

    /** An election within a year that the town would lose now; [Advice.count] is the vote and [Advice.concern] what people mind most. */
    ELECTION,

    /** People think poorly of how the town's run; [Advice.concern] is what they mind most. */
    UNHAPPY,

    /** A zone is wanted, and closed works, a spill or the like have fouled the land many of its lots are on. */
    BROWNFIELD,

    /** There are mains by the lots, too far along them from the pumps for the water to reach: a water tower's wanted. */
    NO_PRESSURE,

    /** All a tower's waiting for is ladders that reach it. */
    NO_LADDERS,

    /** The town's banked far more than it needs while it taxes, and people mind. */
    HOARD,
}

/** Why a shop, works, office or farm is short of staff. */
enum class StaffShort {
    /** Workers can't get there: no road from the homes, too far or jammed. */
    UNREACHED,

    /** The town hasn't the workers for its jobs. */
    WORKERS,

    /** The town hasn't the workers with the schooling it needs. */
    SCHOOLING,
}

/** One piece of advice: what, which zone it's about if any, a place to look at (-1 if none), and for [AdviceKind.UNHAPPY] and [AdviceKind.ELECTION] the complaint, with the vote as [count]. */
class Advice(val kind: AdviceKind, val zone: Byte = Zone.NONE, val x: Int = -1, val y: Int = -1, val concern: Concern? = null, val count: Int = 0)

/** Where a zone's demand comes from, for the Demand window. */
enum class DemandSource {
    /** Homes: the workers the town's jobs need, with their families. */
    WORKERS_NEEDED,
    /** Homes: people who come anyway, more with a railway or an airport. */
    SETTLERS,
    /** Homes: the people already living here. */
    LIVING_HERE,
    /** Homes: room in homes standing empty. */
    EMPTY_HOMES,
    /** Homes, shops, works, offices and farms already going up. */
    GOING_UP,
    /** Shops: what people here spend. */
    SPENDING,
    /** Shops: shoppers coming from next door. */
    SHOPPERS_IN,
    /** Shops: shoppers going next door. */
    SHOPPERS_OUT,
    /** The jobs of this kind already here. */
    JOBS_HERE,
    /** Works and farms: what the outside world buys. */
    MARKET,
    /** Works and farms: goods the town brings in that it could make itself. */
    BROUGHT_IN,
    /** Offices: the town's size and the century. */
    TOWN_SIZE,
    /** Offices: work the airports bring. */
    AIRPORTS,
    /** Offices: work done from home instead. */
    WORKING_FROM_HOME,
    /** What the tax rate adds or takes off. */
    TAX,
    /** Works and farms: jobs there'd be nobody to do. */
    FEW_WORKERS,
}

/** One part of a zone's demand, in people for homes and jobs for the rest. */
class DemandPart(val source: DemandSource, val amount: Int)

/** A zone's demand, [total] once the [tax] rate's done its part, and what it's made of. */
class ZoneDemand(val zone: Byte, val parts: List<DemandPart>, val total: Int, val tax: Int)
