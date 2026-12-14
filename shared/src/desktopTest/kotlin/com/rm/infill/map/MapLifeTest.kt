package com.rm.infill.map

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.rm.infill.sim.CityMap
import com.rm.infill.sim.Terrain
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap
import java.io.File
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The water shimmer and moving leaves at the closest zoom, baked and drawn as the map does on a phone. */
@OptIn(ExperimentalResourceApi::class)
class MapLifeTest {
    private val files = listOf("src/commonMain/composeResources/files", "shared/src/commonMain/composeResources/files")
        .map(::File).first { it.isDirectory }

    private fun atlas(): TileAtlas {
        val names = listOf("spring", "summer", "autumn", "bare", "snow", "dry")
        val packed = listOf(32, 16, 8).map { size -> names.map { File(files, "atlas_${size}_$it.png").readBytes() } }
        val lights = listOf(32, 16, 8).map { File(files, "atlas_${it}_lights.png").readBytes() }
        return TileAtlas(packed, packed[0][Atlas.SUMMER].decodeToImageBitmap(), WindowLights(lights))
    }

    // A lake on the left half and woods on the right.
    private fun lakeAndWoods(): CityMap = CityMap(64, 64).apply {
        for (y in 0 until height) for (x in 0 until width) terrain[index(x, y)] = if (x < 32) Terrain.WATER else Terrain.TREES
    }

    // Plans and bakes until the screen is all baked, as the map's bake loop does.
    private fun settle(r: MapRenderer, level: Int, cx0: Int, cy0: Int, cx1: Int, cy1: Int, look: Int) {
        val sun = Sun(0.5f, 0.5f, 1f)
        repeat(20) {
            r.plan(level, cx0, cy0, cx1, cy1, look, 10, sun, 256f)
            if (r.settled) return
            while (true) {
                val q = r.nextRequest() ?: break
                r.store(q, r.bake(q))
            }
        }
    }

    @Test
    fun closestChunksHaveWaterAndTrees() {
        val r = MapRenderer(lakeAndWoods(), atlas(), Graphics(GraphicsLevel.High))
        settle(r, 0, 0, 0, 3, 3, Atlas.SUMMER)
        val lake = assertNotNull(r.baked(0, 1, 0))
        val woods = assertNotNull(r.baked(3, 1, 0))
        assertTrue(lake.water.isNotEmpty())
        assertTrue(woods.trees.isNotEmpty())
    }

    // A challenge town whose lake is small, with shores and buildings round it.
    @Test
    fun smallLakeShimmers() {
        val map = com.rm.infill.sim.SaveGame.read(File(files, "challenges/green_city.infill").readBytes()).map
        var waterTiles = 0
        for (i in 0 until map.size) if (map.terrain[i] == Terrain.WATER) waterTiles++
        val r = MapRenderer(map, atlas(), Graphics(GraphicsLevel.High))
        var area = 0
        for (cy in 0..r.lastChunkY) for (cx in 0..r.lastChunkX) {
            val water = r.bake(MapRenderer.Request(0L, cx, cy, 0, Atlas.SUMMER, null, 0, -1)).water
            for (i in water.indices step 4) {
                assertTrue(water[i + 2] > 0 && water[i + 3] > 0)
                area += water[i + 2] * water[i + 3]
            }
        }
        val tile = MapRenderer.TILE * MapRenderer.TILE
        assertTrue(area > waterTiles * tile / 3, "shimmer over a third of the water")
        assertTrue(area < waterTiles * tile, "none over the shores")
        System.getenv("LIFE_PNG")?.let { dumpLake(map, r, File(it)) }
    }

    // Draws the closest zoom on a phone round the town's widest water near land, at two times, to look at by eye.
    private fun dumpLake(map: CityMap, r: MapRenderer, dir: File) {
        var best = 0
        var bestAt = 0
        for (i in 0 until map.size) {
            if (map.terrain[i] != Terrain.WATER) continue
            var n = 0
            for (d in -3..3) for (e in -3..3) if (map.inside(i % map.width + e, i / map.width + d) && map.terrain[map.index(i % map.width + e, i / map.width + d)] == Terrain.WATER) n++
            if (n in (best + 1)..45) {
                best = n
                bestAt = i
            }
        }
        val view = Size(1080f, 2340f)
        val camera = Camera(map.width, map.height, 8f, 256f, 256f)
        camera.panBy((map.width / 2f - bestAt % map.width) * 256f, (map.height / 2f - bestAt / map.width) * 256f)
        val a = camera.screenToTile(androidx.compose.ui.geometry.Offset.Zero, view)
        val b = camera.screenToTile(androidx.compose.ui.geometry.Offset(view.width, view.height), view)
        val c = MapRenderer.CHUNK
        settle(r, 0, (a.x / c).toInt(), (a.y / c).toInt(), (b.x / c).toInt(), (b.y / c).toInt(), Atlas.SUMMER)
        val life = MapLife()
        dir.mkdirs()
        for (time in listOf(10.0, 12.0)) {
            val image = ImageBitmap(1080, 2340)
            CanvasDrawScope().draw(Density(2.75f), LayoutDirection.Ltr, Canvas(image), view) {
                for (cy in (a.y / c).toInt()..(b.y / c).toInt()) for (cx in (a.x / c).toInt()..(b.x / c).toInt()) {
                    val baked = r.baked(cx, cy, 0) ?: continue
                    val at = camera.tileToScreen((cx * c).toFloat(), (cy * c).toFloat(), size)
                    drawImage(baked.image, androidx.compose.ui.unit.IntOffset.Zero, androidx.compose.ui.unit.IntSize(baked.image.width, baked.image.height),
                        androidx.compose.ui.unit.IntOffset(at.x.toInt(), at.y.toInt()), androidx.compose.ui.unit.IntSize(c * 256, c * 256),
                        filterQuality = androidx.compose.ui.graphics.FilterQuality.None)
                }
                life.draw(this, r, camera, (a.x / c).toInt(), (a.y / c).toInt(), (b.x / c).toInt(), (b.y / c).toInt(), Atlas.SUMMER, time)
            }
            val px = IntArray(1080 * 2340).also { image.readPixels(it) }
            val out = java.awt.image.BufferedImage(1080, 2340, java.awt.image.BufferedImage.TYPE_INT_ARGB)
            out.setRGB(0, 0, 1080, 2340, px, 0, 1080)
            javax.imageio.ImageIO.write(out, "png", File(dir, "life-$time.png"))
        }
    }

    @Test
    fun phoneAtClosestZoomDrawsLife() {
        val map = lakeAndWoods()
        val r = MapRenderer(map, atlas(), Graphics(GraphicsLevel.High))
        // A phone 1080 by 2340 px at 256 px a tile, centred where the lake meets the woods.
        val view = Size(1080f, 2340f)
        val camera = Camera(map.width, map.height, 8f, 256f, 256f)
        assertTrue(r.levelFor(camera.tilePx) == 0)
        val a = camera.screenToTile(androidx.compose.ui.geometry.Offset.Zero, view)
        val b = camera.screenToTile(androidx.compose.ui.geometry.Offset(view.width, view.height), view)
        val cx0 = (a.x / MapRenderer.CHUNK).toInt()
        val cy0 = (a.y / MapRenderer.CHUNK).toInt()
        val cx1 = (b.x / MapRenderer.CHUNK).toInt()
        val cy1 = (b.y / MapRenderer.CHUNK).toInt()
        settle(r, 0, cx0, cy0, cx1, cy1, Atlas.SUMMER)
        val life = MapLife()
        fun frame(time: Double?): IntArray {
            val image = ImageBitmap(view.width.toInt(), view.height.toInt())
            CanvasDrawScope().draw(Density(2.75f), LayoutDirection.Ltr, Canvas(image), view) {
                drawRect(Color(0xFF3060A0))
                if (time != null) assertTrue(life.draw(this, r, camera, cx0, cy0, cx1, cy1, Atlas.SUMMER, time))
            }
            return IntArray(image.width * image.height).also { image.readPixels(it) }
        }
        val plain = frame(null)
        val now = frame(10.0)
        val later = frame(12.0)
        val w = view.width.toInt()
        // Left of the middle is water, right of it trees.
        fun changed(p: IntArray, q: IntArray, left: Boolean) =
            p.indices.count { (it % w < w / 2) == left && p[it] != q[it] }
        val total = view.width * view.height / 2
        assertTrue(changed(plain, now, left = true) > total * 0.01, "shimmer drawn on the water")
        assertTrue(changed(now, later, left = true) > total * 0.01, "shimmer moves on the water")
        assertTrue(changed(plain, now, left = false) > total * 0.01, "dapples drawn on the trees")
    }
}
