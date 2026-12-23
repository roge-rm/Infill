package com.rm.infill.map

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Where the view is looking. The centre is in tiles and the zoom is how many
 * screen pixels a tile takes, kept between [minTilePx] and [maxTilePx].
 *
 * Besides moving at once, the view can glide: a fling after a drag, a zoom
 * eased towards where the wheel or a pinch left it, and a glide to a tile.
 * [step] moves them on each frame while [moving].
 *
 * What's drawn goes through [tileToScreen], which puts the map's corner on a
 * whole pixel, so the chunks and everything over them move together.
 */
@Stable
class Camera(
    private val mapWidth: Int,
    private val mapHeight: Int,
    internal val minTilePx: Float,
    internal val maxTilePx: Float,
    startTilePx: Float,
) {
    var centreX by mutableFloatStateOf(mapWidth / 2f)
        private set
    var centreY by mutableFloatStateOf(mapHeight / 2f)
        private set
    var tilePx by mutableFloatStateOf(startTilePx.coerceIn(minTilePx, maxTilePx))
        private set

    /** True while a fling, an eased zoom or a glide is under way. */
    var moving by mutableStateOf(false)
        private set

    /** The view's size as last drawn, for how far a glide may go before it jumps instead. */
    var view = Size.Zero

    /** How far right of the view's middle the middle of the map in sight is, in pixels, with a panel over one side. */
    var aside = 0f

    /** The tile across at the middle of the map in sight. */
    val sightX: Float get() = centreX + aside / tilePx

    // A fling, in screen pixels a second.
    private var flingX = 0f
    private var flingY = 0f

    // An eased zoom: where it's going and the screen point that stays put.
    private var zoomTarget = 0f
    private var zoomFocus = Offset.Zero
    private var zoomView = Size.Zero

    // A glide to a tile: from, to, how long it takes and how far along it is, in seconds.
    private var glideFromX = 0f
    private var glideFromY = 0f
    private var glideToX = 0f
    private var glideToY = 0f
    private var glideTime = 0f
    private var glideAt = -1f

    /** Moves the map with a finger or a key: [dx] and [dy] are screen pixels. Stops a fling or a glide. */
    fun panBy(dx: Float, dy: Float) {
        flingX = 0f
        flingY = 0f
        glideAt = -1f
        move(dx, dy)
        updateMoving()
    }

    /** Zooms by [factor] and keeps the tile under [focus] where it is on screen. Stops an eased zoom or a glide. */
    fun zoomBy(factor: Float, focus: Offset, view: Size) {
        zoomTarget = 0f
        glideAt = -1f
        zoom(tilePx * factor, focus, view)
        updateMoving()
    }

    /** Eases the zoom by [factor] around [focus] over about [ZOOM_EASE] seconds, on from where the last ease was going. */
    fun zoomToward(factor: Float, focus: Offset, view: Size) {
        val from = if (zoomTarget > 0f) zoomTarget else tilePx
        easeZoomTo(from * factor, focus, view)
    }

    /** Eases the zoom to [target] pixels a tile around [focus]. A glide stops, so the zoom keeps its place. */
    fun easeZoomTo(target: Float, focus: Offset, view: Size) {
        glideAt = -1f
        zoomTarget = target.coerceIn(minTilePx, maxTilePx)
        zoomFocus = focus
        zoomView = view
        if (abs(zoomTarget - tilePx) < ZOOM_CLOSE * tilePx) zoom(zoomTarget, focus, view).also { zoomTarget = 0f }
        updateMoving()
    }

    /** Carries the view on at [vx], [vy] screen pixels a second, slowing to a stop. */
    fun fling(vx: Float, vy: Float) {
        val speed = hypot(vx, vy)
        if (speed < FLING_LEAST) return
        val k = min(1f, FLING_MOST / speed)
        flingX = vx * k
        flingY = vy * k
        glideAt = -1f
        updateMoving()
    }

    /** Stops a fling, a glide or an eased zoom where it is, for a tap, a new touch or a zoom key. */
    fun stop() {
        flingX = 0f
        flingY = 0f
        glideAt = -1f
        zoomTarget = 0f
        updateMoving()
    }

    /** Puts the centre at [x], [y] in tiles at once, kept on the map. */
    fun lookAt(x: Float, y: Float) {
        stop()
        centreX = x.coerceIn(0f, mapWidth.toFloat())
        centreY = y.coerceIn(0f, mapHeight.toFloat())
    }

    /** Glides until tile [x], [y] is in the middle of the map in sight, or as near as the map's edge lets it, or jumps there if it's many screens away. */
    fun centreOn(x: Int, y: Int) {
        flingX = 0f
        flingY = 0f
        // Worked out for the zoom an ease is on its way to.
        val zoom = if (zoomTarget > 0f) zoomTarget else tilePx
        val tx = (x + 0.5f - aside / zoom).coerceIn(0f, mapWidth.toFloat())
        val ty = y + 0.5f
        val far = hypot(tx - centreX, ty - centreY) * tilePx
        val screen = max(view.width, view.height)
        if (screen <= 0f || far > JUMP_SCREENS * screen) {
            centreX = tx
            centreY = ty
            glideAt = -1f
        } else {
            glideFromX = centreX
            glideFromY = centreY
            glideToX = tx
            glideToY = ty
            // Longer for further, up to a limit.
            glideTime = GLIDE_LEAST + (GLIDE_MOST - GLIDE_LEAST) * sqrt(min(1f, far / screen / JUMP_SCREENS))
            glideAt = 0f
        }
        updateMoving()
    }

    /** Moves whatever's under way on by [seconds]. False once nothing is. */
    fun step(seconds: Float): Boolean {
        if (zoomTarget > 0f) {
            // Closes on the target in log terms, so in and out ease alike.
            val k = 1f - exp(-seconds / ZOOM_EASE_TAU)
            val next = exp(ln(tilePx) + (ln(zoomTarget) - ln(tilePx)) * k)
            if (abs(zoomTarget - next) < ZOOM_CLOSE * zoomTarget) {
                zoom(zoomTarget, zoomFocus, zoomView)
                zoomTarget = 0f
            } else {
                zoom(next, zoomFocus, zoomView)
            }
        }
        if (flingX != 0f || flingY != 0f) {
            // The distance the decaying speed covers in this step, exactly, whatever the frame rate.
            val decay = exp(-FLING_FRICTION * seconds)
            val travel = (1f - decay) / FLING_FRICTION
            val beforeX = centreX
            val beforeY = centreY
            move(flingX * travel, flingY * travel)
            // Stopped by the map's edge on that axis.
            flingX = if (centreX == beforeX) 0f else flingX * decay
            flingY = if (centreY == beforeY) 0f else flingY * decay
            if (hypot(flingX, flingY) < FLING_STOP) {
                flingX = 0f
                flingY = 0f
            }
        }
        if (glideAt >= 0f) {
            glideAt += seconds
            val t = min(1f, glideAt / glideTime)
            val e = t * t * (3f - 2f * t)
            centreX = glideFromX + (glideToX - glideFromX) * e
            centreY = glideFromY + (glideToY - glideFromY) * e
            if (t >= 1f) glideAt = -1f
        }
        updateMoving()
        return moving
    }

    private fun updateMoving() {
        val now = zoomTarget > 0f || flingX != 0f || flingY != 0f || glideAt >= 0f
        if (now != moving) moving = now
    }

    private fun move(dx: Float, dy: Float) {
        centreX = (centreX - dx / tilePx).coerceIn(0f, mapWidth.toFloat())
        centreY = (centreY - dy / tilePx).coerceIn(0f, mapHeight.toFloat())
    }

    // The exact centre and zoom, without the whole-pixel corner, so repeated zooms don't drift.
    private fun zoom(to: Float, focus: Offset, view: Size) {
        val beforeX = centreX + (focus.x - view.width / 2f) / tilePx
        val beforeY = centreY + (focus.y - view.height / 2f) / tilePx
        tilePx = to.coerceIn(minTilePx, maxTilePx)
        val afterX = centreX + (focus.x - view.width / 2f) / tilePx
        val afterY = centreY + (focus.y - view.height / 2f) / tilePx
        centreX = (centreX + beforeX - afterX).coerceIn(0f, mapWidth.toFloat())
        centreY = (centreY + beforeY - afterY).coerceIn(0f, mapHeight.toFloat())
    }

    /** The map's top left corner on screen, on a whole pixel. */
    fun originX(view: Size): Float = floor(view.width / 2f - centreX * tilePx + 0.5f)
    fun originY(view: Size): Float = floor(view.height / 2f - centreY * tilePx + 0.5f)

    /** A screen point in tile coordinates. The tile is the whole part. */
    fun screenToTile(p: Offset, view: Size) = Offset(
        (p.x - originX(view)) / tilePx,
        (p.y - originY(view)) / tilePx,
    )

    /** The top left corner of a tile on screen. */
    fun tileToScreen(x: Float, y: Float, view: Size) = Offset(
        x * tilePx + originX(view),
        y * tilePx + originY(view),
    )

    internal companion object {
        /** About how long an eased zoom takes, and the time constant that gets it there. */
        const val ZOOM_EASE = 0.12f
        const val ZOOM_EASE_TAU = ZOOM_EASE / 3f

        /** An eased zoom this close to its target, as a share, is there. */
        const val ZOOM_CLOSE = 0.002f

        /** A fling loses about 1 - e^-4 of its speed a second. Its speed is capped, and below the least it doesn't start or stops. */
        const val FLING_FRICTION = 4f
        const val FLING_MOST = 8000f
        const val FLING_LEAST = 150f
        const val FLING_STOP = 15f

        /** A glide takes this long in seconds, more for further; past this many screens it jumps instead. */
        const val GLIDE_LEAST = 0.3f
        const val GLIDE_MOST = 0.7f
        const val JUMP_SCREENS = 6f
    }
}
