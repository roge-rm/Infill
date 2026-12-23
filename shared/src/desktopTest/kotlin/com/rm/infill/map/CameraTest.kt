package com.rm.infill.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CameraTest {
    private fun camera(tilePx: Float = 32f) = Camera(256, 256, 8f, 256f, tilePx)
    private val view = Size(1000f, 800f)

    private fun run(c: Camera, seconds: Float, frame: Float): Float {
        var t = 0f
        while (c.moving && t < seconds) {
            c.step(frame)
            t += frame
        }
        return t
    }

    @Test
    fun aFlingSlowsToAStopTheSameAtAnyFrameRate() {
        val a = camera()
        val b = camera()
        a.fling(-1600f, 0f)
        b.fling(-1600f, 0f)
        assertTrue(a.moving)
        run(a, 10f, 1f / 60f)
        run(b, 10f, 1f / 25f)
        assertFalse(a.moving)
        assertFalse(b.moving)
        // About v / friction pixels, here 400, or 12.5 tiles, to the right.
        val tiles = 1600f / Camera.FLING_FRICTION / 32f
        assertEquals(128f + tiles, a.centreX, 0.2f)
        assertEquals(a.centreX, b.centreX, 0.05f)
        assertEquals(128f, a.centreY)
    }

    @Test
    fun aSlowLetGoDoesNotFlingAndATouchStopsOne() {
        val c = camera()
        c.fling(50f, 0f)
        assertFalse(c.moving)
        c.fling(3000f, 2000f)
        c.step(0.05f)
        val x = c.centreX
        c.stop()
        assertFalse(c.moving)
        c.step(0.05f)
        assertEquals(x, c.centreX)
    }

    @Test
    fun aTouchStopsAnEasedZoomAndAZoomStopsAGlide() {
        val c = camera()
        c.zoomToward(2f, Offset(100f, 100f), view)
        c.step(0.01f)
        val z = c.tilePx
        c.stop()
        assertFalse(c.moving)
        c.step(0.05f)
        assertEquals(z, c.tilePx)
        c.view = view
        c.centreOn(140, 128)
        c.step(0.05f)
        val x = c.centreX
        c.zoomToward(1.15f, Offset(500f, 400f), view)
        run(c, 1f, 1f / 60f)
        // Zoomed around the middle of the view, which stays put, and no further along the glide.
        assertEquals(x, c.centreX, 1e-3f)
    }

        @Test
    fun aFlingStopsAtTheEdge() {
        val c = camera(8f)
        c.fling(-8000f, 0f)
        run(c, 10f, 1f / 60f)
        assertEquals(256f, c.centreX)
        assertFalse(c.moving)
    }

    @Test
    fun theWheelEasesInAroundTheCursor() {
        val c = camera()
        val focus = Offset(800f, 200f)
        val under = c.screenToTile(focus, view)
        c.zoomToward(1.15f, focus, view)
        c.zoomToward(1.15f, focus, view)
        // Not there at once, but most of the way in about the ease's time.
        assertEquals(32f, c.tilePx)
        c.step(Camera.ZOOM_EASE)
        val target = 32f * 1.15f * 1.15f
        assertTrue(c.tilePx > 32f + (target - 32f) * 0.9f, "${c.tilePx}")
        run(c, 1f, 1f / 60f)
        assertFalse(c.moving)
        assertEquals(target, c.tilePx, 1e-3f)
        // The tile under the cursor stays under it, to within the whole-pixel corner.
        val now = c.screenToTile(focus, view)
        assertEquals(under.x, now.x, 1f / c.tilePx)
        assertEquals(under.y, now.y, 1f / c.tilePx)
    }

    @Test
    fun aNearGlideGlidesAndAFarOneJumps() {
        val c = camera(64f)
        c.view = view
        c.centreOn(140, 128)
        assertTrue(c.moving)
        assertEquals(128f, c.centreX)
        c.step(0.1f)
        assertTrue(c.centreX > 128f && c.centreX < 140.5f)
        run(c, 2f, 1f / 60f)
        assertEquals(140.5f, c.centreX, 1e-4f)
        assertEquals(128.5f, c.centreY, 1e-4f)
        // Over six screens away: straight there.
        c.centreOn(10, 10)
        assertFalse(c.moving)
        assertEquals(10.5f, c.centreX)
    }

    @Test
    fun theMapCornerIsOnAWholePixel() {
        val c = camera(37.3f)
        c.panBy(0.37f, 12.81f)
        val p = c.tileToScreen(0f, 0f, view)
        assertEquals(p.x, kotlin.math.round(p.x))
        assertEquals(p.y, kotlin.math.round(p.y))
        // A point goes there and back.
        val q = c.screenToTile(Offset(321f, 123f), view)
        val back = c.tileToScreen(q.x, q.y, view)
        assertTrue(abs(back.x - 321f) < 1e-2f && abs(back.y - 123f) < 1e-2f)
    }

    @Test
    fun levelsAndCrispZooms() {
        assertEquals(0, MapRenderer.levelFor(32f, 0))
        assertEquals(0, MapRenderer.levelFor(24f, 0))
        assertEquals(1, MapRenderer.levelFor(23f, 0))
        assertEquals(2, MapRenderer.levelFor(9f, 0))
        assertEquals(1, MapRenderer.levelFor(40f, 1))
        // To the nearest whole scale of the level's art, when it's within 12%.
        assertEquals(32f, MapRenderer.crispZoom(35f, 0, 8f, 256f))
        assertEquals(64f, MapRenderer.crispZoom(58f, 0, 8f, 256f))
        assertEquals(96f, MapRenderer.crispZoom(88f, 0, 8f, 256f))
        assertEquals(16f, MapRenderer.crispZoom(17.5f, 0, 8f, 256f))
        assertEquals(8f, MapRenderer.crispZoom(8.8f, 0, 8f, 256f))
        // Further off, the zoom stays where it was left.
        assertEquals(40f, MapRenderer.crispZoom(40f, 0, 8f, 256f))
        assertEquals(50f, MapRenderer.crispZoom(50f, 0, 8f, 256f))
        assertEquals(19f, MapRenderer.crispZoom(19f, 0, 8f, 256f))
        // Not past the camera's limits, and not when far out.
        assertEquals(64f, MapRenderer.crispZoom(68f, 0, 8f, 66f))
        assertEquals(90f, MapRenderer.crispZoom(90f, 0, 8f, 70f))
        assertEquals(4f, MapRenderer.crispZoom(4f, 0, 3f, 256f))
        // On Low the 16 pixel art is the sharpest, so three times it is crisp too.
        assertEquals(48f, MapRenderer.crispZoom(46f, 1, 8f, 256f))
    }

    @Test
    fun aPinchEndsAtACrispZoomOnlyWhenNear() {
        val c = camera(35f)
        c.easeZoomTo(MapRenderer.crispZoom(c.tilePx, 0, 8f, 256f), Offset(500f, 400f), view)
        run(c, 1f, 1f / 60f)
        assertEquals(32f, c.tilePx)
        assertFalse(c.moving)
        val far = camera(45f)
        far.easeZoomTo(MapRenderer.crispZoom(far.tilePx, 0, 8f, 256f), Offset(500f, 400f), view)
        assertFalse(far.moving)
        assertEquals(45f, far.tilePx)
    }

    @Test
    fun aLevelFadesInOnceItsBaked() {
        val f = LevelFade()
        f.update(1, true, 0.0)
        assertEquals(1f, f.progress(0.0))
        f.update(0, false, 1.0)
        // Waits on the bake, showing the old level.
        f.update(0, false, 1.3)
        assertEquals(0f, f.progress(1.3))
        assertEquals(1, f.from)
        // Baked: fades in from the last time it waited.
        f.update(0, true, 1.4)
        assertEquals(0.5f, f.progress(1.3 + LEVEL_FADE / 2), 1e-4f)
        assertEquals(1f, f.progress(1.3 + LEVEL_FADE))
        assertEquals(-1, f.from)
        // Not waited on for ever.
        f.update(1, false, 5.0)
        f.update(1, false, 5.0 + LEVEL_WAIT_MOST + 0.1)
        assertEquals(1f, f.progress(5.0 + LEVEL_WAIT_MOST + 0.1 + LEVEL_FADE))
    }

    @Test
    fun tilesJoinIntoRectangles() {
        // A 4 by 3 block with a notch out of its corner, inside a 6 by 5 area at 10, 20.
        val r = tileRects(10, 20, 16, 25) { x, y -> x in 11..14 && y in 21..23 && !(x == 14 && y == 23) }
        val cells = HashSet<Pair<Int, Int>>()
        var i = 0
        while (i < r.size) {
            for (y in r[i + 1] until r[i + 1] + r[i + 3]) for (x in r[i] until r[i] + r[i + 2]) assertTrue(cells.add(x to y))
            i += 4
        }
        assertEquals(11, cells.size)
        assertTrue(r.size / 4 <= 2)
        assertEquals(0, tileRects(0, 0, 4, 4) { _, _ -> false }.size)
    }

    @Test
    fun aPlaceIsCentredInTheMapLeftBesideAPanel() {
        for (aside in listOf(195f, -195f)) {
            val c = camera()
            c.view = view
            c.aside = aside
            c.centreOn(140, 130)
            run(c, 2f, 1f / 60f)
            val at = c.tileToScreen(140.5f, 130.5f, view)
            assertEquals(500f + aside, at.x, 1f)
            assertEquals(400f, at.y, 1f)
            assertEquals(140.5f, c.sightX, 0.05f)
        }
    }

    @Test
    fun aPlaceIsCentredForTheZoomBeingEasedTo() {
        val c = camera()
        c.view = view
        c.aside = 195f
        c.zoomToward(2f, Offset(500f, 400f), view)
        c.centreOn(140, 130)
        run(c, 2f, 1f / 60f)
        assertEquals(64f, c.tilePx)
        assertEquals(695f, c.tileToScreen(140.5f, 130.5f, view).x, 1f)
    }

    @Test
    fun centringBesideAPanelStaysOnTheMap() {
        val c = camera()
        c.view = view
        c.aside = 195f
        c.centreOn(0, 0)
        run(c, 2f, 1f / 60f)
        assertEquals(0f, c.centreX)
        // Still clear of the panel, which takes 390.
        assertTrue(c.tileToScreen(0f, 0f, view).x > 390f)
    }
}
