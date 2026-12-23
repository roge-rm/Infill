package com.rm.infill.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.rm.infill.GameState
import com.rm.infill.platform.simDispatcher
import com.rm.infill.res.Res
import com.rm.infill.res.bonds
import com.rm.infill.res.fire_station
import com.rm.infill.res.income_dues
import com.rm.infill.res.income_fares
import com.rm.infill.res.income_next_door
import com.rm.infill.res.income_offices
import com.rm.infill.res.income_trade
import com.rm.infill.res.ordinance_cost
import com.rm.infill.res.parks_and_leisure
import com.rm.infill.res.police_station
import com.rm.infill.res.tax_commercial
import com.rm.infill.res.tax_industrial
import com.rm.infill.res.tax_residential
import com.rm.infill.res.upkeep_civic
import com.rm.infill.res.upkeep_disasters
import com.rm.infill.res.upkeep_flood
import com.rm.infill.res.upkeep_garbage
import com.rm.infill.res.upkeep_health
import com.rm.infill.res.upkeep_next_door
import com.rm.infill.res.upkeep_phone
import com.rm.infill.res.upkeep_ports
import com.rm.infill.res.upkeep_power
import com.rm.infill.res.upkeep_rail
import com.rm.infill.res.upkeep_repairs
import com.rm.infill.res.upkeep_roads
import com.rm.infill.res.upkeep_schools
import com.rm.infill.res.upkeep_transit
import com.rm.infill.res.upkeep_water
import com.rm.infill.sim.Balance
import com.rm.infill.sim.Bonds
import com.rm.infill.sim.City
import com.rm.infill.sim.EventKind
import com.rm.infill.sim.Ordinance
import com.rm.infill.sim.Series
import com.rm.infill.sim.Stats
import com.rm.infill.sim.Zone
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile

/**
 * What a window last read from the town, all at once under the town's lock,
 * since the sim changes the town on its own thread. The screen only waits for
 * the lock the first time. After that, while the sim has the town, the last
 * reading stands and the next is sent from the sim's thread between its lots.
 */
internal class Reading<T : Any>(private val game: GameState, private val read: (City) -> T) {
    private var last: T? = null

    /** A reading newer than [last], from the sim's thread or taken as the player changed something. Written with the town held. */
    @Volatile
    private var sent: T? = null

    /** Whether the sim was in the way, so the next has to be [fetch]ed. */
    var behind = false
        private set

    /** Goes up as a reading's fetched. */
    var fetched by mutableIntStateOf(0)
        private set

    /** The newest there is without waiting, on the screen's thread. */
    fun latest(): T {
        val was = last
        val now = (if (was == null) game.locked(::readNow) else game.tryLocked(::readNow)) ?: sent
        behind = now == null
        sent = null
        return (now ?: was!!).also { last = it }
    }

    private fun readNow(): T = read(game.city)

    /** Reads the town now, by whoever holds it. */
    fun send() {
        sent = readNow()
    }

    /** Reads the town as soon as the sim's done with the days it's on. */
    suspend fun fetch() {
        withContext(simDispatcher) { game.locked { send() } }
        fetched++
    }
}

/** What [read] makes of the town now, read again as the town changes or with other [keys]. It has to hold copies of anything the sim changes. */
@Composable
internal fun <T : Any> figures(game: GameState, vararg keys: Any?, read: (City) -> T): T {
    val reading = remember(game, *keys) { Reading(game, read) }
    DisposableEffect(reading) {
        val stop = game.onEdit(reading::send)
        onDispose(stop)
    }
    val got = remember(reading, reading.fetched, game.revision) { reading.latest() }
    if (reading.behind) LaunchedEffect(reading) { reading.fetch() }
    return got
}

/** A bond as the budget lists it: what it raised, when, what it costs a month and the year it's paid off. */
internal class BondLine(val raised: Long, val year: Int, val payment: Long, val paidOff: Int)

/** The ordinance a lost election holds out, if there is one, and the month it can be passed again. */
internal class HeldLaw(city: City) {
    val law = city.heldOrdinance()
    val until = city.taxCapUntil
}

internal class BudgetFigures(city: City, s: Stats) {
    constructor(city: City) : this(city, city.stats)

    val residentialTax = city.residentialTax
    val commercialTax = city.commercialTax
    val industrialTax = city.industrialTax

    /** The most tax now, and the month a lost election's limits lift, if there are any; and whether bonds are held too. */
    val maxTax = city.maxTax()
    val taxCapUntil = city.taxCapUntil.takeIf { it > city.monthNow }
    val bondsHeld = city.bondsHeld()
    val sandbox = city.sandbox
    val overseen = city.overseen
    val rating = city.rating
    val policeFunding = city.policeFunding
    val fireFunding = city.fireFunding
    val parkFunding = city.parkFunding
    val schoolFunding = city.schoolFunding
    val healthFunding = city.healthFunding
    val reliefFunding = city.reliefFunding
    val tollRate = city.tollRate
    val tolled = s.tolls > 0 || city.anyTolls
    val bonds = city.bonds.map { BondLine(it.raised, it.year, it.payment, city.year + (it.monthsLeft + 11) / 12) }
    val bondRate = Bonds.rate(city.year, city.rating)

    /** The bonds the town can sell now: how many years of income, and what each raises. */
    val bondsToSell = listOf(1, 3).filter { city.canSellBond(it) }.map { it to city.bondSize(it) }
    val inForce = Ordinance.entries.count { city.has(it) }
    val lawsCost = city.ordinanceCost()
    val lawsIncome = city.ordinanceIncome()

    /** Last month's money in and out, a line each. */
    val moneyIn = listOfNotNull(
        Triple(Glyph.Person, Res.string.tax_residential, s.residentialIncome),
        Triple(Glyph.Crate, Res.string.tax_commercial, s.commercialIncome),
        Triple(Glyph.Building, Res.string.tax_industrial, s.industrialIncome),
        if (s.officeIncome > 0) Triple(Glyph.Briefcase, Res.string.income_offices, s.officeIncome) else null,
        if (s.fareIncome > 0) Triple(Glyph.Bus, Res.string.income_fares, s.fareIncome) else null,
        if (s.duesIncome + s.tollIncome > 0) Triple(Glyph.Anchor, Res.string.income_dues, s.duesIncome + s.tollIncome) else null,
        if (s.ordinanceIncome > 0) Triple(Glyph.Gavel, Res.string.ordinance_cost, s.ordinanceIncome) else null,
        if (s.neighbourIncome > 0) Triple(Glyph.Arrows, Res.string.income_next_door, s.neighbourIncome) else null,
        if (s.tradeIncome > 0) Triple(Glyph.Crate, Res.string.income_trade, s.tradeIncome) else null,
    )
    val moneyOut = listOfNotNull(
        Triple(Glyph.Road, Res.string.upkeep_roads, s.roadUpkeep),
        if (s.railUpkeep > 0) Triple(Glyph.Rail, Res.string.upkeep_rail, s.railUpkeep) else null,
        if (s.waterUpkeep > 0) Triple(Glyph.Drop, Res.string.upkeep_water, s.waterUpkeep) else null,
        if (s.floodCost > 0) Triple(Glyph.Rain, Res.string.upkeep_flood, s.floodCost) else null,
        Triple(Glyph.Bolt, Res.string.upkeep_power, s.powerUpkeep),
        Triple(Glyph.Star, Res.string.police_station, s.policeUpkeep),
        Triple(Glyph.Flame, Res.string.fire_station, s.fireUpkeep),
        Triple(Glyph.Tree, Res.string.parks_and_leisure, s.parkUpkeep),
        if (s.schoolUpkeep > 0) Triple(Glyph.Cap, Res.string.upkeep_schools, s.schoolUpkeep) else null,
        if (s.healthUpkeep > 0) Triple(Glyph.Cross, Res.string.upkeep_health, s.healthUpkeep) else null,
        if (s.repairCost > 0) Triple(Glyph.Wrench, Res.string.upkeep_repairs, s.repairCost) else null,
        if (s.transitUpkeep > 0) Triple(Glyph.Tram, Res.string.upkeep_transit, s.transitUpkeep) else null,
        if (s.environmentUpkeep > 0) Triple(Glyph.Bin, Res.string.upkeep_garbage, s.environmentUpkeep) else null,
        if (s.disasterCost > 0) Triple(Glyph.Warn, Res.string.upkeep_disasters, s.disasterCost) else null,
        if (s.phoneUpkeep > 0) Triple(Glyph.Phone, Res.string.upkeep_phone, s.phoneUpkeep) else null,
        if (s.portUpkeep > 0) Triple(Glyph.Anchor, Res.string.upkeep_ports, s.portUpkeep) else null,
        if (s.neighbourCost > 0) Triple(Glyph.Arrows, Res.string.upkeep_next_door, s.neighbourCost) else null,
        if (s.ordinanceCost > 0) Triple(Glyph.Gavel, Res.string.ordinance_cost, s.ordinanceCost) else null,
        if (s.civicUpkeep > 0) Triple(Glyph.Civic, Res.string.upkeep_civic, s.civicUpkeep) else null,
        if (s.bondCost > 0) Triple(Glyph.Coins, Res.string.bonds, s.bondCost) else null,
    )
    val net = s.income - s.upkeep
    val nextMonth = city.nextMonth()
    val powerCapacity = s.powerCapacity
    val powerDemand = s.powerDemand
    val powerShort = s.powerShort
    val wasteCollected = s.wasteCollected
    val dumpRoom = s.dumpRoom
    val smog = s.smog
    val powerIn = s.powerIn
    val powerOut = s.powerOut
    val waterIn = s.waterIn
    val waterOut = s.waterOut
    val garbageIn = s.garbageIn
    val garbageOut = s.garbageOut
    val exportValue = s.exportValue
    val importValue = s.importValue
    val goodsFrom = s.fromNeighbours.sum()
    val goodsTo = s.toNeighbours.sum()
}

internal class DemandFigures(city: City, s: Stats) {
    constructor(city: City) : this(city, city.stats)

    val zones = city.demandParts().filter { city.allowsZone(it.zone) }
    val mixed = city.allowsZone(Zone.MIXED)
    val residentialTax = city.residentialTax
    val commercialTax = city.commercialTax
    val industrialTax = city.industrialTax
    val advice = city.advice
    val needsWayIn = city.needsWayIn()
    val wayIn = city.wayInNow
    val leisureExpected = city.leisureExpected()
    val leisure = s.leisure
    val unemployment = s.unemployment
    val vacant = s.vacant
    val emptyHomes = s.emptyHomes
    val movedIn = s.movedIn
    val commutersIn = s.commutersIn
    val commutersOut = s.commutersOut
}

internal class PeopleFigures(city: City, s: Stats) {
    constructor(city: City) : this(city, city.stats)

    val approval = city.approval
    val warming = city.warming
    val heatWavesLastYear = city.heatWavesLastYear
    val floodsLastYear = city.floodsLastYear
    val population = s.population
    val health = s.health
    val unemployment = s.unemployment
    val commute = s.commute
    val commutersOut = s.commutersOut
    val commutersIn = s.commutersIn
    val shoppingOut = s.shoppingOut
    val shoppingIn = s.shoppingIn
    val flow = s.flow
    val emptyHomes = s.emptyHomes
    val pricedOut = s.pricedOut
    val roughSleepers = s.roughSleepers
    val sheltered = s.sheltered
    val children = s.children
    val adults = s.adults
    val elderly = s.elderly
    val births = s.births
    val deaths = s.deaths
    val movedIn = s.movedIn
    val movedOut = s.movedOut
    val pupils = s.pupils
    val schoolPlaces = s.schoolPlaces
    val highSchoolPlaces = s.highSchoolPlaces
    val highSchoolPupils = s.highSchoolPupils
    val cared = s.cared
    val carePlaces = s.carePlaces
    val withPhone = s.withPhone
    val withBroadband = s.withBroadband
    val workingFromHome = s.workingFromHome
    val carbon = s.carbon
    val carbonPower = s.carbonPower
    val carbonTraffic = s.carbonTraffic
    val carbonWorks = s.carbonWorks
    val carbonHeating = s.carbonHeating
    val visitors = s.visitors
    val guests = s.guests
    val rooms = s.rooms
    val offences = s.offences
    val arrests = s.arrests
    val justice = s.justice
    val prisoners = s.prisoners
    val cells = s.cells
    val rackets = s.rackets
    val byWealth = s.byWealth.copyOf()
    val byMode = s.byMode.copyOf()
    val workersBy = s.workersBy.copyOf()
    val jobsBy = s.jobsBy.copyOf()
    val filledBy = s.filledBy.copyOf()
    val visitorsBy = s.visitorsBy.copyOf()
}

internal class OpinionFigures(city: City) {
    val approval = city.approval
    val era = city.era
    val scores = city.concerns.copyOf()

    /** The points of approval the town's hoard costs it, or null when it's too few to tell of. */
    val hoard = city.hoard().takeIf { it >= Balance.HOARD_TOLD }
    val petitions = city.petitions.toList()
    val grant = city.grant
    val grantSoFar = grant?.let { city.grantFigure(it.kind) } ?: 0
    val elections = city.elections
    val nextElection = city.nextElection()

    /** Whether the town has the people to hold one, and the vote if it were held now. */
    val enoughPeople = city.stats.population >= Balance.ELECTION_PEOPLE
    val vote = city.vote()
    val bondsHeld = city.bondsHeld()
    val grantsThisTerm = city.grantsThisTerm
    val maxTax = city.maxTax()

    /** The month a lost election's cap on taxes lifts, if there's one now. */
    val taxCapUntil = city.taxCapUntil.takeIf { it > city.monthNow }
}

/** [series] over the last twenty years by the month, or with [allYears] by the year since the start. */
internal class GraphFigures(city: City, series: Series, allYears: Boolean) {
    private val kept = city.history.yearsKept

    /** The first year there is, once there are enough to show by the year. */
    val firstYear = if (kept >= 2) city.history.yearAt(0) else null
    val yearly = allYears && kept >= 2
    val values = if (yearly) city.history.yearValues(series) else city.history.values(series)

    /** When each value is from, in months since the year 0. */
    val at = LongArray(values.size) { k ->
        if (yearly) city.history.yearAt(k) * 12L + 11 else city.history.dateOf(k).let { (y, m) -> y * 12L + m }
    }

    /** Each era that arrived in that time, and how far along it did. */
    val eras = city.chronicle.filter { it.event.kind == EventKind.EraArrived }.mapNotNull { t ->
        val month = t.year * 12L + t.month
        val era = t.event.era
        if (era == null || values.size < 2 || month <= at.first() || month > at.last()) null
        else (month - at.first()).toFloat() / (at.last() - at.first()) to era
    }
}
