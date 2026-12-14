package com.rm.infill.map

import com.rm.infill.sim.Precipitation
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class TransitionTest {
    @Test
    fun aLevelFadesInOverTheOldOne() {
        val f = Crossfade(1.5)
        f.switchTo(1, 0.0, fade = true)
        // The first look shows at once.
        assertEquals(1, f.shown)
        assertEquals(-1, f.from)
        f.switchTo(2, 10.0, fade = true)
        assertEquals(2, f.shown)
        assertEquals(1, f.from)
        assertEquals(0f, f.progress(10.0), 1e-6f)
        assertEquals(0.5f, f.progress(10.75), 1e-6f)
        assertTrue(f.fading(11.4))
        assertFalse(f.fading(11.5))
        assertEquals(-1, f.from)
        assertEquals(1f, f.progress(12.0))
    }

    @Test
    fun aSwitchMidFadeGoesOnFromWhatsShowing() {
        val f = Crossfade(1.5)
        f.switchTo(1, 0.0, fade = false)
        f.switchTo(2, 0.0, fade = true)
        val t = f.progress(0.6)
        // A third look takes the top's place at the alpha it had.
        f.switchTo(3, 0.6, fade = true)
        assertEquals(1, f.from)
        assertEquals(3, f.shown)
        assertEquals(t, f.progress(0.6), 1e-6f)
        // Back to the one underneath: the same mix, rising the other way.
        f.switchTo(1, 0.9, fade = true)
        val before = f.progress(0.9)
        assertEquals(3, f.from)
        assertEquals(1, f.shown)
        // It was at 0.6 of the way to 3, so 1 is now 0.4 of the way back.
        assertEquals(0.4f, before, 1e-5f)
        assertEquals(1f, f.progress(0.9 + 0.6 * 1.5), 1e-5f)
    }

    @Test
    fun noFadeWhenAskedNot() {
        val f = Crossfade(1.5)
        f.switchTo(1, 0.0, fade = false)
        f.switchTo(2, 1.0, fade = false)
        assertEquals(-1, f.from)
        assertEquals(1f, f.progress(1.0))
    }

    @Test
    fun windowsGoOutAFewAtATime() {
        assertEquals(24, WindowLights.STAGES)
        // An hour of its own where the shares change, the first of a run where they don't.
        for (h in 0 until 24) {
            val s = WindowLights.stage(h + 0.5f)
            assertEquals(WindowLights.HOME_SHARE[h], WindowLights.HOME_SHARE[s])
            assertEquals(WindowLights.WORK_SHARE[h], WindowLights.WORK_SHARE[s])
            if (h > 0 && WindowLights.HOME_SHARE[h] == WindowLights.HOME_SHARE[h - 1] && WindowLights.WORK_SHARE[h] == WindowLights.WORK_SHARE[h - 1]) {
                assertEquals(WindowLights.stage(h - 0.5f), s)
            } else {
                assertEquals(h, s)
            }
        }
        assertEquals(WindowLights.stage(7.5f), WindowLights.stage(14.5f))
        assertEquals(WindowLights.stage(16.5f), WindowLights.stage(17.5f))
        assertEquals(0, WindowLights.stage(24f))
        // Fewer from the evening to the small hours, then more towards the morning.
        val evening = (16..23).toList() + (0..3).toList()
        for (k in 1 until evening.size) {
            assertTrue(WindowLights.HOME_SHARE[evening[k]] <= WindowLights.HOME_SHARE[evening[k - 1]], "homes at ${evening[k]}")
            assertTrue(WindowLights.WORK_SHARE[evening[k]] <= WindowLights.WORK_SHARE[evening[k - 1]], "work at ${evening[k]}")
        }
        for (h in 4..7) {
            assertTrue(WindowLights.HOME_SHARE[h] >= WindowLights.HOME_SHARE[h - 1])
            assertTrue(WindowLights.WORK_SHARE[h] >= WindowLights.WORK_SHARE[h - 1])
        }
        // No hour switches more than a fifth of the windows.
        for (h in 0 until 24) {
            val next = (h + 1) % 24
            assertTrue(abs(WindowLights.HOME_SHARE[next] - WindowLights.HOME_SHARE[h]) <= 51, "homes from $h")
            assertTrue(abs(WindowLights.WORK_SHARE[next] - WindowLights.WORK_SHARE[h]) <= 51, "work from $h")
        }
    }

    @Test
    fun theCacheKeyHoldsTheMonthOnlyWithShadows() {
        // Shadows from last month's sun aren't taken for this month's.
        assertNotEquals(MapRenderer.specOf(0, 40, -1, 3), MapRenderer.specOf(0, 40, -1, 4))
        assertEquals(MapRenderer.specOf(0, -1, 5, 3), MapRenderer.specOf(0, -1, 5, 4))
        // Every look, lights and step apart, in 22 bits.
        val seen = HashSet<Int>()
        for (look in 0 until 8) for (lights in -1 until WindowLights.STAGES * (StreetLamps.ERAS + 1)) for (step in listOf(-1, 0, 63, 127)) {
            val spec = MapRenderer.specOf(look, step, lights, 11)
            assertTrue(spec in 0 until (1 shl 22))
            assertTrue(seen.add(spec))
        }
        assertNotEquals(MapRenderer.keyOf(1, 2, 0, 5), MapRenderer.keyOf(1, 2, 1, 5))
        assertNotEquals(MapRenderer.keyOf(1, 2, 0, 5), MapRenderer.keyOf(2, 1, 0, 5))
    }

    @Test
    fun weatherEasesIn() {
        val ease = WeatherEase()
        val clear = WeatherLook.CLEAR
        assertFalse(ease.update(clear, 0.0))
        assertEquals(0f, ease.rain)
        val rain = clear.copy(cloud = 90, precipitation = Precipitation.Rain, intensity = 80, fog = true)
        assertTrue(ease.update(rain, 0.0))
        assertEquals(0f, ease.rain)
        ease.update(rain, WeatherEase.EASE_SECONDS / 4)
        assertEquals(0.25f, ease.fog, 1e-5f)
        assertEquals(0.25f, ease.rain, 1e-5f)
        assertTrue(ease.through < 1f)
        assertFalse(ease.update(rain, WeatherEase.EASE_SECONDS * 2))
        assertEquals(0.8f, ease.rain, 1e-5f)
        assertEquals(weatherGrey(rain), ease.grey, 1e-5f)
        assertEquals(rain.lightsThrough, ease.through, 1e-5f)
    }

    @Test
    fun smokeRampsInAndOut() {
        val ramps = PlumeRamps()
        // The first look is taken as it is.
        ramps.update(mapOf(1 to 100), 0.0)
        assertEquals(1f, ramps.countOf(1, 100, 0.0))
        assertFalse(ramps.any)
        // A new one starts a few puffs at a time.
        ramps.update(mapOf(1 to 100, 2 to 50), 10.0)
        assertEquals(0f, ramps.countOf(2, 50, 10.0))
        assertEquals(0.5f, ramps.countOf(2, 50, 10.0 + PLUME_RAMP / 2), 1e-5f)
        assertEquals(0.5f, ramps.strengthOf(2, 50, 10.5), 1e-5f)
        // One stopping fades out at the strength it had.
        ramps.update(mapOf(2 to 50), 20.0)
        assertEquals(1f, ramps.countOf(1, 0, 20.0))
        assertEquals(1f, ramps.strengthOf(1, 0, 21.0))
        assertEquals(0f, ramps.countOf(1, 0, 20.0 + PLUME_RAMP))
        // A change mid-ramp goes on from where it was.
        ramps.update(mapOf(2 to 100), 30.0)
        ramps.update(mapOf(2 to 20), 30.0 + PLUME_RAMP / 2)
        assertEquals(0.75f, ramps.strengthOf(2, 20, 30.0 + PLUME_RAMP / 2), 1e-5f)
        assertEquals(0.2f, ramps.strengthOf(2, 20, 31.5 + PLUME_RAMP), 1e-5f)
    }

    @Test
    fun fastShadowsHoldTheSunThatsShowing() {
        val g = Graphics(GraphicsLevel.High)
        val noon = Sky.step(12f)
        val midnight = Sky.step(0f)
        assertEquals(noon, g.sunStep(noon, fast = true, month = 5))
        // Held at night, the days still get shadows.
        assertTrue(Sky.sun(g.sunStep(midnight, fast = true, month = 5), 5).strength > 0f)
        assertEquals(midnight, g.sunStep(midnight, fast = false, month = 5))
    }
}
