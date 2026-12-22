package com.rm.infill.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SaveTest {
    /** A town with a bit of everything: zones, power, services, parks, and a few years behind it. */
    private fun town(): City {
        val c = City(1900)
        val m = c.map
        c.name = "Ashford"
        c.apply(Action.BuildRoad(Action.roadPath(m, 0, 64, 120, 64, true)))
        c.apply(Action.PlaceZone(10, 60, 100, 63, Zone.RESIDENTIAL))
        c.apply(Action.PlaceZone(10, 65, 50, 67, Zone.COMMERCIAL))
        c.apply(Action.PlaceZone(60, 65, 100, 67, Zone.INDUSTRIAL))
        c.apply(Action.PlaceBuilding(BuildingType.COAL_PLANT, 105, 66))
        c.apply(Action.BuildPowerLine(Action.roadPath(m, 104, 66, 10, 59, false)))
        c.apply(Action.PlaceBuilding(BuildingType.POLICE_STATION, 40, 57))
        c.apply(Action.PlaceBuilding(BuildingType.FIRE_STATION, 55, 69))
        c.apply(Action.PlaceParks(20, 56, 30, 57))
        c.residentialTax = 9
        c.fireFunding = 70
        repeat(3 * 365 + 40) { c.tick() }
        return c
    }

    private fun City.fingerprint() = listOf(map.hash(), funds, stats.population.toLong(), year.toLong(), month.toLong(), day.toLong(), rng.state)

    @Test
    fun aSavedCityLoadsTheSame() {
        val c = town()
        val loaded = SaveGame.read(SaveGame.write(c))
        assertEquals(c.fingerprint(), loaded.fingerprint())
        assertEquals("Ashford", loaded.name)
        assertEquals(9, loaded.residentialTax)
        assertEquals(70, loaded.fireFunding)
        assertEquals(c.history.values(Series.Population).toList(), loaded.history.values(Series.Population).toList())
        assertEquals(c.buildingCount, loaded.buildingCount)
        for (i in 0 until c.map.size) {
            assertEquals(c.map.buildingType[i], loaded.map.buildingType[i], "building type at $i")
            assertEquals(c.map.landValue[i], loaded.map.landValue[i], "land value at $i")
        }
    }

    @Test
    fun howPeopleGetAboutIsThereOnLoad() {
        val c = town()
        val green = c.stats.greenTrips
        val modes = c.stats.byMode.toList()
        assertTrue(green > 0 && modes.sum() > 0, "no trips to check")
        // As in a file made before the town was counted.
        c.stats.byMode.fill(0)
        val loaded = SaveGame.read(SaveGame.write(c))
        assertEquals(green, loaded.stats.greenTrips)
        assertEquals(modes, loaded.stats.byMode.toList())
    }

    @Test
    fun theTripSampleLoadsTheSame() {
        val c = town()
        val s = c.tripSample
        assertTrue(s.size > 0)
        val loaded = SaveGame.read(SaveGame.write(c)).tripSample
        assertEquals(s.size, loaded.size)
        assertEquals(s.trips, loaded.trips)
        for (i in 0 until s.size) {
            assertEquals(s.kind(i), loaded.kind(i))
            assertEquals(s.weight(i), loaded.weight(i))
            assertEquals(s.length(i), loaded.length(i))
            for (j in 0 until s.length(i)) {
                assertEquals(s.tile(i, j), loaded.tile(i, j), "route $i tile $j")
                assertEquals(s.under(i, j), loaded.under(i, j), "route $i tunnel $j")
            }
        }
    }

    @Test
    fun aLoadedCityCarriesOnTheSame() {
        val original = town()
        val loaded = SaveGame.read(SaveGame.write(original))
        repeat(3 * 365) {
            original.tick()
            loaded.tick()
        }
        assertEquals(original.fingerprint(), loaded.fingerprint())
        assertTrue(original.map.congestion.contentEquals(loaded.map.congestion), "congestion")
        assertTrue(original.map.commute.contentEquals(loaded.map.commute), "commutes")
        assertEquals(original.weather.temperature, loaded.weather.temperature)
        assertEquals(original.weather.snowCover, loaded.weather.snowCover)
    }

    @Test
    fun aTownWithoutPowerCarriesOnTheSame() {
        // Who was dark last month comes down this month, so a loaded town has to know it.
        val original = town()
        assertTrue(original.apply(Action.Bulldoze(105, 65, 110, 70)).ok)
        while (original.day != 1) original.tick()
        repeat(5) { original.tick() }
        val loaded = SaveGame.read(SaveGame.write(original))
        repeat(70) {
            original.tick()
            loaded.tick()
        }
        assertEquals(original.fingerprint(), loaded.fingerprint())
        assertEquals(original.buildingCount, loaded.buildingCount)
        assertEquals(original.stats.arrests, loaded.stats.arrests)
    }

    @Test
    fun theSummaryReadsWithoutLoading() {
        val c = town()
        val s = assertNotNull(SaveGame.summary(SaveGame.write(c)))
        assertEquals("Ashford", s.name)
        assertEquals(c.year, s.year)
        assertEquals(c.stats.population, s.population)
        assertNull(SaveGame.summary(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun badFilesAreTurnedAway() {
        val bytes = SaveGame.write(town())
        assertFailsWith<SaveError> { SaveGame.read(bytes.copyOf(bytes.size / 2)) }
        assertFailsWith<SaveError> { SaveGame.read("hello".encodeToByteArray() + ByteArray(40)) }
        val newer = bytes.copyOf().also { it[7] = 99 }
        assertFailsWith<SaveError> { SaveGame.read(newer) }
    }

    @Test
    fun savesAreSmall() {
        val bytes = SaveGame.write(town())
        println("a 128 x 128 town saves in ${bytes.size} bytes")
        assertTrue(bytes.size < 200_000, "${bytes.size} bytes")
    }

    @Test
    fun versionEightAndNineSavesStillLoad() {
        for ((file, name) in listOf("v8" to "Eightfold", "v9" to "Ninefield")) {
            val c = SaveGame.read(javaClass.getResourceAsStream("/saves/$file.infill")!!.readBytes())
            assertEquals(name, c.name)
            val people = c.stats.population
            assertTrue(people > 0)
            // It carries on.
            repeat(70) { c.tick() }
            assertTrue(c.stats.population > people / 2, "$file: $people, then ${c.stats.population}")
        }
        // Nine kept what M14 added.
        val nine = SaveGame.read(javaClass.getResourceAsStream("/saves/v9.infill")!!.readBytes())
        assertTrue(nine.quakes)
        assertTrue(nine.map.streetTrees.any { it.toInt() != 0 })
        assertTrue(nine.stats.powerCapacity > 0)
    }
}
