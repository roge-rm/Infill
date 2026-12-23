package com.rm.infill.sim

/** The numbers the simulation is tuned with, in one place. Money is in the dollars of 1900. */
object Balance {
    /** Share of residents who work. */
    const val LABOUR_SHARE = 0.45

    /** Residents per shop job the town wants. */
    const val RESIDENTS_PER_SHOP_JOB = 7.0

    /** How often a lot that could take any size grows a building on one lot, and on two, in percent; the rest on four, so the big ones go up where there's room and the small ones fill the gaps. */
    const val ONE_LOT_SHARE = 30
    const val TWO_LOT_SHARE = 30

    /** Demand is worked out again this often, in days, between the turns of the month. */
    const val DEMAND_DAYS = 7

    /** Settlers who'd come anyway, before there are jobs to draw them, and more as the town gets known. */
    const val SETTLERS = 30
    const val SETTLERS_PER_RESIDENT = 0.02

    /** The outside market for the town's goods, in jobs: a base, a share of the town's size, and growth a year. */
    const val EXPORT_BASE = 40.0
    const val EXPORT_PER_RESIDENT = 0.32
    const val EXPORT_GROWTH = 0.02

    /** How much of that market a town with no road to the edge of the map, or on an island no port, can reach. */
    const val UNCONNECTED_EXPORTS = 0.4

    /** Tax rates start here, in percent, and demand is neutral at them. */
    const val DEFAULT_TAX = 7

    /** How much each point of tax above or below the default moves demand. */
    const val TAX_DEMAND = 0.08

    /** Monthly tax, per resident or job, at 1% tax. */
    const val RESIDENT_TAX = 0.06
    const val JOB_TAX = 0.08

    /** Monthly upkeep. */
    const val LINE_UPKEEP = 0.1
    const val HIGH_LINE_UPKEEP = 0.3

    // The telephone. An exchange's lines, by hand and once automatic, and from 1970; the tiles it reaches,
    // half that with no trunk line out of town, and the tiles broadband reaches from an exchange with fibre
    // out, and fast service from a fibre line; the years they come. A mast's reach. A business takes a line
    // for this many jobs. Lines' lives, mending, upkeep. What a phone and broadband are worth to homes and
    // businesses, faded in and then expected; the share of educated workers working from home on broadband
    // and fast service; how much quicker a fire's reported and a crime, in a town with phones.
    const val EXCHANGE_LINES = 1_000
    const val AUTOMATIC_LINES = 3_000
    const val DIGITAL_LINES = 10_000
    const val AUTOMATIC_YEAR = 1930
    const val DIGITAL_YEAR = 1970
    const val PHONE_REACH = 10
    const val DSL_REACH = 6
    const val FAST_REACH = 2
    const val FIBRE_YEAR = 1995
    const val BROADBAND_YEAR = 1995
    const val FAST_YEAR = 2005
    const val TOWER_REACH = 12
    const val JOBS_PER_LINE = 5
    const val COPPER_LIFE = 40
    const val FIBRE_LIFE = 30
    const val MEND_PHONE = 4
    const val MEND_DUCT = 8
    const val REPAIR_PHONE = 30L
    const val COPPER_UPKEEP = 0.1
    const val FIBRE_UPKEEP = 0.15
    const val EXCHANGE_UPKEEP = 50.0
    const val MAST_UPKEEP = 40.0
    const val PHONE_APPEAL = 6
    const val PHONE_NEEDED = 8
    const val BROADBAND_APPEAL = 6
    const val BROADBAND_NEEDED = 10
    const val WFH_YEAR = 2000
    const val WFH_BROADBAND = 15
    const val WFH_FAST = 30
    const val CALL_COVER = 30
    const val CALL_ARRESTS = 20

    // Power cable underground: upkeep a tile, the year high-voltage cable can be laid, the years it lasts,
    // and the days and money to find and mend a fault. Poles and pylons overhead take value off the land
    // next to them, within a tile and two.
    const val CABLE_UPKEEP = 0.2
    const val HIGH_CABLE_UPKEEP = 0.6
    const val HIGH_CABLE_YEAR = 1950
    const val CABLE_LIFE = 40
    const val HIGH_CABLE_LIFE = 50
    const val MEND_CABLE = 10
    const val REPAIR_CABLE = 120L
    const val POLE_VALUE = 4
    const val PYLON_VALUE = 10
    // Power stations' upkeep a month, standing idle; fuel is on top, by what they make.
    const val PLANT_UPKEEP = 25.0
    const val OIL_PLANT_UPKEEP = 30.0
    const val GAS_PLANT_UPKEEP = 40.0
    const val HYDRO_PLANT_UPKEEP = 60.0
    const val NUCLEAR_PLANT_UPKEEP = 500.0
    // Newer stations of their own: a dam, pumped storage, geothermal, a small reactor, long-duration storage,
    // landfill gas and biogas. A newer reactor is this many times less likely to have an accident.
    const val DAM_UPKEEP = 150.0
    const val PUMPED_UPKEEP = 80.0
    const val GEOTHERMAL_UPKEEP = 60.0
    const val SMALL_REACTOR_UPKEEP = 200.0
    const val LONG_STORAGE_UPKEEP = 60.0
    const val LANDFILL_GAS_UPKEEP = 10.0
    const val BIOGAS_UPKEEP = 30.0
    const val NEWER_REACTOR_SAFER = 4

    // Wind, solar and batteries: upkeep a month; the wind speeds a wind farm starts making power at and
    // makes its most at; how much of the sun a fully overcast sky keeps off; how much a wind farm's
    // noise takes off the land within a couple of tiles.
    const val WIND_UPKEEP = 40.0
    const val SOLAR_UPKEEP = 30.0
    const val BATTERY_UPKEEP = 50.0
    const val WIND_START = 15
    const val WIND_FULL = 60
    const val CLOUD_SHADE = 75
    const val WIND_VALUE = 6

    /** What a highway's noise takes off the land within two tiles of it. */
    const val HIGHWAY_VALUE = 14

    // On the water: upkeep a month; how much more wind there is offshore, in wind speed; how many days the
    // tide takes to come round to the same hour, the least it's running at, and how far from the map's edge
    // tidal water reaches up an estuary.
    const val RIVER_TURBINE_UPKEEP = 8.0
    const val TIDAL_UPKEEP = 60.0
    const val OFFSHORE_UPKEEP = 90.0
    const val OFFSHORE_WIND_GAIN = 15
    const val TIDE_DAYS = 15
    const val TIDE_LEAST = 15
    const val TIDE_REACH = 10
    // Fuel a month for each megawatt made, which sets the order the grid runs them in.
    const val COAL_FUEL = 3.5
    const val GAS_FUEL = 4.0
    const val OIL_FUEL = 5.5
    const val NUCLEAR_FUEL = 0.5
    const val SUBSTATION_UPKEEP = 10.0

    // Power: the evening peak above the day's average, in percent; what's lost per thousand for each tile
    // along ordinary lines; what a substation passes, in watts; the year high-voltage lines come in;
    // watts a month for each rider on electric transit; the least a station smokes, in percent of full.
    const val EVENING_PEAK = 15
    const val LINE_LOSS = 4
    /** What an ordinary line carries before it's overloaded, in kilowatts, and how much more it loses a step past that, per thousand. */
    const val LINE_RATING = 8_000
    const val OVERLOAD_LOSS = 15
    const val SUBSTATION_RATING = 20_000_000
    const val HIGH_LINE_YEAR = 1920
    const val TRACTION_W = 40
    const val IDLE_FUMES = 25

    // Rivers: how far sewage spreads upstream against the flow, and how much further downstream; works' waste, per job, by water.
    const val UPSTREAM = 1
    const val DOWNSTREAM_REACH = 2
    const val WORKS_FOUL = 2

    // Smog: how much of the town's pollution hangs in still air, more in the cold and fog; what it costs health and appeal.
    const val SMOG_COLD = 150
    const val SMOG_FOG = 130
    const val SMOG_HEALTH = 6
    const val SMOG_APPEAL = 8
    const val SMOG_WARNING = 60
    /** The fewest built tiles smog is spread over. */
    const val SMOG_TOWN = 300

    // Heat: green or water within reach of a tile cools it this much each; what a hot summer home loses in appeal.
    const val HEAT_REACH = 2
    const val GREEN_COOLS = 8
    const val HEAT_APPEAL = 16
    const val STREET_TREE_UPKEEP = 0.1
    const val STREET_TREE_VALUE = 4
    const val STREET_TREE_SOAK = 15

    // Contaminated land: what living by brownfield or a dump costs health, and a dump's land value.
    const val CONTAMINATED_HEALTH = 10
    const val DUMP_HEALTH = 5
    const val DUMP_VALUE = 30

    // Garbage: a dump's room in kilograms, what an incinerator and a recycling centre take a month, how far they reach,
    // recycling's share of what it's given, upkeep, and what going uncollected costs appeal, health and the street.
    const val DUMP_ROOM = 30_000_000
    const val INCINERATOR_TAKES = 600_000
    const val RECYCLING_TAKES = 300_000
    const val GARBAGE_REACH = 60
    /** Below this many people, each home burns or buries its own garbage. */
    const val GARBAGE_TOWN = 1500
    /** A dump this close to full, in kilograms, counts as full. */
    const val DUMP_FULL = 200_000
    const val RECYCLED = 30
    const val DUMP_UPKEEP = 20.0
    const val INCINERATOR_UPKEEP = 80.0
    const val RECYCLING_UPKEEP = 60.0
    const val INCINERATOR_FUMES = 25
    // Garbage by era. A transfer station's reach, from which it takes garbage on to anywhere in town. A compost yard's
    // reach, what it takes a month and its share of what it's given. What the newer recycling sells, a tonne. How far
    // landfill gas reaches for a dump, and how full the dump has to be (one part in this); how far biogas reaches for
    // sewage or compost. Upkeep.
    const val TRANSFER_REACH = 12
    const val COMPOST_REACH = 20
    const val COMPOST_TAKES = 200_000
    const val COMPOSTED = 20
    const val MATERIALS_PRICE = 0.12
    const val LANDFILL_GAS_REACH = 2
    const val GASSY_SHARE = 10
    const val BIOGAS_REACH = 4
    const val TRANSFER_UPKEEP = 25.0
    const val COMPOST_UPKEEP = 15.0
    const val UNCOLLECTED_APPEAL = 6
    const val UNCOLLECTED_HEALTH = 6
    const val UNCOLLECTED_GRIME = 12

    // Disasters. Each chance is for normal; "fewer" halves it.
    // Gales: the chance in a hundred each power line, wire, tree and street tree comes down; days and cost to mend a line.
    const val GALE_DOWN = 3
    const val MEND_LINE = 3
    const val REPAIR_LINE = 20L
    // Blizzards: snow this heavy in this much wind, and the days the roads are snowed in, a day less for each bus garage.
    const val BLIZZARD = 85
    const val BLIZZARD_DAYS = 4
    const val BLIZZARD_WIND = 65
    // Heat waves (as hot as the climate's [Climate.heatWave]): what a hot home loses in health; elderly deaths a month
    // per thousand for each 10 of heat.
    const val HEAT_HEALTH = 10
    const val HEAT_DEATHS = 2
    const val HEAT_WAVE_PEAK = 15
    const val HOT_HOME = 100
    // Industrial accidents: the chance in a million each month for heavy works, and a nuclear station's.
    const val ACCIDENT_PPM = 200
    const val NUCLEAR_PPM = 5
    const val NUCLEAR_WEAR_PPM = 200
    const val NUCLEAR_REACH = 6
    const val NUCLEAR_BILL = 500_000L
    const val SPILL_FOUL = 200
    // Earthquakes: the chance in a million each month, how far one reaches, and what it costs a building it damages.
    const val QUAKE_PPM = 2_083
    const val QUAKE_REACH = 14
    const val QUAKE_BILL = 200L
    const val MEND_QUAKE = 20
    const val MEND_EXPLOSION = 45
    const val BUILDING_CODES = 1935
    // Epidemics: the chance in a million each month of one starting, deaths a month per thousand among children and the
    // elderly in a stricken home, and what it costs its health.
    const val EPIDEMIC_PPM = 1_500
    const val EPIDEMIC_HEALTH = 25
    const val EPIDEMIC_CHILD_DEATHS = 15
    const val EPIDEMIC_ELDERLY_DEATHS = 60

    /**
     * Medicine: from [ANTIBIOTICS_YEAR] an epidemic kills half as many; from
     * [VACCINES_YEAR] a child is [VACCINE_CHILDREN] percent as likely to die of
     * one and outbreaks are [VACCINE_OUTBREAKS] percent as likely. Water is
     * chlorinated from [CHLORINE_YEAR], and consumption cured from [CURE_YEAR],
     * each then [RARER] percent as likely to break out.
     */
    const val ANTIBIOTICS_YEAR = 1945
    const val VACCINES_YEAR = 1955
    const val VACCINE_CHILDREN = 40
    const val VACCINE_OUTBREAKS = 60
    const val CHLORINE_YEAR = 1915
    const val CURE_YEAR = 1947
    const val RARER = 20

    /** How far land round a hydro station goes under its reservoir. */
    const val RESERVOIR_REACH = 2
    const val POLICE_UPKEEP = 40.0
    const val FIRE_UPKEEP = 45.0
    const val PARK_UPKEEP = 0.5

    /** How far a fully funded station reaches, in tiles. Less money, less reach, down to 40% of it. */
    const val POLICE_REACH = 14
    const val FIRE_REACH = 12

    // Once they have motors, fire engines and police cars drive from their stations: full cover within the
    // first of these many seconds by road, fading to none at the second. Police cars from this year.
    const val FIRE_RESPONSE_FULL = 360
    const val FIRE_RESPONSE_MOST = 600
    const val POLICE_RESPONSE_FULL = 360
    const val POLICE_RESPONSE_MOST = 600
    const val PATROL_CAR_YEAR = 1920

    // Crowding: how far past its places a school or doctor takes people in, in percent; each then gets
    // the share its places make of those it takes.
    const val OVERFILL = 140

    // The new services. A volunteer hall's strength against a fire station's, in percent. Ladders from
    // 1905, without which a tall building's fire can't be fought. Ambulances: health they add at full cover,
    // and the share of adult and elderly deaths they save. A nursing home's places and the share of its
    // residents' deaths it saves. A library's reach and the schooling it adds. A college's places and reach,
    // and the appeal it lends offices nearby.
    const val VOLUNTEER_STRENGTH = 50
    const val LADDER_YEAR = 1905
    const val AMBULANCE_HEALTH = 8
    const val AMBULANCE_SAVES = 25
    const val NURSING_PLACES = 150
    const val NURSING_REACH = 14
    const val NURSING_SAVES = 30
    const val LIBRARY_REACH = 10
    const val LIBRARY_SCHOOLING = 15
    /** However many libraries are near, in percent of one fresh library: the best a newer kind gives. */
    const val LIBRARY_MOST = 133
    const val COLLEGE_PLACES = 600
    const val COLLEGE_REACH = 30
    const val COLLEGE_OFFICES = 8

    // Civic buildings. The share of the ordinances' cost a town hall, city hall and civic centre save,
    // in percent. A post office's reach and the appeal it lends shops and offices.
    val HALL_SAVES = intArrayOf(10, 15, 20)
    const val POST_REACH = 10
    const val POST_APPEAL = 3

    // More schooling. The little ones are a share of a home's children (one in this), as teens are; a
    // kindergarten's places and reach, and the schooling it adds. A junior high's places and reach: it
    // takes the younger half of the teens. A vocational school's places and reach. A central library's
    // reach and the schooling it adds, over the local library's. The universities' and community
    // colleges' places and reach, and a research campus's reach and the appeal it lends offices.
    const val LITTLE = 4
    const val KINDERGARTEN_PLACES = 60
    const val KINDERGARTEN_REACH = 8
    const val KINDERGARTEN_SCHOOLING = 10
    const val JUNIOR_PLACES = 300
    const val JUNIOR_REACH = 14
    const val VOCATIONAL_PLACES = 300
    const val VOCATIONAL_REACH = 20
    const val CENTRAL_REACH = 24
    const val CENTRAL_SCHOOLING = 8
    const val UNIVERSITY_PLACES = 1_500
    const val UNIVERSITY_REACH = 40
    const val COMMUNITY_COLLEGE_PLACES = 300
    const val COMMUNITY_COLLEGE_REACH = 20
    const val CAMPUS_REACH = 20
    const val CAMPUS_OFFICES = 10

    // More health. A sanatorium's reach, the health it adds and how much less an epidemic spreads near
    // it, in percent. With a public health office, the share of outbreaks that still start and of
    // the homes they'd have reached.
    const val SANATORIUM_REACH = 16
    const val SANATORIUM_HEALTH = 4
    const val SANATORIUM_SPREAD = 40
    const val HEALTH_OFFICE_OUTBREAKS = 50
    const val HEALTH_OFFICE_SPREAD = 70

    // More police and fire. How far a fireboat reaches, and how near the water what it covers has to be.
    // How long the crossings hold traffic up with traffic police on point duty, in percent.
    const val FIREBOAT_REACH = 20
    const val FIREBOAT_SHORE = 3
    const val POINT_DUTY = 75

    // Upkeep a month.
    const val VOLUNTEER_UPKEEP = 8.0
    const val LADDER_UPKEEP = 40.0
    const val AMBULANCE_UPKEEP = 35.0
    const val NURSING_UPKEEP = 40.0
    const val LIBRARY_UPKEEP = 12.0
    const val COLLEGE_UPKEEP = 150.0

    // Crime by kind. The share of theft and vice, in percent, full police cover puts off. Rackets from 1920: how much
    // of the theft and vice where justice fails feeds them a month (one part in this), how much they fade a
    // month anyway and with a fully staffed police headquarters, and how much they put businesses off.
    const val THEFT_POLICE = 60
    const val VICE_POLICE = 55
    /** Vice for the square root of the people within three tiles, in tenths. */
    const val VICE_PEOPLE = 12
    const val SHOP_THEFT = 12
    const val NIGHTLIFE = 12
    const val RACKETS_YEAR = 1920
    const val RACKETS_GROW = 10
    const val RACKETS_FADE = 2
    const val DETECTIVES = 14
    const val RACKETS_APPEAL = 6

    // Justice. People times crime over 255, over this, are the offences a month; this share of those in
    // police cover end in an arrest. A police station hears this many cases a month and holds this many,
    // a courthouse hears this many and a jail holds this many. This share of the cases heard end in a
    // sentence, of this many months on average. Crime is up to this much more, in percent, where no
    // arrest sticks. A jail takes this much off land value within this many tiles.
    const val OFFENCE_SHARE = 10
    const val ARREST_SHARE = 60
    const val LOCKUP_CASES = 15
    const val CELLS = 10
    const val COURT_CASES = 150
    const val JAIL_PLACES = 400
    const val CONVICTED = 70
    const val SENTENCE = 6
    const val JUSTICE_SLACK = 30
    const val JAIL_VALUE = 15
    const val JAIL_REACH = 3

    // Upkeep a month.
    const val HQ_UPKEEP = 120.0
    const val COURT_UPKEEP = 80.0
    const val JAIL_UPKEEP = 150.0

    // A service past its expected life works at less, by half a point a point of wear past it, down to this;
    // renovating one costs this share of its price and shuts it for this many days.
    const val WORN_SERVICE = 60
    const val RENOVATE_SHARE = 30
    const val RENOVATE_DAYS = 30

    /**
     * A service of an older kind (see [Lineage]): it loses DATE_STEP percent
     * for each newer kind, coming in over DATE_RAMP_YEARS from the year it
     * came, to no less than DATE_FLOOR. Renovating it into the newest kind
     * costs UPGRADE_SHARE percent of the new kind's price.
     */
    const val DATE_STEP = 20
    const val DATE_RAMP_YEARS = 20
    const val DATE_FLOOR = 50
    const val UPGRADE_SHARE = 60
    /** A service runs at no less than this share of its strength, however short of staff the town is. */
    const val LEAST_STAFF = 30
    /** A shop, works, office or farm under this percent staffed for STAFF_MONTHS months in a row stops growing and may come down a rung. */
    const val STAFF_LOW = 40
    const val STAFF_MONTHS = 6
    /** Percent of a shop, works, office or farm's tax it pays with no staff at all; the rest goes by its staffing. */
    const val STAFF_PAY = 50
    /** From this many people on, works and farms only go up where the town has the workers for them. */
    const val JOBS_FIRST = 10_000
    /**
     * How many jobs may go begging before no more works or farms go up, since open jobs bring people in: this many at
     * JOBS_FIRST people, fewer the bigger the town, and never under this percent of its workers.
     */
    const val JOBS_AHEAD = 1500
    const val JOBS_AHEAD_SHARE = 10
    /** Inspect gives the reason for a work building under this percent staffed. */
    const val STAFF_WARN = 60

    /** Motor fire engines, from this year, reach further. */
    const val MOTOR_FIRE_YEAR = 1915
    const val MOTOR_FIRE_REACH = 18

    /** Chance in ten thousand each month that a building catches fire with no fire station near, in 1900. */
    const val FIRE_CHANCE = 10
    const val FIRE_CHANCE_INDUSTRY = 25

    /** How much more readily a wooden first-rung building catches, and how much less a solid one, in percent. */
    const val WOODEN_FIRE = 140
    const val SOLID_FIRE = 60

    /** Chance in a hundred each day that a fire spreads to a building next to it. */
    const val FIRE_SPREAD = 4

    /** How many days a fire burns, and up to how many more: a minute or two at normal speed. */
    const val FIRE_DAYS = 3
    const val FIRE_DAYS_MORE = 4

    /** The weather changes every this many days: a few spells in each month's day and night. */
    const val WEATHER_DAYS = 5

    /** Fire cover at which a burning building is saved, damaged, rather than lost. */
    const val FIRE_SAVED = 80

    /** Growth a month can't go past, as a share of what the zone has, with a floor for small towns. */
    const val GROWTH_SHARE = 0.2
    const val GROWTH_FLOOR = 60

    /** Road upkeep over water is this many times as much. */
    const val BRIDGE_UPKEEP = 3.0

    /** Shopping trips a month: one for this many residents, and how many a shop job serves. */
    const val RESIDENTS_PER_SHOPPER = 4
    const val SHOPPERS_PER_SHOP_JOB = 8

    /** Loads of freight a month for every ten jobs at a works. */
    const val FREIGHT_PER_TEN_JOBS = 3

    /** Longest trip anyone makes to work or the shops, and for freight, in seconds. */
    const val LONGEST_TRIP = 90 * 60
    const val LONGEST_FREIGHT = 3 * 3_600

    /**
     * What a commute does to a home's appeal: nothing up to [FINE_COMMUTE]
     * minutes, then a point for every two minutes more, up to [LONG_COMMUTE].
     * No job in reach at all costs [NO_COMMUTE].
     */
    const val FINE_COMMUTE = 15
    const val LONG_COMMUTE = 15
    const val NO_COMMUTE = 15

    /** A point of appeal to a shop for this many trips a month past its door, up to [PASSING_TRADE]. */
    const val TRIPS_PER_PASSING_POINT = 40
    const val PASSING_TRADE = 10

    /** What it costs a works' appeal when its freight can't get out. */
    const val FREIGHT_STUCK = 15

    /** Monthly upkeep of a tile of track, a station and a freight yard. */
    const val RAIL_UPKEEP = 0.6
    const val STATION_UPKEEP = 25.0
    const val YARD_UPKEEP = 40.0

    /** Seconds for a train to cross a tile, and the wait for one at a station. */
    const val RAIL_TIME = 6
    const val RAIL_WAIT = 300

    /** Seconds a road trip loses at a level crossing. */
    const val CROSSING_DELAY = 20

    /** And at one across a highway, where fast traffic has to come to a stop for the train. */
    const val HIGHWAY_CROSSING_DELAY = 90

    /** Passengers or loads a day that make a train's worth, for how busy a line looks. */
    const val TRAIN_LOAD = 8

    /** The outside market with a freight yard on a line to the edge, and settlers with a station on one. */
    const val RAIL_EXPORTS = 1.3
    const val RAIL_SETTLERS = 1.5

    // A freight terminal on a line to the edge: the outside market, more than a yard's; how far works feel the
    // pull of one and how much; a little more again with a port it's near, so containers go ship to train; and
    // its monthly upkeep.
    const val TERMINAL_EXPORTS = 1.6
    const val TERMINAL_REACH = 10
    const val TERMINAL_APPEAL = 8
    const val PORT_RAIL_REACH = 8
    const val PORT_RAIL_EXPORTS = 1.1
    const val TERMINAL_UPKEEP = 150.0

    // Ports: the outside market with a port ships reach, by how big a port it is (none, a wharf, docks, a container
    // port); coal and fuel oil brought in by ship, against the usual markup; what the town charges a load through
    // a port and a visitor off a ship; and each kind of port's monthly upkeep.
    val PORT_EXPORTS = doubleArrayOf(1.0, 1.15, 1.3, 1.6)
    const val PORT_IMPORT_MARKUP = 1.2
    const val PORT_DUE = 0.4
    const val SEA_VISITOR_DUE = 0.5
    val PORT_UPKEEP = doubleArrayOf(0.0, 30.0, 80.0, 250.0)

    // Airports, by size (none, an airfield, an airport, a big one): visitors a day they can bring, office jobs they
    // draw, settlers they bring as a share more, how far their noise carries and what it takes off the land and off
    // homes' appeal at its worst, upkeep a month, and loads of air freight a month they can take. What the town
    // takes in landing fees for each visitor and each load.
    val AIR_VISITORS = intArrayOf(0, 20, 150, 600)
    val AIR_OFFICES = intArrayOf(0, 10, 80, 300)
    val AIR_SETTLERS = doubleArrayOf(1.0, 1.05, 1.15, 1.3)
    val AIR_NOISE_REACH = intArrayOf(0, 2, 5, 8)
    val AIR_NOISE = intArrayOf(0, 6, 20, 35)
    val AIR_UPKEEP = doubleArrayOf(0.0, 40.0, 300.0, 1200.0)
    val AIR_CARGO = intArrayOf(0, 0, 40, 200)
    const val LANDING_FEE = 1.0
    const val AIR_CARGO_FEE = 2.0

    // Ships: what a step costs a ship, and more for each bit of shore beside it, so they keep to the middle; loads
    // that make a ship's worth, for how many come.
    const val SHIP_STEP = 10
    const val SHIP_SHORE = 4
    const val SHIP_LOAD = 40
    /** What waiting for a bridge to open costs a ship's way, against a step of open water. */
    const val SHIP_WAIT = 30
    // Bridges: a worn one is posted against trucks at this much wear, and shut as unsafe at this much; how a shut
    // one's marked; days a long high one stays shut after a gale; loads of trucks in a month that wear a bridge a
    // month more. A lifting bridge holds the traffic this many seconds on average for each ship a month, and at
    // most this long. Tolls: the cents to cross to start with and at most, and the seconds each cent puts a driver off.
    const val POSTED_WEAR = 70
    const val UNSAFE_WEAR = 100
    const val SHUT_UNSAFE = 255
    const val GALE_SHUT_DAYS = 2
    const val TRUCK_WEAR_LOADS = 300
    const val LIFT_DELAY = 4
    const val LIFT_MAX = 60
    const val TOLL_CENTS = 25
    const val TOLL_MOST = 200
    const val TOLL_SECONDS_PER_CENT = 4

    // Tunnels: road tunnels from this year; their upkeep a tile, more for the fans and pumps of a road one; and how
    // far from a tunnel power has to be to keep its pumps going.
    const val ROAD_TUNNEL_YEAR = 1920
    const val ROAD_TUNNEL_UPKEEP = 2.0
    const val RAIL_TUNNEL_UPKEEP = 1.0

    /** Ships burn coal and smoke until this year, and trains run on steam until this one. */
    const val STEAM_UNTIL = 1950
    const val STEAM_TRAINS_UNTIL = 1955

    /** Street lamps burn gas until the first year, then electric bulbs, sodium from the second and LED from the third. */
    val LAMP_YEARS = intArrayOf(1920, 1960, 2000)

    // Warming: the world's from this year, in tenths of a degree a decade; the town's own share at most, in tenths,
    // and its carbon, in tonnes, for each tenth.
    const val WARMING_FROM = 1980
    /** The Future era asks for carbon a person a month no more than this, in kilograms. */
    const val FUTURE_CARBON = 500L
    const val WARMING_PER_DECADE = 3
    const val TOWN_WARMING_MOST = 3
    const val CARBON_PER_TENTH = 2_000_000L

    // Carbon a month: hours in a month; tonnes for each point of a works' pollution; for each hundred thousand
    // vehicle-tiles at a hundred percent of the year's fumes; and for heating, in hundredths of a tonne a person for
    // each degree below [HEATING_BELOW]. On the map, the square root of the tonnes times this, and how much more a
    // road's counts, since it's spread along the road.
    const val HOURS_A_MONTH = 720L
    const val WORKS_CARBON = 2L
    const val TRAFFIC_CARBON = 12L
    const val HEATING_BELOW = 12
    const val HEATING_CARBON = 3L
    const val CARBON_MAP_SCALE = 12.0
    const val ROAD_CARBON_SHOW = 20L

    // Cooling the town: cool roofs and paving from this year cut what roofs and paving give off to this share; green
    // roofs from this year count as this share of green, and hold this share of the rain off a roof; what each costs
    // a building a month; what green roofs add to homes' appeal; and how much more a park cools from this year (splash
    // pads and shade).
    const val COOL_ROOF_YEAR = 1990
    const val COOL_ROOF_HEAT = 60
    const val GREEN_ROOF_YEAR = 2000
    const val GREEN_ROOF_GREEN = 50
    const val GREEN_ROOF_RAIN = 30
    const val COOL_ROOF_UPKEEP = 0.1
    const val GREEN_ROOF_UPKEEP = 0.3
    const val GREEN_ROOF_APPEAL = 3
    const val PARK_COOLS_YEAR = 1970
    const val PARK_COOLS_MORE = 50
    // Cooling centres: people they take in a heat wave, how far, and the share of heat deaths they save; their upkeep.
    const val COOLING_PLACES = 2_500
    const val COOLING_REACH = 10
    const val COOLING_SAVES = 75
    const val COOLING_UPKEEP = 10.0
    /** In a district with cool or green roofs, homes need this much less air conditioning. */
    const val COOL_ROOF_POWER = 15

    /** Towers need a ladder company this close, in the ladder cover's terms. */
    const val TOWER_LADDER = 60

    /**
     * A building the zoning no longer allows stays until it's this many years
     * old, then comes down at one chance in [NONCONFORMING_ODDS] a month.
     */
    const val NONCONFORMING_YEARS = 30
    const val NONCONFORMING_ODDS = 120

    /** What clearing a building pays its owners for each place in it, at middling land value: homes, shops and offices, works and farms. */
    const val WORTH_HOME = 60
    const val WORTH_SHOP = 80
    const val WORTH_WORKS = 50

    /** An empty home is worth this share, in percent; a heritage building twice as much. */
    const val WORTH_EMPTY = 25
    const val HERITAGE_WORTH = 2

    /**
     * Neighbours upset by a clearing: as far as [UPSET_REACH], or
     * [HERITAGE_UPSET_REACH] for heritage outside a district. [UPSET] at once,
     * [UPSET_MORE] for each clearing after, fading [UPSET_FADE] a month; a
     * home loses a point of appeal for each [UPSET_APPEAL].
     */
    const val UPSET_REACH = 4
    const val HERITAGE_UPSET_REACH = 12
    const val UPSET = 100
    const val UPSET_MORE = 20
    const val UPSET_FADE = 5
    const val UPSET_APPEAL = 8

    /**
     * The status line: a shortage of power or water this many percent of
     * what's wanted, a zone this wanted, a sample of this many of its lots,
     * and garbage collected under this percent.
     */
    const val ADVICE_SHORT = 5
    const val ADVICE_DEMAND = 20
    const val ADVICE_SAMPLE = 60
    const val ADVICE_GARBAGE = 80
    /** Works and farms are told there's nobody to work in more of them with fewer hands to spare than this. */
    const val ADVICE_HANDS = 50
    /** A wanted zone is told of its brownfield when this percent of its lots lie empty on it, and at least this many. */
    const val ADVICE_FOULED = 25
    const val ADVICE_FOULED_LOTS = 12
    /** Dumps with room for this many months of the town's garbage have room enough. */
    const val ADVICE_DUMP_MONTHS = 6

    /**
     * Commuters a month a link over the border carries: for a road, this
     * percent of its capacity, and for a track, so many by train.
     */
    const val COMMUTERS_PER_CAPACITY = 50
    const val RAIL_LINK_COMMUTERS = 1500

    /** Loads of goods a month a link carries: for a road, this percent of its capacity, and for a track, so many. */
    const val LOADS_PER_CAPACITY = 10
    const val RAIL_LINK_LOADS = 600

    /**
     * What a link carries for the neighbours: a high-voltage line, in
     * kilowatts (an ordinary line carries its rating), a main, water for so
     * many people, and a road, tonnes of garbage a month.
     */
    const val HIGH_LINK_KW = 50_000
    const val MAIN_LINK_WATER = 3_000
    const val GARBAGE_LINK_TONNES = 300

    /**
     * Prices between towns: a megawatt at the peak for a month, water for a
     * hundred people, a tonne of garbage tipped. About twice what each costs
     * the town selling it, so a deal pays both sides.
     */
    const val POWER_PRICE = 8.0
    const val WATER_PRICE = 2.0
    const val DUMP_FEE = 0.5

    /**
     * What drifts over a border: a share of the neighbours' smog, and of the
     * pollution and noise along their edge, carried this many tiles in, and
     * of the foulness of a river coming down from them.
     */
    const val SMOG_DRIFT = 30
    const val NUISANCE_DRIFT = 70
    const val NUISANCE_REACH = 6
    const val FOUL_DRIFT = 60

    /** Water meeting the map's edge along this many tiles is open sea, which rivers run down to. */
    const val SEA_EDGE = 24

    /** How far in from the edge water has to reach to count as the sea there. */
    const val SEA_DEPTH = 5

    /** Homes for each shop job in a mixed building, roughly, for sharing demand between zones. */
    const val MIXED_PEOPLE_PER_JOB = 3

    /** From 2000, homes over shops near a tram or bus stop are wanted more: transit-oriented. */
    const val MIXED_TRANSIT_FROM = 2000
    const val MIXED_TRANSIT_APPEAL = 10

    /** People forced out of town put off settlers, by up to this share in percent, fading a twelfth a month. */
    const val DISPLACED_MOST = 50

    /** Jets from this year at the big airports. */
    const val JET_YEAR = 1960

    // Visitors, on an average day: some come to any town, more to a bigger one, and more for its parks and heritage.
    // Most can come by road once there are cars; trains, ships and planes bring more. They stay in hotels if
    // there's room, a share of them, and spend more than people who live here; day trippers spend less.
    const val VISITORS_BASE = 20.0
    const val VISITORS_PER_RESIDENT = 0.02
    const val PARK_DRAW = 1.5

    /**
     * Green space: the most the parks and gardens within four tiles add to
     * the land's value, and the years planted woodland takes to come into
     * its own.
     */
    const val PARK_VALUE_CAP = 32
    const val BIG_PARK_VALUE_CAP = 40
    const val WOODLAND_MATURES = 15

    /**
     * Leisure (see [Leisure]): a home's score is its green, sport and culture
     * nearby, each up to 100, weighed by what people want in the year
     * (LEISURE_WEIGHTS: green, sport and culture in percent at each of
     * LEISURE_YEARS), against what they expect then (LEISURE_EXPECTED).
     * Each point over moves the home's appeal by LEISURE_APPEAL tenths of a
     * point, up to LEISURE_MOST, by LEISURE_DENSITY percent for a home on
     * rural or low, medium, and high or tower land: dense homes have no
     * yards of their own. Each point short takes LEISURE_LACK tenths of a
     * point, down to LEISURE_LEAST.
     */
    val LEISURE_YEARS = intArrayOf(1900, 1950, 1980, 2030)
    val LEISURE_WEIGHTS = arrayOf(intArrayOf(45, 20, 35), intArrayOf(30, 35, 35), intArrayOf(35, 35, 30), intArrayOf(45, 30, 25))
    val LEISURE_EXPECTED = intArrayOf(5, 20, 28, 38)
    const val LEISURE_APPEAL = 3
    const val LEISURE_LACK = 1
    const val LEISURE_LEAST = -3
    const val LEISURE_MOST = 14
    val LEISURE_DENSITY = intArrayOf(50, 100, 150)

    /** Green and sport nearby make a home healthier, a point for every LEISURE_HEALTH of them, up to LEISURE_HEALTH_MOST. */
    const val LEISURE_HEALTH = 25
    const val LEISURE_HEALTH_MOST = 7

    /** Sport for the young cuts theft by up to LEISURE_THEFT percent where there's plenty of it. */
    const val LEISURE_THEFT = 15

    /** Homes held back for want of appeal are told it's leisure they lack when they have this much less than people expect. */
    const val ADVICE_LEISURE = 10

    /** Culture nearby draws custom: shops gain a point for every CULTURE_SHOPS of it, up to CULTURE_SHOPS_MOST; offices the same. */
    const val CULTURE_SHOPS = 25
    const val CULTURE_SHOPS_MOST = 5
    const val CULTURE_OFFICES = 40
    const val CULTURE_OFFICES_MOST = 3

    /**
     * Ordinances (see [Ordinance]): what the paying ones bring in, in cents
     * a month: licence fees for each shop job, fines and dog licences for
     * each person, meters for each shop and office job, the congestion
     * charge for each person, and the carbon price for each tonne.
     */
    const val LIQUOR_FEE = 40
    const val LATE_FEE = 30
    const val FINES = 1
    const val METERS = 20
    const val DOG_FEE = 5
    const val CONGESTION_FEE = 3
    const val CARBON_FEE = 10

    /** What the ordinances do, in percent of what would be: see where each is read. */
    const val CODE_FIRES = 70
    const val CODE_SPREAD = 80
    const val HEALTH_ACT = 3
    const val HEALTH_ACT_CHILDREN = 90
    const val SMOKE_ABATED = 85
    const val SMOKE_ABATEMENT_APPEAL = 3
    const val LICENSED_VICE = 90
    const val SUNDAY_VICE = 85
    const val SUNDAY_APPEAL = 4
    const val CURFEW_THEFT = 90
    const val CURFEW_APPEAL = 2
    const val DAYLIGHT_PEAK = 97
    const val DRY_VICE = 70
    const val DRY_RACKETS = 160
    const val SPEED_NOISE = 85
    const val METER_DRIVERS = 97
    const val MEALS_SCHOOLING = 120
    const val MEALS_HEALTH = 3
    const val FLUORIDE_HEALTH = 2
    const val DOG_PARKS = 110
    const val QUIET_NOISE = 80
    const val QUIET_APPEAL = 2
    const val CLEAN_AIR_FUMES = 75
    const val CLEAN_AIR_FUEL = 110
    const val DEPOSIT_WASTE = 92
    const val ART_CULTURE = 115
    const val ART_DRAW = 105
    const val PROTECTED_TREES = 3
    const val ENERGY_CODE_DRAW = 92
    const val CURBSIDE_RECYCLED = 150
    const val LATE_APPEAL = 4
    const val LATE_CULTURE = 110
    const val LATE_VICE = 110
    const val HEAT_PLAN_DEATHS = 70
    const val SMOKING_HEALTH = 3
    const val SMOKING_APPEAL = 1
    const val CHARGE_DRIVERS = 92
    const val CHARGE_APPEAL = 2
    const val CARBON_FUEL = 125
    const val HERITAGE_DRAW = 4.0
    const val ROAD_VISITORS = 30
    const val ROAD_VISITORS_BY_CAR = 150
    const val RAIL_VISITORS = 60
    val SEA_VISITORS = intArrayOf(0, 20, 150, 0)
    const val STAY_SHARE = 50
    const val ROOMS_PER_JOB = 3
    const val GUEST_SPEND = 150
    const val TRIPPER_SPEND = 80
    /** How far a hotel looks for parks to please its guests, in tiles. */
    const val HOTEL_PARKS = 4

    /** Monthly upkeep of a tile of pipe, and of each part of the waterworks. */
    const val PIPE_UPKEEP = 0.15
    const val PUMP_UPKEEP = 30.0
    const val WELL_UPKEEP = 10.0
    const val TOWER_UPKEEP = 8.0
    const val OUTFALL_UPKEEP = 5.0
    const val SEWAGE_WORKS_UPKEEP = 40.0
    const val TREATMENT_UPKEEP = 120.0

    /** People a pumping station and a well field supply, residents and workers alike. */
    const val PUMP_SUPPLY = 3_000
    const val WELL_SUPPLY = 800

    /** How far water goes along the mains from a source or a tower before the pressure's too low, in tiles. */
    const val PRESSURE_REACH = 30

    /** How near a building has to be to a main or a sewer to be on it, in tiles: as far as a road reaches. */
    const val PIPE_REACH = 3

    /** How far sewage spreads through the water from an outfall, in tiles, and how much there is for every hundred people. */
    const val FOUL_REACH = 20
    const val FOUL_PER_HUNDRED = 6

    /** Fire cover mains water adds, for the hydrants. */
    const val HYDRANT_COVER = 90

    /** Monthly upkeep of a storm pond and a storm outfall. */
    const val POND_UPKEEP = 4.0
    const val STORM_OUTFALL_UPKEEP = 3.0

    /**
     * Stormwater. Rain runs off each tile by its share of hard surface, and
     * snowmelt this many times over for each point of snow cover lost. The soft
     * ground around soaks up [ABSORB] percent of the rain that falls on it; what
     * neither soaks up nor drains away within [FLOOD_AREA] tiles stands as a
     * flood, [FLOOD_SCALE] levels for each unit left on a tile.
     */
    const val MELT_RUNOFF = 1

    /** Rain or melt less than this soaks in everywhere. */
    const val DOWNPOUR = 25
    const val ABSORB = 120
    const val FLOOD_AREA = 2
    const val FLOOD_SCALE = 3

    /**
     * The ground: each wet spell soaks it by this share of the rain and melt, in
     * percent, and a dry spell dries it this much, more in warm weather. Soaked
     * ground takes in only [SOAKED_SOAK] percent of what dry ground would, and
     * frozen ground [FROZEN_SOAK].
     */
    const val GROUND_WETS = 30
    const val GROUND_DRIES = 25
    const val GROUND_DRIES_WARM = 40
    const val SOAKED_SOAK = 15
    const val FROZEN_SOAK = 20

    /**
     * What runs off over the ground to somewhere lower, even from paving, in a
     * downpour: this much a tile when the land round about is dry, down to
     * [RUNS_AWAY_SOAKED] when it's soaked.
     */
    const val RUNS_AWAY_DRY = 45
    const val RUNS_AWAY_SOAKED = 15

    /**
     * The rivers: they rise by this share of the rain and melt, in percent, from
     * dry ground and from soaked, fall this much a day, and past [BANKFULL]
     * spill onto the land beside them, a tile deeper for every [SPILL_STEP] over.
     */
    const val RIVER_RISE_DRY = 15
    const val RIVER_RISE_SOAKED = 55
    const val RIVER_FALL = 3
    const val BANKFULL = 70
    const val SPILL_STEP = 15
    const val SPILL_MOST = 3

    /** What a storm pond holds in one downpour, and how far round it it catches the rain without drains. */
    const val POND_HOLDS = 4_000
    const val POND_REACH = 3

    /** The share of runoff the sewers take where there are no storm drains, in percent. It all goes out at the outfalls. */
    const val SEWER_TAKES = 50

    /**
     * After a flood: the clean-up bill for each flooded building (times its
     * stage), road tile and track tile; mud left as grime, this share of the
     * flood level in percent; and the memory of it, fading this much a month,
     * which costs land value (a point for every [STIGMA_VALUE]) and a home's
     * appeal (one for every [STIGMA_APPEAL]).
     */
    const val CLEANUP_BUILDING = 10L
    const val CLEANUP_ROAD = 3L
    const val CLEANUP_TRACK = 4L
    /** The most a month's flood clean-up costs the town, in percent of the month's income, and never less than this. */
    const val FLOOD_BILL_MOST = 100L
    const val FLOOD_BILL_LEAST = 500L
    const val MUD = 40
    const val STIGMA_FADE = 3
    const val STIGMA_VALUE = 6
    const val STIGMA_APPEAL = 12

    /**
     * Sickness: a flooded home on a well or a septic tank loses people one time
     * in [SICK_CHANCE]; one on the sewer when the sewers overflowed, one in
     * [SICK_CHANCE_SEWER].
     */
    const val SICK_CHANCE = 4
    const val SICK_CHANCE_SEWER = 10

    /**
     * Flood levels: from [FLOODED] a place is flooded, shops and works shut, and
     * power and pumping stations stop; from [FLOOD_DAMAGE] the water's deep,
     * roads and track are closed and a building can be damaged, one time in
     * [FLOOD_DAMAGE_CHANCE].
     */
    const val FLOODED = 64
    const val FLOOD_DAMAGE = 128
    const val FLOOD_DAMAGE_CHANCE = 5

    /** How much a flood goes down each day, what it costs a place's appeal, and how much slower it makes a road. */
    const val FLOOD_DRAIN = 20
    const val FLOOD_APPEAL = 15
    const val FLOOD_SLOW = 3

    /** Appeal of mains water and the sewer to a home, and what a well in grime costs it. */
    const val MAINS_APPEAL = 5
    const val SEWER_APPEAL = 3
    const val BAD_WELL = 10

    /**
     * Schools: pupils a school and a high school take, fully funded, and how far
     * children come to them. Children of high school age are a third of them.
     */
    const val SCHOOL_PLACES = 240
    const val HIGH_SCHOOL_PLACES = 400
    const val SCHOOL_REACH = 12
    const val HIGH_SCHOOL_REACH = 18
    const val TEENS = 3

    /** Months for children's schooling to catch up with how many of them have a place: about three years. */
    const val SCHOOLING_PACE = 36

    /** Health care: people a clinic and a hospital look after, fully funded, and how far they come. */
    const val CLINIC_CARES = 1_500
    const val HOSPITAL_CARES = 12_000
    const val CLINIC_REACH = 8
    const val HOSPITAL_REACH = 22

    /** Monthly upkeep of a school, high school, clinic and hospital, fully funded. */
    const val SCHOOL_UPKEEP = 30.0
    const val HIGH_SCHOOL_UPKEEP = 60.0
    const val CLINIC_UPKEEP = 15.0
    const val HOSPITAL_UPKEEP = 90.0

    /**
     * Health: where it settles, from a starting [HEALTH_BASE], and how fast it
     * gets there, a [HEALTH_PACE]th of the gap a month. Care adds up to
     * [CARE_HEALTH], mains water and the sewer [MAINS_HEALTH] each, wealth
     * [WEALTH_HEALTH] a class, a park nearby [PARK_HEALTH]; pollution takes a
     * point for every [POLLUTION_HEALTH], grime [GRIME_HEALTH] a step, a
     * tenement's crowding [CROWDING_HEALTH], and a sickness [SICK_HEALTH] at once.
     */
    const val HEALTH_BASE = 50
    const val HEALTH_PACE = 6
    const val CARE_HEALTH = 25
    const val MAINS_HEALTH = 6
    const val WEALTH_HEALTH = 5
    const val PARK_HEALTH = 4
    const val POLLUTION_HEALTH = 5
    const val GRIME_HEALTH = 4
    const val CROWDING_HEALTH = 8
    const val SICK_HEALTH = 20

    /** Health below which people start to move away. */
    const val UNHEALTHY = 40

    /** Land value up to which homes are built poor, and from which they're built well off. */
    const val POOR_BELOW = 70
    const val WELL_OFF_FROM = 120

    /** Share of a skill's jobs going unfilled from which businesses wanting it can't grow, in percent. */
    const val SKILL_SHORT = 25

    // Wear: the chance in millionths a month that something fails at its expected life, and at most.
    const val FAIL_AT_LIFE = 400
    const val FAIL_MOST = 20_000

    /** How long track lasts, in years; tram track, trolleybus wire and subway tunnel too. */
    const val TRACK_LIFE = 35
    const val TRAM_TRACK_LIFE = 30
    const val WIRE_LIFE = 25
    const val TUNNEL_LIFE = 80

    // Days to mend a failure, and what it costs.
    const val MEND_MAIN = 4
    const val MEND_SEWER = 7
    const val MEND_DRAIN = 5
    const val MEND_ROAD = 3
    const val MEND_TRACK = 4
    const val MEND_PLANT = 21
    const val REPAIR_MAIN = 120L
    const val REPAIR_SEWER = 200L
    const val REPAIR_DRAIN = 120L
    const val REPAIR_ROAD = 30L
    const val REPAIR_TRACK = 90L
    const val MEND_WIRE = 2
    const val MEND_TUNNEL = 10
    const val REPAIR_WIRE = 40L
    const val REPAIR_TUNNEL = 600L

    /** A patch puts back a tenth of a thing's life; it doesn't make it new. */
    const val PATCH_SHARE = 10

    /** How deep a burst main floods the street, and how much grime a broken sewer leaves round it. */
    const val BURST_FLOOD = 200
    const val SEWER_GRIME = 60

    /** How much a broken road surface slows the traffic over it. */
    const val POTHOLE_SLOW = 3

    /** Days the crews spend relaying a tile, and how many tiles of a programme they start a day. */
    const val WORKS_DAYS = 6
    const val WORKS_PER_DAY = 3

    /** Relaying a worn road costs this much of a new one, in percent, and the pipes under it this much of theirs. */
    const val RENEW_ROAD = 60
    const val PIPES_WITH_ROAD = 50

    /** Worn this far through its life, something can be relaid. */
    const val RENEWABLE_WEAR = 40

    // From HERITAGE_FROM, solid old buildings put up before HERITAGE_BEFORE are sought after instead of shabby.
    const val HERITAGE_FROM = 1970
    const val HERITAGE_BEFORE = 1930
    const val HERITAGE_APPEAL = 10

    /** From this year, works that close leave brownfield, which costs this a tile to clean and takes this off land value round it. */
    const val BROWNFIELD_FROM = 1960
    const val BROWNFIELD_VALUE = 25

    /** Homes past this many years lose appeal, up to WORN_APPEAL at twice that. */
    const val WORN_YEARS = 40
    const val WORN_APPEAL = 10

    // Getting about: seconds to cross a tile on foot, by tram and by subway, and what a bus stopping adds a tile.
    const val WALK_TIME = 60

    /** Seconds to cycle across a tile on a clear road, and how much slower in percent on one at capacity without a cycle lane. */
    const val BIKE_TIME = 25
    const val BIKE_TRAFFIC = 80
    const val TRAM_TIME = 20
    const val SUBWAY_TIME = 8
    const val BUS_STOPPING = 6

    // Waits to board, in seconds, on a well served network, and how much one depot, garage or station serves:
    // tiles of track, road or tunnel, and riders a month.
    const val TRAM_WAIT = 240
    const val BUS_WAIT = 300
    const val SUBWAY_WAIT = 180
    const val TRACK_PER_DEPOT = 120
    const val ROAD_PER_GARAGE = 300
    const val TUNNEL_PER_STATION = 15
    const val TRAM_CAPACITY = 3_000
    // Lines: how many trams a depot keeps and buses a garage; riders a vehicle carries a month before it's crowded;
    // the shortest wait at a stop; what a vehicle costs to buy and keep a month.
    const val DEPOT_HOLDS = 12
    /** Stops a line made for a town from before lines takes at most. */
    const val AUTO_LINE_STOPS = 8
    const val GARAGE_HOLDS = 20
    const val TRAM_VEHICLE_RIDERS = 1_200
    const val BUS_VEHICLE_RIDERS = 700
    const val SHORTEST_WAIT = 30
    /** The wait a new line is given vehicles for, in seconds. */
    const val AIMED_WAIT = 300
    const val TRAM_PRICE = 4_000L
    const val BUS_PRICE = 1_500L
    const val TRAM_VEHICLE_UPKEEP = 30.0
    const val BUS_VEHICLE_UPKEEP = 20.0
    // Bus and tram lanes: what they cost a tile, the share of the road left for cars, and the wait at a crossing for what uses them.
    const val LANE_PRICE = 60L

    /** From this year dense homes and towers need this much less appeal: people want to live in town again. */
    const val DENSE_LIVING_YEAR = 2000
    const val DENSE_LIVING_EASE = 10

    /** Office work starts to be done from home this year. */
    const val REMOTE_YEAR = 2020

    /** Offices and old works can be turned into homes from this year, at so much a place, the work taking this share of building new. */
    const val CONVERT_YEAR = 1970
    const val CONVERT_PER_PLACE = 40L
    const val CONVERT_DAYS = 60

    /** A cycle lane: what it costs a tile, and the year they come in. */
    const val CYCLE_LANE_PRICE = 40L
    const val CYCLE_LANE_YEAR = 1970

    /** How many more in a hundred cycle in a town with cycle lanes on every road, and fewer as fewer have them. */
    const val CYCLE_LANE_PULL = 15

    /**
     * Of those with a car, how many in a hundred cycle instead where every
     * road within [CAR_CYCLE_REACH] tiles of home has a cycle lane, from [CAR_CYCLE_YEAR].
     */
    const val CAR_CYCLE_PULL = 20
    const val CAR_CYCLE_YEAR = 1990
    const val CAR_CYCLE_REACH = 8

    /**
     * Fewer cars, in percent less of a home's people with one: within
     * [CAR_FREE_REACH] tiles of a train or subway station, and in high
     * density and tower homes. Coming in over [FEWER_CARS_FROM] to [FEWER_CARS_BY].
     */
    const val CAR_FREE_REACH = 6
    const val STATION_CAR_CUT = 30
    const val HIGH_CAR_CUT = 15
    const val TOWER_CAR_CUT = 25
    const val FEWER_CARS_FROM = 1990
    const val FEWER_CARS_BY = 2020

    /** Ferries: seconds across each tile of water, the wait for one, the furthest they go in tiles, and the year they take cars. */
    const val FERRY_TILE = 12
    const val FERRY_WAIT = 600
    const val FERRY_REACH = 90
    const val CAR_FERRY_YEAR = 1920
    const val LANE_UPKEEP = 0.2
    const val LANE_CAR_SHARE = 60
    const val LANE_JUNCTION = 3
    const val BUS_CAPACITY = 2_500
    const val SUBWAY_CAPACITY = 5_000

    /** Land value for a tram or bus stop within STOP_REACH tiles, and for a subway station within SUBWAY_REACH. */
    const val STOP_REACH = 3
    const val STOP_VALUE = 6
    const val SUBWAY_REACH = 5
    const val SUBWAY_VALUE = 12

    /** Pollution on a road for every hundred vehicles over it a month, as dirty as a 1920s car; how far it spreads; what a bus counts for in cars. */
    const val FUMES_PER_HUNDRED = 8
    const val FUMES_REACH = 2
    const val BUS_FUMES = 3

    /** What a rider pays to board a tram, bus or subway train. */
    const val FARE = 0.30

    /** Trolleybuses' first year. */
    const val TROLLEYBUS_YEAR = 1925

    /** Riders a month on trams, trolleybuses and the subway for each point of pollution they add at each power station. */
    const val RIDERS_PER_PLANT_POINT = 400

    // Upkeep a month: a tile of tram track, of overhead wire, of subway tunnel, and a stop; depots, garages and stations.
    const val TRAM_TRACK_UPKEEP = 0.3
    const val WIRE_UPKEEP = 0.2
    const val TUNNEL_UPKEEP = 1.5
    const val STOP_UPKEEP = 1.0
    const val DEPOT_UPKEEP = 40.0
    const val FERRY_UPKEEP = 45.0
    const val CYCLE_LANE_UPKEEP = 0.1
    const val GARAGE_UPKEEP = 30.0
    const val SUBWAY_STATION_UPKEEP = 25.0
    const val PARK_AND_RIDE_UPKEEP = 12.0
    const val PARKING_GARAGE_UPKEEP = 30.0

    /** Park and ride: the spaces in a lot and in a garage, cars a day. */
    const val PARK_AND_RIDE_SPACES = 400
    const val PARKING_GARAGE_SPACES = 1_200

    /** Seconds to park and walk to the platform, and what paying to park puts a driver off by, in seconds. */
    const val PARKING_TIME = 120
    const val PARKING_FEE_SECONDS = 300

    /** What a car parked a day for a month pays where parking is paid for, in dollars. */
    const val PARKING_FEE = 0.40

    /** Finding a space at the end of a drive: a second for every this many jobs on the street, and at most this many seconds. */
    const val JOBS_A_SECOND_OF_SEARCH = 4
    const val PARKING_SEARCH_MOST = 600

    /** How far from a station or stop a park and ride can be, in tiles from its edge. */
    const val PARK_AND_RIDE_REACH = 2

    // Eras' milestones.
    const val STREETCAR_PEOPLE = 1_500
    const val MOTOR_PEOPLE = 8_000
    const val MOTOR_SERVED = 60
    const val MOTOR_POWERED = 75
    const val RENEWAL_PEOPLE = 25_000
    const val INFILL_LAND = 85
    const val FUTURE_KEPT_UP = 90

    /** The legacy goals after the Future era: people, trips without a car in percent, and roads, pipes and track kept up in percent. */
    const val LEGACY_PEOPLE = 100_000
    const val LEGACY_GREEN_TRIPS = 60
    const val LEGACY_KEPT_UP = 98

    /** Net zero: kilograms of carbon a person a month the town has to get down to. */
    const val NET_ZERO_CARBON = 100L

    /**
     * The sea rises from [SEA_RISE_FROM] by [SEA_RISE_MM] millimetres a year,
     * and a millimetre more for each [SEA_RISE_WARMING] tenths of a degree of
     * warming. Each [TIDE_CM] centimetres, the high tides reach a tile further
     * inland over land without a bank, flooding it to [TIDE_FLOOD].
     */
    const val SEA_RISE_FROM = 2030
    const val SEA_RISE_MM = 6
    const val SEA_RISE_WARMING = 5
    const val TIDE_CM = 15
    const val TIDE_FLOOD = 96
    const val FUTURE_GREEN_TRIPS = 40

    // What homes expect as the years go by: mains water, the sewer and power go
    // from a draw to expected, and going without counts against a home.
    const val MAINS_FADES = 1915
    const val MAINS_EXPECTED_BY = 1945
    const val MAINS_EXPECTED = 14
    const val SEWER_FADES = 1920
    const val SEWER_EXPECTED_BY = 1955
    const val SEWER_EXPECTED = 12
    const val POWER_FADES = 1920
    const val POWER_EXPECTED_BY = 1950
    const val POWER_EXPECTED = 10

    // Land value for people and jobs within ACTIVITY_REACH tiles: a point for every ACTIVITY_PER_VALUE of them, up to ACTIVITY_VALUE.
    const val ACTIVITY_REACH = 6
    const val ACTIVITY_PER_VALUE = 25
    const val ACTIVITY_VALUE = 45

    // An empty home's chance of selling each month, in percent: SALE_BASE with
    // no one looking, SALE_PER_DEMAND more for every percent of the town that's
    // looking for a home, between SALE_LEAST and SALE_MOST.
    const val SALE_BASE = 12
    const val SALE_PER_DEMAND = 6
    const val SALE_LEAST = 3
    const val SALE_MOST = 85

    /** How much less an empty home holds on when the town has too many homes. */
    const val EMPTY_SHRINK = 30

    // Goods. What a load brought in costs against what it fetches; coal a coal station burns a month for
    // each megawatt it makes; how much further than the edge freight will go to a buyer in town, in seconds.
    const val IMPORT_MARKUP = 1.5
    /** Dollars a load is worth at a price of 1, for the trade figures. */
    const val LOAD_VALUE = 10.0
    const val COAL_PER_MW = 2
    /** Fuel oil an oil station burns a month for each megawatt, and refineries from this year. */
    const val FUEL_PER_MW = 2
    const val REFINERY_YEAR = 1905
    /** What shops need to sell, in hundredths of a load a month for each job: food, goods, and fuel for the town's cars. */
    const val SHOP_FOOD = 20
    const val SHOP_GOODS = 20
    const val SHOP_FUEL = 30
    /** How much less a shop earns that has to bring in all it sells, in percent, and one that can't get stock at all. */
    const val IMPORT_DRAG = 25
    const val NO_STOCK = 50
    const val EXPORT_DETOUR = 1_800

    // Farmland answers a share of the outside market, as industry does, and what the town brings in from
    // the land; works answer the market and what the town brings in of what they make. Jobs a load stands for.
    const val FARM_MARKET = 0.3
    const val LOADS_PER_FARM_JOB = 1.0
    const val LOADS_PER_WORKS_JOB = 0.35

    // How much a works likes getting what it needs in town, and a farm or mine selling there, at most.
    const val LOCAL_APPEAL = 10
    const val FARMLAND_APPEAL = 45
    const val POOR_SOIL = 50
    /** Office jobs the town wants for each hundred people, in 1900 and by 2000, and a few to start. */
    const val OFFICES_1900 = 2.0
    const val OFFICES_2000 = 16.0
    const val OFFICE_BASE = 10.0
    /** Office work pays more tax a job than a shop's, for the same land. */
    const val OFFICE_TAX = 1.5
    /** At most how much a farmland lot appeals more for making what the town's short of. */
    const val SHORT_APPEAL = 25

    // Junctions: how much longer a car waits at a full crossing, and at most; how busy, against the road's
    // capacity, a crossing gets stop signs and then lights on its own, in percent.
    const val JUNCTION_SLOPE = 40
    const val JUNCTION_MOST = 240
    const val AUTO_STOP = 30
    const val AUTO_LIGHTS = 70
    // Traffic flow: the flow at which shops and offices are neither helped nor hurt, and at most how much;
    // fumes from crawling traffic, in percent more at most, and more for each second spent waiting at a crossing.
    const val FLOW_PAR = 65

    // Money with teeth. The overseer comes in when debt passes this many months of income, or this much
    // at least, and caps funding at this, in percent. A rating falls a step for every so many months in
    // debt and rises one for so many in the black. Bonds' payments a month can come to this share of
    // income, in percent. Business rates on each load the works send away.
    const val DEBT_MONTHS = 6L
    const val DEBT_FLOOR = 20_000L
    const val OVERSEER_FUNDING = 80

    /** Approval closes this share of the gap to what people think now each month, in sixths. */
    const val APPROVAL_STEP = 6

    /**
     * Petitions: a town needs this many people for them, one comes about once
     * in [PETITION_ODDS] months, up to [PETITIONS_MOST] at once, and each has a
     * year. Answered, approval goes up [PETITION_MET]; let lapse, down [PETITION_LAPSED].
     * A transit stop answers within [PETITION_STOP_REACH] tiles.
     */
    const val PETITION_PEOPLE = 500
    const val PETITION_ODDS = 4
    const val PETITIONS_MOST = 2
    const val PETITION_MONTHS = 12
    const val PETITION_MET = 4
    const val PETITION_LAPSED = 2
    const val PETITION_STOP_REACH = 4
    const val PETITION_SAMPLE = 200

    /**
     * Grants: offered once in [GRANT_ODDS] months to a town with at least
     * [GRANT_APPROVAL], for [GRANT_MONTHS] of its income, with [GRANT_YEARS]
     * to meet the goal. Each kind is offered once.
     */
    const val GRANT_ODDS = 12
    const val GRANT_APPROVAL = 55
    const val GRANT_MONTHS = 6L
    const val GRANT_LEAST = 5_000L
    const val GRANT_YEARS = 3
    /** What each grant asks for more of: sewered percent, highway tiles, percent of trips not by car, storm drain tiles. */
    const val GRANT_SEWERS = 25
    const val GRANT_SEWERS_MOST = 95
    const val GRANT_HIGHWAYS = 30
    const val GRANT_TRANSIT = 8
    const val GRANT_DRAINS = 60

    /**
     * Protests, from the Renewal era on, at clearing heritage or this many
     * homes' lots at once: approval drops [PROTEST_COST], and below
     * [PROTEST_BELOW] the protesters stop the works.
     */
    const val PROTEST_HOMES = 6
    const val PROTEST_COST = 3
    const val PROTEST_BELOW = 40

    /** Elections every four years in November: the council's returned at this vote; otherwise the town's held back for a term. */
    const val ELECTION_WIN = 50

    /** The town's age in years before its first election, and the people it takes to hold one. */
    const val ELECTION_AGE = 4
    const val ELECTION_PEOPLE = 500
    /** A grant paid or lapsed moves approval this much, and each paid in a council's term adds this to its vote. */
    const val GRANT_APPROVAL_CHANGE = 3
    const val GRANT_VOTE = 5

    /**
     * Landmarks: earned at [STATUE_PEOPLE], [MANSION_PEOPLE], [EXHIBITION_PEOPLE]
     * and [TOWER_PEOPLE] people, at [CONSERVATORY_APPROVAL] approval, and when
     * the town is [MUSEUM_YEARS] years old. Each standing adds [LANDMARK_APPROVAL]
     * to what people think.
     */
    const val STATUE_PEOPLE = 1_000
    const val MANSION_PEOPLE = 5_000
    const val EXHIBITION_PEOPLE = 20_000
    const val TOWER_PEOPLE = 40_000
    const val CONSERVATORY_APPROVAL = 75
    const val MUSEUM_YEARS = 75
    const val LANDMARK_APPROVAL = 1

    /**
     * Affordability: a poor household on land past [WELL_OFF_FROM] is priced
     * out about once in [PRICED_OUT_ODDS] months; while the town's short of
     * homes, [ROUGH_SHARE] percent of those priced or cleared out sleep rough,
     * and a [ROUGH_LEAVE]th of the rough sleepers leave town each month. A
     * shelter takes in [SHELTER_PLACES].
     */
    const val PRICED_OUT_ODDS = 24
    const val ROUGH_SHARE = 20
    const val ROUGH_LEAVE = 8
    const val SHELTER_PLACES = 40
    /** The advice line speaks up once at least this many sleep rough, and one in five hundred of the town. */
    const val ROUGH_ADVICE = 20

    /**
     * Land: a mine or well works out after [SEAM_MONTHS] for each tile of its
     * seam under and beside it. A drought builds [DROUGHT_RISE] each warm, dry
     * spell on parched ground and breaks [DROUGHT_FALL] with rain; it's news at
     * [DROUGHT_AT], and at its worst cuts what wells and pumps give by
     * [DROUGHT_CUT] percent. A gale on the coast brings a storm surge
     * [SURGE_PPM] in a million, more and further as the world warms. Woods
     * spread onto open land beside them, about once in [TREE_ODDS] tries.
     */
    const val SEAM_MONTHS = 60
    const val DROUGHT_RISE = 2
    const val DROUGHT_FALL = 25
    const val DROUGHT_AT = 60
    const val DROUGHT_CUT = 50
    const val SURGE_PPM = 200_000

    /** A disaster started on purpose strikes one of the so many buildings nearest the middle of town; a flood comes with this much rain. */
    const val DISASTER_CHOICES = 20
    const val DISASTER_DOWNPOUR = 60
    const val TREE_ODDS = 24

    /** Years new land from filled-in water shows raw before it's greened over. */
    const val FRESH_YEARS = 10

    /** Days a callout stays on the list for the map to pick up; a fire engine's stays while the fire burns. */
    const val CALLOUT_DAYS = 2

    /** The furthest a service vehicle drives on a callout, in road tiles. */
    const val CALLOUT_REACH = 60

    /** Each day, one in this many ambulance stations sends out an ambulance, and police stations a car. */
    const val AMBULANCE_EVERY = 3
    const val PATROL_EVERY = 4

    /** Places a police car looks over for the worst crime, and the crime, 0 to 255, it goes with lights on to. */
    const val PATROL_LOOKS = 6
    const val CRIME_CALL = 96

    /** Garbage trucks out a day from a dump or incinerator: one, and one more for each so many buildings, up to the most. */
    const val TRUCK_BUILDINGS = 200
    const val TRUCKS_MOST = 3

    /** A truck's round: up to so many stops within so many tiles of the first, from so many looks. */
    const val TRUCK_STOPS = 4
    const val TRUCK_SPREAD = 6
    const val TRUCK_LOOKS = 10

    /** Tries at finding a building near a station for a callout. */
    const val CALLOUT_TRIES = 12

    /** A household's wealth follows its adults' schooling, a step about once in this many months. */
    const val MOBILITY_ODDS = 36
    const val ELECTION_YEARS = 4
    /** The most tax after a lost election, after a second in a row, and in a save from before version 57. */
    const val CAPPED_TAX = 7
    const val CAPPED_TAX_AGAIN = 6
    const val CAPPED_TAX_OLD = 9
    const val RATING_DROP_MONTHS = 3
    const val RATING_RISE_MONTHS = 24
    const val BOND_MOST = 25L
    const val TRADE_RATE = 1.0

    /** The most stories the chronicle keeps, the oldest going first. */
    const val CHRONICLE_MOST = 4000

    /** The sizes of town that are news when reached. */
    val MILESTONES = intArrayOf(1_000, 2_500, 5_000, 10_000, 25_000, 50_000, 100_000, 250_000, 500_000)

    /**
     * Prices in [year] in percent of 1900's, for showing money in the dollars
     * of the day: up through the wars, down in the thirties, and up fast
     * through the seventies. The sim itself keeps to 1900's dollars.
     */
    fun priceIndex(year: Int): Int {
        val years = intArrayOf(1900, 1913, 1920, 1933, 1945, 1950, 1960, 1970, 1980, 1990, 2000, 2010, 2020, 2030)
        val index = intArrayOf(100, 115, 230, 150, 210, 280, 340, 450, 950, 1500, 1950, 2500, 2900, 3600)
        if (year <= years.first()) return index.first()
        for (k in 1 until years.size) if (year <= years[k]) return index[k - 1] + (index[k] - index[k - 1]) * (year - years[k - 1]) / (years[k] - years[k - 1])
        return index.last()
    }

    /**
     * What the town pays its staff in [year], in percent of 1900: police, fire,
     * parks, schools, health and the town hall cost more as wages rise, fastest
     * after the war.
     */
    private val WAGE_YEARS = intArrayOf(1900, 1920, 1945, 1960, 1980, 2000)
    private val WAGES = intArrayOf(100, 115, 145, 190, 230, 250)

    fun wages(year: Int): Int {
        if (year <= WAGE_YEARS.first()) return WAGES.first()
        for (k in 1 until WAGE_YEARS.size) if (year <= WAGE_YEARS[k]) return WAGES[k - 1] + (WAGES[k] - WAGES[k - 1]) * (year - WAGE_YEARS[k - 1]) / (WAGE_YEARS[k] - WAGE_YEARS[k - 1])
        return WAGES.last()
    }

    /**
     * What everything that isn't staff costs to keep in [year], in percent of
     * its first price: roads, rail, water, power stations apart from fuel,
     * transit, garbage, phones, ports and airports. It goes up by [KEEP_RISE]
     * percent of the rise in [wages] since [KEEP_FROM], so a new town's early
     * years stay cheap.
     */
    fun keep(year: Int): Int = 100 + maxOf(0, wages(year) - wages(KEEP_FROM)) * KEEP_RISE / 100
    const val KEEP_FROM = 1920
    const val KEEP_RISE = 50

    /**
     * A hoard: what the town has banked past [HOARD_FREE] months of upkeep, or
     * [HOARD_FLOOR] if that's more, costs approval, up to [HOARD_COST] points
     * at [HOARD_FULL] times what's free. Nobody minds at [HOARD_LOW_TAX]
     * percent tax or less, and it counts in full from [DEFAULT_TAX].
     */
    const val HOARD_FREE = 24L
    const val HOARD_FLOOR = 100_000L
    const val HOARD_FULL = 5L
    const val HOARD_COST = 20
    const val HOARD_LOW_TAX = 4
    /** The points lost to a hoard before the advice line and the Opinion window say so. */
    const val HOARD_TOLD = 5

    /** What a building's land adds to its taxes: [WORTH_BASE] plus its land value over [WORTH_PER], in hundredths. */
    const val WORTH_BASE = 0.55
    const val WORTH_PER = 300.0
    // Green against pollution: what each tile of park or woods within reach takes off, a street tree half that,
    // in percent, and at most; how much of what crosses a belt of park or woods gets through; scrubbers on a
    // coal or oil station, from when, what they cost and keep, and the share of smoke they let out.
    const val GREEN_SINK = 4
    const val GREEN_SINK_MOST = 50
    const val GREEN_SINK_REACH = 2
    const val BELT_PASSES = 40
    const val SCRUBBER_YEAR = 1970
    const val SCRUBBER_PRICE = 5_000L
    const val SCRUBBER_UPKEEP = 25.0
    const val SCRUBBED_SHARE = 30
    // Districts: how much a point of tax off puts on a lot's appeal, how far a district's tax may move from the
    // town's, and how much limited parking cuts driving, in percent.
    const val DISTRICT_TAX_APPEAL = 2
    const val DISTRICT_TAX_RANGE = 5
    const val PARKING_CUT = 35
    // Free fares: how many seconds shorter a free ride feels to someone choosing how to go. No heavy trucks:
    // how many times slower a truck finds a street it's kept off. Pollution limit: the share works give off,
    // and the appeal it costs them. Rent control: the share of rent, and so tax, homes bring in.
    const val FREE_FARE_PULL = 240
    const val TRUCK_BAN_SLOW = 6
    const val CLEAN_WORKS_SHARE = 40
    const val CLEAN_WORKS_APPEAL = 8
    const val RENT_CONTROL_TAX = 75
    const val MAX_DISTRICTS = 40
    /** The highest rung of industry a district with no heavy industry lets in. */
    const val LIGHT_INDUSTRY = 2
    /** The flow the Renewal era asks for. */
    const val RENEWAL_FLOW = 55
    const val FLOW_APPEAL = 8
    const val IDLE_MOST = 60
    const val IDLE_PER_WAIT = 2

    /** How far a lot can be from a road and still grow, in tiles. */
    const val ROAD_REACH = 3

    /** How many lots are looked at for each thing that grows, picking the best. */
    const val CANDIDATES = 8


    /** Days a building waits after growing before it grows again. */
    const val SETTLE_DAYS = 20

    /** How long a building stands before it's pulled down for something bigger. */
    const val REBUILD_DAYS = 180

    /** Days a lot lies cleared after a building comes down or burns out, before the town builds on it again. */
    const val RUBBLE_DAYS = 7
}
