package com.rm.infill.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * The tiles from [x0], [y0] up to [x1], [y1] that pass [test], joined into
 * rectangles, each as x, y, width and height in tiles. Rows of the same span
 * are joined downwards, so a lake or a wood is a few rectangles.
 */
internal fun tileRects(x0: Int, y0: Int, x1: Int, y1: Int, test: (Int, Int) -> Boolean): IntArray {
    val w = x1 - x0
    val h = y1 - y0
    if (w <= 0 || h <= 0) return MapRenderer.NO_RECTS
    val open = BooleanArray(w * h) { test(x0 + it % w, y0 + it / w) }
    var out: IntArray? = null
    var n = 0
    for (y in 0 until h) {
        var x = 0
        while (x < w) {
            if (!open[y * w + x]) {
                x++
                continue
            }
            var rw = 1
            while (x + rw < w && open[y * w + x + rw]) rw++
            var rh = 1
            while (y + rh < h && (0 until rw).all { open[(y + rh) * w + x + it] }) rh++
            for (yy in y until y + rh) for (xx in x until x + rw) open[yy * w + xx] = false
            val o = out ?: IntArray(4 * w * h).also { out = it }
            o[n] = x0 + x
            o[n + 1] = y0 + y
            o[n + 2] = rw
            o[n + 3] = rh
            n += 4
            x += rw
        }
    }
    return out?.copyOf(n) ?: MapRenderer.NO_RECTS
}

/**
 * The open parts of the tiles from [x0], [y0] up to [x1], [y1], as rectangles
 * of [s] pixel tiles, each as x, y, width and height in pixels on the map.
 * [open] puts a tile's open part into its array as left, top, right and
 * bottom within the tile, or returns false if none is. Whole tiles are
 * joined as in [tileRects]; the rest go in one by one.
 */
internal fun lifeRects(x0: Int, y0: Int, x1: Int, y1: Int, s: Int, open: (Int, Int, IntArray) -> Boolean): IntArray {
    val part = IntArray(4)
    val parts = ArrayList<Int>()
    val whole = tileRects(x0, y0, x1, y1) { x, y ->
        if (!open(x, y, part)) return@tileRects false
        if (part[0] == 0 && part[1] == 0 && part[2] == s && part[3] == s) return@tileRects true
        parts += x * s + part[0]
        parts += y * s + part[1]
        parts += part[2] - part[0]
        parts += part[3] - part[1]
        false
    }
    if (parts.isEmpty() && whole.isEmpty()) return MapRenderer.NO_RECTS
    val out = IntArray(whole.size + parts.size)
    for (i in whole.indices) out[i] = whole[i] * s
    for (i in parts.indices) out[whole.size + i] = parts[i]
    return out
}

/**
 * A surface that notes how far sprites reach up over the tiles above their
 * own, for the water and leaves: for each of the [tiles] by [tiles] in the
 * chunk, how many pixel rows from its top are clear of anything drawn from
 * below, at [level].
 */
internal class Reach(private val inner: BakeSurface, private val tiles: Int, private val level: Int) : BakeSurface by inner {
    private val s = MapRenderer.TILE shr level

    /** Rows clear of every sprite from below. */
    val clear = IntArray(tiles * tiles) { s }

    /** Rows clear of sprites from below other than trees. */
    val clearOfBuilt = IntArray(tiles * tiles) { s }

    /** Set while trees are drawn. */
    var trees = false

    override fun copy(index: Int, dx: Int, dy: Int) {
        inner.copy(index, dx, dy)
        note(index, dx, dy)
    }

    override fun blend(index: Int, dx: Int, dy: Int) {
        inner.blend(index, dx, dy)
        note(index, dx, dy)
    }

    // The whole width of the sprite's rectangle counts, see-through or not.
    private fun note(index: Int, dx: Int, dy: Int) {
        val r = index * 5
        val top = dy - (Atlas.rects[r + 4] shr level)
        if (top >= dy) return
        val w = Atlas.rects[r + 2] shr level
        val c0 = max(0, floorDiv(dx, s))
        val c1 = min(tiles - 1, floorDiv(dx + w - 1, s))
        val row0 = max(0, floorDiv(top, s))
        val row1 = min(tiles - 1, floorDiv(dy, s) - 1)
        for (row in row0..row1) {
            val from = max(0, top - row * s)
            for (c in c0..c1) {
                val k = row * tiles + c
                if (from < clear[k]) clear[k] = from
                if (!trees && from < clearOfBuilt[k]) clearOfBuilt[k] = from
            }
        }
    }

    private fun floorDiv(a: Int, b: Int): Int = if (a >= 0) a / b else -((-a + b - 1) / b)
}

/**
 * The patterns drawn over open water and leafy trees at the closest level: a
 * scatter of light streaks on the water, scrolled two ways at once so they
 * glint where they cross, and dapples of light and shade on the trees. Made
 * once; drawing them allocates nothing.
 */
internal class MapLife {
    private val water = ShaderBrush(ImageShader(imageBitmapOf(streaks(), SIZE, SIZE), TileMode.Repeated, TileMode.Repeated))
    private val leaves = ShaderBrush(ImageShader(imageBitmapOf(dapples(), SIZE, SIZE), TileMode.Repeated, TileMode.Repeated))

    /**
     * Draws the life over the chunks [cx0], [cy0] to [cx1], [cy1] as baked at
     * level 0, at [time] real seconds, on the season's [look]: no shimmer on
     * frozen water, and no leaves when they're down. True if any was drawn.
     */
    fun draw(scope: DrawScope, renderer: MapRenderer, camera: Camera, cx0: Int, cy0: Int, cx1: Int, cy1: Int, look: Int, time: Double): Boolean = with(scope) {
        val frozen = look == Atlas.SNOW
        val bare = look == Atlas.BARE || look == Atlas.SNOW
        var drawn = false
        if (!frozen) {
            drawn = pass(renderer, camera, cx0, cy0, cx1, cy1, time, WATER_A_X, WATER_A_Y, 0f, water = true)
            if (drawn) pass(renderer, camera, cx0, cy0, cx1, cy1, time, WATER_B_X, WATER_B_Y, SIZE / 2f, water = true)
        }
        if (!bare && pass(renderer, camera, cx0, cy0, cx1, cy1, time, LEAVES_X, LEAVES_Y, 0f, water = false)) drawn = true
        drawn
    }

    // One pattern scrolled at [vx], [vy] art pixels a second over every rectangle of one kind on screen; true if there were any.
    private fun DrawScope.pass(
        renderer: MapRenderer, camera: Camera, cx0: Int, cy0: Int, cx1: Int, cy1: Int,
        time: Double, vx: Float, vy: Float, shift: Float, water: Boolean,
    ): Boolean {
        var any = false
        val k = camera.tilePx / MapRenderer.TILE
        // Kept within one pattern, so the numbers stay small however long the game runs.
        val sx = ((time * vx) % SIZE).toFloat() + shift
        val sy = ((time * vy) % SIZE).toFloat() + shift
        val brush = if (water) this@MapLife.water else leaves
        withTransform({
            translate(camera.originX(size) + sx * k, camera.originY(size) + sy * k)
            scale(k, k, Offset.Zero)
        }) {
            for (cy in max(0, cy0)..min(cy1, renderer.lastChunkY)) for (cx in max(0, cx0)..min(cx1, renderer.lastChunkX)) {
                val baked = renderer.baked(cx, cy, 0) ?: continue
                val rects = if (water) baked.water else baked.trees
                if (rects.isNotEmpty()) any = true
                var i = 0
                while (i < rects.size) {
                    drawRect(brush, Offset(rects[i] - sx, rects[i + 1] - sy), Size(rects[i + 2].toFloat(), rects[i + 3].toFloat()))
                    i += 4
                }
            }
        }
        return any
    }

    private companion object {
        /** The patterns' size in art pixels, at 32 a tile. */
        const val SIZE = 64

        /** How the patterns drift, in art pixels a real second. */
        const val WATER_A_X = 2.4f
        const val WATER_A_Y = 0.5f
        const val WATER_B_X = -1.7f
        const val WATER_B_Y = 0.8f
        const val LEAVES_X = 1.3f
        const val LEAVES_Y = 0.7f

        /** Short pale streaks, brighter in the middle, on clear ground. ARGB, alpha not multiplied in. */
        fun streaks(): IntArray {
            val px = IntArray(SIZE * SIZE)
            val r = Random(7)
            repeat(9) {
                val x = r.nextInt(SIZE)
                val y = r.nextInt(SIZE)
                val len = 3 + r.nextInt(5)
                val peak = 50 + r.nextInt(50)
                for (j in 0 until len) {
                    val edge = min(j, len - 1 - j)
                    val a = if (edge == 0) peak / 3 else peak
                    px[y * SIZE + (x + j) % SIZE] = (a shl 24) or STREAK
                }
            }
            return px
        }

        /** Soft round patches of sunlight and shade. */
        fun dapples(): IntArray {
            val px = IntArray(SIZE * SIZE)
            val r = Random(11)
            repeat(18) { n ->
                val light = n % 2 == 0
                val cx = r.nextInt(SIZE)
                val cy = r.nextInt(SIZE)
                val rad = 2 + r.nextInt(3)
                val peak = if (light) 46 else 40
                for (dy in -rad..rad) for (dx in -rad..rad) {
                    val d2 = dx * dx + dy * dy
                    if (d2 > rad * rad) continue
                    val a = peak * (rad * rad - d2) / (rad * rad)
                    val at = ((cy + dy + SIZE) % SIZE) * SIZE + (cx + dx + SIZE) % SIZE
                    if (a > (px[at] ushr 24)) px[at] = (a shl 24) or if (light) SUNLIT else SHADE
                }
            }
            return px
        }

        const val STREAK = 0xE8F4FF
        const val SUNLIT = 0xE8F0A0
        const val SHADE = 0x0C2A10
    }
}
