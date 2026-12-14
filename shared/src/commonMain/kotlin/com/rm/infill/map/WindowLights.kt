package com.rm.infill.map

import androidx.compose.ui.graphics.ImageBitmap
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap

/**
 * Where the buildings' windows are, from the lights sheets (files/atlas_<size>_lights.png,
 * written by tools/gen_tiles.py), and which of them are lit at each stage of the night.
 * One sheet serves every look, since the sprites sit in the same places.
 */
@OptIn(ExperimentalResourceApi::class)
class WindowLights(
    /** The packed sheets, biggest first. */
    private val packed: List<ByteArray>,
) {
    /** For each level, each look-free sprite's glass as pairs: column plus row times [ROW], then pane times 256 plus how much is glass. */
    private val levels = Array(packed.size) { level -> lazy { unpack(level) } }

    /** The glass in look-free [sprite] at [level], or null if it has none. Safe on the bake thread. */
    fun panes(level: Int, sprite: Int): IntArray? = levels[level].value[sprite]

    private fun unpack(level: Int): Array<IntArray?> {
        val image: ImageBitmap = packed[level].decodeToImageBitmap()
        val width = image.width
        val pixels = IntArray(width * image.height)
        image.readPixels(pixels)
        val found = ArrayList<Int>()
        return Array(Atlas.PER_LOOK) { sprite ->
            val r = sprite * 5
            val sx = Atlas.rects[r] shr level
            val sy = Atlas.rects[r + 1] shr level
            val w = Atlas.rects[r + 2] shr level
            val h = Atlas.rects[r + 3] shr level
            found.clear()
            for (row in 0 until h) for (col in 0 until w) {
                val p = pixels[(sy + row) * width + sx + col]
                if (p ushr 24 == 0) continue
                found += col + row * ROW
                found += (((p shr 16) and 0xff) shl 8) or ((p shr 8) and 0xff)
            }
            if (found.isEmpty()) null else found.toIntArray()
        }
    }

    companion object {
        const val ROW = 4096

        /**
         * How many stages a night has: one for each hour, so the windows go
         * off a few at a time through the evening and on again before dawn,
         * each change fading in over [MapRenderer.FADE_SECONDS]. Only the
         * lights are baked again at each, over the map already baked.
         */
        const val STAGES = 24

        /** The stage of the night at [hour]: the hour it's in, or the first of a run of hours with the same shares, so those aren't baked again. */
        fun stage(hour: Float): Int = FIRST_ALIKE[hour.toInt().mod(STAGES)]

        /**
         * Out of 256, the share of windows lit at each hour from midnight, in
         * homes and at work. Through the evening each is lower than the one
         * before and towards dawn higher, and a window lit at a lower share
         * is lit at every higher one, so only a few change at a time.
         */
        val HOME_SHARE = intArrayOf(
            90, 60, 35, 18, 28, 45, 80, 130, 130, 130, 130, 130,
            130, 130, 130, 160, 200, 200, 200, 195, 182, 165, 140, 112,
        )
        val WORK_SHARE = intArrayOf(
            25, 19, 14, 12, 14, 16, 40, 80, 80, 80, 80, 80,
            80, 80, 80, 115, 150, 150, 135, 100, 70, 55, 42, 32,
        )

        private val FIRST_ALIKE = IntArray(STAGES) { h ->
            var s = h
            while (s > 0 && HOME_SHARE[s - 1] == HOME_SHARE[h] && WORK_SHARE[s - 1] == WORK_SHARE[h]) s--
            s
        }

        /** Lamplight in homes, two tones of it, and cooler light at work. */
        val HOME_COLOURS = intArrayOf(0xFFC45C, 0xFFD88A)
        val WORK_COLOURS = intArrayOf(0xF4F0D2, 0xFFE6A8)
    }
}
