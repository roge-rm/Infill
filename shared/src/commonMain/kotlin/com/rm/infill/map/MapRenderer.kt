package com.rm.infill.map

import androidx.compose.ui.graphics.ImageBitmap
import com.rm.infill.sim.Bridge
import com.rm.infill.sim.BridgeKind
import com.rm.infill.sim.Balance
import com.rm.infill.sim.BuildingType
import com.rm.infill.sim.Generation
import com.rm.infill.sim.Density
import com.rm.infill.sim.Stop
import com.rm.infill.sim.CityMap
import com.rm.infill.sim.Heading
import com.rm.infill.sim.Junction
import com.rm.infill.sim.Port
import com.rm.infill.sim.Power
import com.rm.infill.sim.Rail
import com.rm.infill.sim.Resource
import com.rm.infill.sim.Road
import com.rm.infill.sim.RoadType
import com.rm.infill.sim.Terrain
import com.rm.infill.sim.Zone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Draws the map in chunks of [CHUNK] by [CHUNK] tiles, each baked into a bitmap
 * at one atlas level, in one look, with the shadows for one sun step.
 *
 * Nothing should ever be seen loading, so chunks are baked before they're
 * needed: the screen and a ring around it, the next sharper level when a zoom
 * is getting close to it, and the whole map at the two coarser levels, so a
 * zoom out has everything ready. A new look or sun step is baked alongside the
 * old one and each level switches over once every chunk on screen has it.
 * When the map changes, the chunks it touches go on showing until their new
 * bitmaps are ready ([changed]).
 *
 * Each frame, [plan] says what's on screen and gets the list of what to bake
 * next, in order. A baker (see [MapView]) takes them with [nextRequest], bakes
 * them wherever [bakeDispatcher] says and hands them back with [store].
 */
internal class MapRenderer(private val map: CityMap, private val atlas: TileAtlas, private val graphics: Graphics) {
    class Request(val key: Long, val cx: Int, val cy: Int, val level: Int, val look: Int, val sun: Sun?, val version: Int, val lights: Int) {
        /** The buildings with stacks whose top left tile is in the chunk, as pairs of map index and look-free sprite. */
        var plumes = IntArray(0)

        /** The same chunk baked for other lights, whose map and roofs are kept so only the lights are baked again. */
        var reuse: Baked? = null

        /** How staffed each building is, as [staffing] last took it, and that snapshot's count. */
        var staff = NO_STAFF
        var staffCount = 0
    }

    /**
     * A baked chunk: the map, on High what stands above its own tiles, drawn
     * over what moves, and at night the lit windows, drawn over the dark.
     */
    class Baked(
        val image: ImageBitmap,
        val roofs: ImageBitmap?,
        val lights: ImageBitmap? = null,
        /** Open water and leafy trees in the chunk at the closest level, as rectangles of pixels on the map for [MapLife]. */
        val water: IntArray = NO_RECTS,
        val trees: IntArray = NO_RECTS,
    )

    /** Whether the buildings' upper parts are baked apart, to go over what moves: on High. */
    val exact = graphics.level == GraphicsLevel.High

    private class Entry(val cx: Int, val cy: Int, val level: Int, val spec: Int, val baked: Baked, var used: Long, val version: Int, val lit: Boolean, val staffCount: Int) {
        val image get() = baked.image
    }

    private val cache = HashMap<Long, Entry>()
    private var bytes = 0L

    /** The cache's entries for each chunk and level, by [slot], for finding a stand-in without looking through the whole cache. */
    private val slots = arrayOfNulls<ArrayList<Entry>>(((map.width + CHUNK - 1) / CHUNK) * ((map.height + CHUNK - 1) / CHUNK) * LEVELS)

    private fun slot(cx: Int, cy: Int, level: Int) = (cy * chunksX + cx) * LEVELS + level

    private fun put(k: Long, e: Entry) {
        cache.put(k, e)?.let { unslot(it) }
        val s = slot(e.cx, e.cy, e.level)
        (slots[s] ?: ArrayList<Entry>(4).also { slots[s] = it }) += e
    }

    private fun evict(k: Long) {
        cache.remove(k)?.let {
            unslot(it)
            release(it.baked)
        }
    }

    private fun unslot(e: Entry) {
        slots[slot(e.cx, e.cy, e.level)]?.remove(e)
    }

    /** How many cache entries hold each bitmap, since a chunk baked for other lights shares its map and roofs. Counted in [bytes] once. */
    private val holders = HashMap<ImageBitmap, Int>()

    private fun hold(baked: Baked) {
        for (b in arrayOf(baked.image, baked.roofs, baked.lights)) {
            if (b == null) continue
            val n = holders[b] ?: 0
            if (n == 0) bytes += b.width.toLong() * b.height * 4
            holders[b] = n + 1
        }
    }

    private fun release(baked: Baked) {
        for (b in arrayOf(baked.image, baked.roofs, baked.lights)) {
            if (b == null) continue
            val n = holders[b] ?: continue
            if (n <= 1) {
                holders.remove(b)
                bytes -= b.width.toLong() * b.height * 4
            } else {
                holders[b] = n - 1
            }
        }
    }
    private var frame = 0L

    private val queue = ArrayList<Request>()
    private val queued = HashSet<Long>()
    private var queueAt = 0
    private val baking = HashSet<Long>()

    /** The chunks the screen is waiting on, so baking one of them is worth drawing again for. */
    private val onScreen = HashSet<Long>()

    // What each level is showing, as a spec, which only changes once all of the screen can, and what it's fading from.
    private val fades = Array(LEVELS) { Crossfade(FADE_SECONDS) }

    // The real time of the last plan, and the level it showed.
    private var now = 0.0
    private var lastLevel = -1

    // Set when the screen moves to another level, until it's all baked there.
    private var cold = true

    /**
     * The bitmaps chunks on screen showed before the map changed under them,
     * by key, kept and drawn while the rest of the change bakes so it all
     * shows at once; let go when the screen's all fresh or after [HOLD_MOST].
     */
    private val held = HashMap<Long, Entry>()
    private var heldSince = 0.0

    /** A chunk's bitmap from before a change, fading out under the new one since [start]. */
    private class Under(val entry: Entry, val start: Double)

    /** Chunks fading from before a change to after it, by key, once a change has all been baked. */
    private val unders = HashMap<Long, Under>()

    // When the first of [unders] is done, so they're only looked over then.
    private var undersDone = 0.0

    /** Set while a change made by the player is waiting to show, which shows straight away, with no fade. */
    var quick = false

    /** Set while the game's going fast, when the coarser levels keep the lights they have rather than bake each stage. */
    var fast = false

    // The lights asked for now and the ones before, whose chunks lend their map to a bake for new lights.
    private var nowLights = -1
    private var lastLights = -1

    // How staffed each building is, in percent by the tile at its top left, empty for all of them; replaced whole, never changed, so a bake can hold it.
    private var staff = NO_STAFF
    private var staffCount = 0

    /**
     * Takes how staffed each building is, in percent by the tile at its top
     * left, for the lit windows at work. Kept in steps of a tenth, and only
     * a change of step bakes the lights again, leaving the map under them.
     */
    fun staffing(shares: ByteArray) {
        var same = shares.size == staff.size
        if (same) for (k in shares.indices) if (step(shares[k].toInt()) != staff[k].toInt()) { same = false; break }
        if (same) return
        staff = ByteArray(shares.size) { step(shares[it].toInt()).toByte() }
        staffCount++
    }

    private fun step(share: Int) = (share.coerceIn(0, 100) + 5) / 10 * 10

    /** Goes up whenever a frame leaves something to bake. */
    val requests = MutableStateFlow(0)

    /** True once the first screen has been baked. Until then nothing is drawn. */
    var ready = false
        private set

    private val chunksX = (map.width + CHUNK - 1) / CHUNK
    private val chunksY = (map.height + CHUNK - 1) / CHUNK

    /** The last chunk across and down. */
    val lastChunkX get() = chunksX - 1
    val lastChunkY get() = chunksY - 1

    /** How many times each chunk has changed. A bitmap baked at an older count is out of date. */
    private val versions = IntArray(chunksX * chunksY)

    /** Each chunk's buildings with stacks, from its newest bake, and the version that was baked at. */
    private val plumes = arrayOfNulls<IntArray>(chunksX * chunksY)
    private val plumeVersions = IntArray(chunksX * chunksY) { -1 }

    /** Bakes dropped in a row by request key since the last one kept, as the map changed while they ran. */
    private val drops = HashMap<Long, Int>()

    /** The buildings with stacks in a chunk, as pairs of map index and look-free sprite; empty until it's baked. */
    fun plumes(cx: Int, cy: Int): IntArray = plumes[cy * chunksX + cx] ?: NO_PLUMES

    /** The atlas level for a zoom, never sharper than [Graphics.sharpest] allows. */
    fun levelFor(tilePx: Float): Int = levelFor(tilePx, graphics.sharpest)

    /**
     * The sun step a level is baked with, or -1 for no shadows. The coarsest
     * level has none, since they'd be a pixel or two, and so it never needs
     * baking again as the sun moves.
     */
    private fun stepFor(level: Int, sunStep: Int, sun: Sun): Int =
        if (graphics.shadows && level < LEVELS - 1 && sun.strength > 0f) sunStep else -1

    /**
     * Works out what the screen shows and what to bake next. The screen covers
     * chunks [cx0]..[cx1], [cy0]..[cy1]. [lights] is the stage of the night
     * the windows are lit for ([WindowLights.stage]) plus [WindowLights.STAGES]
     * times the era of the street lamps ([StreetLamps.era]), or -1 for no lights.
     * [month] is the one the sun is worked out for, and [now] the map's real
     * clock in seconds, for fading from one look, sun or lights to the next.
     */
    fun plan(level: Int, cx0: Int, cy0: Int, cx1: Int, cy1: Int, look: Int, sunStep: Int, sun: Sun, tilePx: Float, lights: Int = -1, month: Int = 0, now: Double = 0.0) {
        frame++
        this.now = now
        if (lights != nowLights) {
            lastLights = nowLights
            nowLights = lights
        }
        queue.clear()
        queued.clear()
        onScreen.clear()
        queueAt = 0
        val midX = (cx0 + cx1) / 2
        val midY = (cy0 + cy1) / 2

        // The screen at the look and step it should be in.
        val step = stepFor(level, sunStep, sun)
        val spec = specOf(look, step, lights, month)
        var complete = true
        forEachOutward(cx0, cy0, cx1, cy1, midX, midY) { cx, cy ->
            val k = key(cx, cy, level, spec)
            if (!touch(k, cx, cy)) {
                complete = false
                onScreen += k
                want(k, cx, cy, level, look, step, sun, lights, month)
            }
        }
        val fade = fades[level]
        if (level != lastLevel) cold = true
        if (complete) {
            // Faded over only when this level was showing already, so its old bitmaps are at hand.
            fade.switchTo(spec, now, fade = !cold)
            cold = false
            ready = true
        }
        if (fade.shown >= 0 && fade.shown != spec) {
            // Keep what's showing now until the change is ready.
            forEachOutward(cx0, cy0, cx1, cy1, midX, midY) { cx, cy -> touch(key(cx, cy, level, fade.shown), cx, cy) }
        }
        if (fade.fading(now)) {
            forEachOutward(cx0, cy0, cx1, cy1, midX, midY) { cx, cy -> touch(key(cx, cy, level, fade.from), cx, cy) }
        }
        settled = complete
        lastLevel = level
        // The change all baked, or kept waiting long enough: let the old bitmaps go.
        if (held.isNotEmpty() && (complete || now - heldSince >= HOLD_MOST)) letGo()
        if (unders.isNotEmpty() && now >= undersDone) endUnders()

        // A ring around the screen, for panning.
        forEachOutward(cx0 - RING, cy0 - RING, cx1 + RING, cy1 + RING, midX, midY) { cx, cy ->
            val k = key(cx, cy, level, spec)
            if (!touch(k, cx, cy)) want(k, cx, cy, level, look, step, sun, lights, month)
        }

        // The sharper level, when a zoom in is getting near it.
        if (level > graphics.sharpest && tilePx >= NEAR_SHARPER * THRESHOLDS[level - 1]) {
            val finer = level - 1
            val s = stepFor(finer, sunStep, sun)
            val fs = specOf(look, s, lights, month)
            forEachOutward(cx0, cy0, cx1, cy1, midX, midY) { cx, cy ->
                val k = key(cx, cy, finer, fs)
                if (!touch(k, cx, cy)) want(k, cx, cy, finer, look, s, sun, lights, month)
            }
        }

        // The whole map at the coarser levels, for zooming out.
        for (coarse in max(level + 1, max(1, graphics.sharpest)) until LEVELS) {
            val s = stepFor(coarse, sunStep, sun)
            val cs = specOf(look, s, lights, month)
            forEachOutward(0, 0, chunksX - 1, chunksY - 1, midX, midY) { cx, cy ->
                val k = key(cx, cy, coarse, cs)
                if (!touch(k, cx, cy) && !(fast && lights >= 0 && litAlike(cx, cy, coarse, cs))) want(k, cx, cy, coarse, look, s, sun, lights, month)
            }
        }

        if (queue.isNotEmpty()) requests.value++
    }

    /**
     * True while the screen is still changing by itself: a level fading from
     * one look to the next, or bitmaps held back for the rest of a change. The
     * map has to be drawn every frame meanwhile.
     */
    val busy: Boolean get() = fades[max(0, lastLevel)].fading(now) || held.isNotEmpty() || unders.isNotEmpty()

    /** Whether anything on [level] is fading this frame, see [before]. */
    fun fading(level: Int): Boolean = fades[level].progress(now) < 1f || unders.isNotEmpty()

    /** How far the chunk [before] last answered for has faded in, 0 to 1. */
    var beforeFade = 1f
        private set

    /** True if the last [plan] found every chunk on screen baked and up to date. */
    var settled = false
        private set

    /** Shows the bitmaps baked for a change, fading them in over the old ones unless it's [quick]. */
    private fun letGo() {
        for ((k, e) in held) {
            val under = unders[k]
            when {
                quick || cache[k] == null -> release(e.baked)
                // Already fading from an older one: the new one takes the top's place, as for a level.
                under != null -> release(e.baked)
                else -> {
                    if (unders.isEmpty()) undersDone = now + FADE_SECONDS
                    unders[k] = Under(e, now)
                }
            }
        }
        held.clear()
    }

    /** The bitmap to draw for a chunk: what its level is showing, or the nearest thing to it that's baked. */
    fun image(cx: Int, cy: Int, level: Int): ImageBitmap? = baked(cx, cy, level)?.image

    /** The roofs to draw over what moves on a chunk, from the same bake as [image]. */
    fun roofs(cx: Int, cy: Int, level: Int): ImageBitmap? = baked(cx, cy, level)?.roofs

    /** The lit windows to draw over the dark on a chunk, from the same bake as [image]; null if none are lit. */
    fun lights(cx: Int, cy: Int, level: Int): ImageBitmap? = baked(cx, cy, level)?.lights

    /** Lets go of the old bitmaps of chunks done fading. */
    private fun endUnders() {
        undersDone = Double.MAX_VALUE
        val it = unders.values.iterator()
        while (it.hasNext()) {
            val u = it.next()
            if (now - u.start >= FADE_SECONDS) {
                release(u.entry.baked)
                it.remove()
            } else {
                undersDone = min(undersDone, u.start + FADE_SECONDS)
            }
        }
    }

    /** What a chunk is baked as, see [image]. */
    fun baked(cx: Int, cy: Int, level: Int): Baked? {
        val shown = fades[level].shown
        if (shown >= 0) {
            val k = key(cx, cy, level, shown)
            if (held.isNotEmpty()) held[k]?.let { return it.baked }
            cache[k]?.let { return it.baked }
        }
        // Coarser levels first, since they're soft rather than too busy, then sharper ones.
        for (l in level until LEVELS) standIn(cx, cy, l)?.let { return it }
        for (l in level - 1 downTo 0) standIn(cx, cy, l)?.let { return it }
        return null
    }

    /** Whether a chunk at [level] is baked up to date for [spec] but other lights, and if so keeps it in use. */
    private fun litAlike(cx: Int, cy: Int, level: Int, spec: Int): Boolean {
        val list = slots[slot(cx, cy, level)] ?: return false
        for (e in list) {
            if (e.lit && e.spec and LIGHTS_BITS.inv() == spec and LIGHTS_BITS.inv() && fresh(e, cx, cy)) {
                e.used = frame
                return true
            }
        }
        return false
    }

    /** The most lately used bitmap of a chunk at [level], whatever it was baked for. */
    private fun standIn(cx: Int, cy: Int, level: Int): Baked? {
        val list = slots[slot(cx, cy, level)] ?: return null
        var best: Entry? = null
        for (e in list) if (best == null || e.used > best.used) best = e
        return best?.baked
    }

    /**
     * What a chunk on [level] is fading from, drawn under [baked] at full
     * strength while the new one rises over it at [beforeFade]; null when it
     * isn't fading, or that chunk has nothing to fade from.
     */
    fun before(cx: Int, cy: Int, level: Int): Baked? {
        val fade = fades[level]
        if (fade.shown < 0) return null
        val k = key(cx, cy, level, fade.shown)
        if (held.isNotEmpty() && k in held) return null
        if (unders.isNotEmpty()) {
            unders[k]?.let {
                beforeFade = ((now - it.start) / FADE_SECONDS).toFloat().coerceIn(0f, 1f)
                return it.entry.baked
            }
        }
        if (fade.from < 0) return null
        beforeFade = fade.progress(now)
        val top = cache[k] ?: return null
        val under = cache[key(cx, cy, level, fade.from)] ?: return null
        // Not across a change to the map, which would show both.
        return if (under.version == top.version) under.baked else null
    }

    /** The next chunk to bake, or null when everything the last frame wanted is done. */
    fun nextRequest(): Request? {
        while (queueAt < queue.size) {
            val r = queue[queueAt++]
            if (r.key in baking || fresh(cache[r.key], r.cx, r.cy)) continue
            baking += r.key
            return r
        }
        return null
    }

    /**
     * Keeps a baked chunk. If the map changed while it was baking, it may
     * show half of each, so it's dropped and baked again while an older one
     * stands in; after [MOST_DROPS] in a row it's kept anyway, so a busy
     * chunk still gets drawn. Out of date, it stands in until the next one's
     * ready. True if the screen was waiting on it.
     */
    fun store(request: Request, image: Baked): Boolean {
        baking -= request.key
        val c = request.cy * chunksX + request.cx
        if (request.version != versions[c] && cache[request.key] != null) {
            val dropped = drops[request.key] ?: 0
            if (dropped < MOST_DROPS) {
                drops[request.key] = dropped + 1
                // Drawn again if it's on screen, which asks for it again.
                return request.key in onScreen
            }
        }
        drops.remove(request.key)
        if (request.version >= plumeVersions[c]) {
            plumes[c] = request.plumes
            plumeVersions[c] = request.version
        }
        val old = cache[request.key]
        if (old != null) {
            if (old.version > request.version) return false
            // Showing, and out of date: kept on screen until the rest of the change is baked too.
            val newer = old.version < request.version || old.lit && old.staffCount != request.staffCount
            if (newer && request.key in onScreen && request.level == lastLevel && !cold && held[request.key] == null) {
                if (held.isEmpty()) heldSince = now
                held[request.key] = old
            } else {
                release(old.baked)
            }
        }
        put(request.key, Entry(request.cx, request.cy, request.level, (request.key and SPEC_MASK).toInt(), image, frame, request.version, request.lights >= 0, request.staffCount))
        hold(image)
        while (bytes > graphics.cacheBytes && cache.size > 1) {
            var oldest = 0L
            var used = Long.MAX_VALUE
            for ((k, e) in cache) if (e.used < used) {
                used = e.used
                oldest = k
            }
            // Everything left is in use this frame, with held and fading bitmaps over the budget for a moment: keep it.
            if (used >= frame) break
            evict(oldest)
        }
        return request.key in onScreen
    }

    /** Marks the chunks that show tile [x], [y] out of date, including those its sprites and shadows reach. */
    fun changed(x: Int, y: Int) {
        // The cover a building on this tile casts reaches up and across from it.
        for (cy in max(0, y - TALLEST - SPRITE_ROWS - 1) / CHUNK..min(chunksY - 1, max(0, y) / CHUNK)) {
            for (cx in max(0, x - WIDEST) / CHUNK..min(chunksX - 1, (x + WIDEST) / CHUNK)) coverDirty[cy * chunksX + cx] = true
        }
        coverStale = true
        for (cy in (y - max(SHADOW_MARGIN, SPRITE_ROWS)) / CHUNK..(y + SHADOW_MARGIN + 1) / CHUNK) {
            for (cx in (x - SHADOW_MARGIN) / CHUNK..(x + SHADOW_MARGIN) / CHUNK) {
                if (cx in 0 until chunksX && cy in 0 until chunksY) versions[cy * chunksX + cx]++
            }
        }
    }

    /** Bakes a chunk. Safe on a background thread with [PixelSurface], as long as the map isn't changed meanwhile. */
    fun bake(r: Request): Baked {
        // Only the lights have changed: the map, roofs and shade are kept from the chunk this reuses.
        val reuse = r.reuse
        if (r.lights >= 0 && reuse != null) return bakeLights(r, reuse)
        val level = r.level
        val s = TILE shr level
        // At the closest level the bake notes what reaches up over the water and trees, for their life.
        val life = level == 0 && graphics.life
        val plain = newSurface(atlas, level, CHUNK * s, roofs = exact)
        val reach = if (life) Reach(plain, CHUNK, level) else null
        val surface = reach ?: plain
        val x0 = r.cx * CHUNK
        val y0 = r.cy * CHUNK
        val x1 = min(x0 + CHUNK, map.width)
        val y1 = min(y0 + CHUNK, map.height)
        val base = r.look * Atlas.PER_LOOK
        bakeShown.clear()
        val stacks = ArrayList<Int>()

        // The ground.
        for (ty in y0 until y1) for (tx in x0 until x1) {
            val dx = (tx - x0) * s
            val dy = (ty - y0) * s
            val h = tileHash(tx, ty)
            val i = map.index(tx, ty)
            val grime = map.grimeLevel(i)
            val road = RoadType.of(map.road[i])
            val rail = map.rail[i] != Rail.NONE
            if (map.terrain[i] == Terrain.WATER) {
                surface.copy(base + Atlas.WATER + h % Atlas.WATER_COUNT, dx, dy)
                if (grime > 0) surface.fill(dx, dy, s, s, MURK, MURK_ALPHA[grime])
                val foul = map.foulLevel(i)
                if (foul > 0) surface.fill(dx, dy, s, s, SEWAGE, SEWAGE_ALPHA[foul])
                shores(surface, base, tx, ty, dx, dy)
                val kind = map.bridgeKind(i)
                val ew = if (rail || road != null) (map.bridge[i].toInt() and Bridge.ACROSS) != 0 else false
                val axis = if (ew) 1 else 0
                val pier = if (kind != null) pierFor(kind, tx, ty, ew) else -1
                // A swing bridge turns on a round pier under the deck.
                if (pier == PIER_PIVOT) surface.blend(base + Atlas.PIER + pier * 2 + axis, dx, dy)
                if (rail && (kind == null || kind == BridgeKind.TRESTLE)) {
                    val mask = railMask(tx, ty)
                    surface.blend(base + Atlas.TRESTLE + if (mask and 5 != 0 && mask and 10 == 0 || mask == 0) 0 else 1, dx, dy)
                    surface.blend(base + Atlas.TRACK + mask, dx, dy)
                } else if (rail) {
                    surface.blend(base + Atlas.BRIDGE + deckOf(kind) * 2 + axis, dx, dy)
                    surface.blend(base + Atlas.TRACK + railMask(tx, ty), dx, dy)
                    surface.blend(base + Atlas.RAILS + sidesOf(kind) * 2 + axis, dx, dy)
                } else if (road != null) {
                    val mask = roadMask(tx, ty)
                    val timber = road == RoadType.DIRT || road == RoadType.GRAVEL || road == RoadType.LANE
                    // Plain bridges from before there were kinds: timber for the light roads, stone for the rest.
                    val deck = if (kind == null) (if (timber) DECK_WOOD else DECK_STONE) else deckOf(kind)
                    val sides = if (kind == null) (if (timber) SIDES_WOOD else SIDES_STONE) else sidesOf(kind)
                    surface.blend(base + Atlas.BRIDGE + deck * 2 + axis, dx, dy)
                    roadTile(surface, base, road, i, tx, ty, mask, dx, dy, level)
                    surface.blend(base + Atlas.RAILS + sides * 2 + axis, dx, dy)
                }
                if (pier >= 0 && pier != PIER_PIVOT) surface.blend(base + Atlas.PIER + pier * 2 + axis, dx, dy)
            } else {
                surface.copy(base + Atlas.GRASS + h % Atlas.GRASS_COUNT, dx, dy)
                // Stones showing where there's a seam underneath, until something's built over it.
                val seam = map.resource[i]
                if (seam >= Resource.ORE && map.building[i] == 0 && road == null && !rail) {
                    surface.blend(base + Atlas.SEAM + seam - Resource.ORE, dx, dy)
                }
                if (grime > 0) soot(surface, grime, h, dx, dy, s, level)
                if (map.brownfield[i].toInt() != 0) brownfield(surface, h, dx, dy, s, level)
                // Land filled in from the water: raw fill, greening over as the years go.
                val fresh = map.fresh[i].toInt()
                if (fresh > 0) surface.fill(dx, dy, s, s, FILL, FILL_ALPHA * fresh / com.rm.infill.sim.Balance.FRESH_YEARS)
                val zone = map.zone[i]
                if (zone != Zone.NONE && map.building[i] == 0) zoneTint(surface, zone, map.density[i], tx, ty, dx, dy, s, level)
                // The way from a lot to its road, on the ground, so the houses stand over it.
                if (road == null) pathway(surface, map.pathway[i].toInt(), tx, ty, dx, dy, s, level)
                if (road != null) roadTile(surface, base, road, i, tx, ty, roadMask(tx, ty), dx, dy, level)
                // What the crossing has: stop signs, lights, a roundabout or an overpass.
                val control = map.control[i]
                when {
                    road == null || control < Junction.STOP -> {}
                    control == Junction.ROUNDABOUT -> surface.blend(base + Atlas.ROUNDABOUT + roadMask(tx, ty), dx, dy)
                    // The other road carried over this one on a deck, across the way this one runs.
                    control == Junction.INTERCHANGE -> {
                        val h = map.roadHeading[i].toInt()
                        val across = h == Heading.EAST.toInt() || h == Heading.WEST.toInt() || (h == 0 && !road(tx, ty - 1))
                        surface.blend(base + if (across) Atlas.OVERPASS else Atlas.OVERPASS + 1, dx, dy)
                    }
                    else -> surface.blend(base + Atlas.JUNCTION + control - Junction.STOP, dx, dy)
                }
                if (road != null && map.lane[i].toInt() != 0) lanes(surface, tx, ty, dx, dy, s)
                if (road != null && map.cycleLane[i].toInt() != 0) cycleLanes(surface, tx, ty, dx, dy, s)
                if (road != null) verges(surface, tx, ty, dx, dy, s, level)
                if (road != null) transitOn(surface, base, i, tx, ty, dx, dy)
                if (map.bank[i].toInt() != 0) embankment(surface, tx, ty, dx, dy, s, r.look == Atlas.SNOW)
                // Where a tunnel comes up.
                val opens = map.portal[i].toInt()
                if (opens != 0) surface.blend(base + Atlas.PORTAL + (if (map.lowRail[i].toInt() != 0) 4 else 0) + opens - 1, dx, dy)
                if (rail && road != null) {
                    // A level crossing, drawn over the road the way the track runs.
                    val mask = railMask(tx, ty)
                    surface.blend(base + Atlas.CROSSING + if (mask and 10 != 0 && mask and 5 == 0) 1 else 0, dx, dy)
                } else if (rail) {
                    surface.blend(base + Atlas.TRACK + railMask(tx, ty), dx, dy)
                }
            }
        }

        // Shadows, from casters up to a few tiles outside the chunk.
        val sun = r.sun
        if (sun != null) {
            surface.beginShadows(SHADOW_ALPHA * sun.strength)
            val thin = r.look == Atlas.BARE || r.look == Atlas.SNOW
            // A building's shadow is cast from its top left tile, so big ones reach in from further up and left.
            for (ty in max(0, y0 - SHADOW_MARGIN - TALLEST + 1) until min(map.height, y1 + SHADOW_MARGIN)) {
                for (tx in max(0, x0 - SHADOW_MARGIN - WIDEST + 1) until min(map.width, x1 + SHADOW_MARGIN)) {
                    val id = spriteAt(tx, ty, anchorOnly = true) ?: continue
                    shadows(surface, level, id, (tx - x0) * s, (ty - y0) * s, sun, thin && id < Atlas.COTTAGE)
                }
            }
            surface.endShadows()
        }
        keepShade(surface.shadowMask(), x0, y0, x1, y1, s)

        // Sprites, back rows first, each building from its bottom row so what's in
        // front of it covers it. The rows below this chunk reach up into it.
        // Wide buildings reach in from the columns to the left.
        for (ty in y0 until min(y1 + SPRITE_ROWS, map.height)) for (tx in max(0, x0 - WIDEST + 1) until x1) {
            val i = map.index(tx, ty)
            val type = map.buildingType[i].toInt()
            if (type != 0) {
                val (ax, ay) = anchor(tx, ty)
                if (ax != tx || ty != bottom(tx, ty)) continue
                val sprite = buildingSprite(ax, ay)
                // What stands above its own tiles goes on the roofs, over what moves behind it.
                surface.raiseAbove((ay - y0) * s)
                surface.blend(base + sprite, (ax - x0) * s, (ay - y0) * s)
                if (ax >= x0 && ay in y0 until y1 && Atlas.plumeCount[sprite] > 0) {
                    stacks += map.index(ax, ay)
                    stacks += sprite
                }
                if (map.forSale[i]) surface.blend(base + Atlas.FOR_SALE, (ax - x0) * s, (ay - y0) * s)
                continue
            }
            surface.raiseAbove((ty - y0) * s)
            if (map.terrain[i] == Terrain.TREES) {
                // Trees in the worst of the grime lose their leaves.
                val treeBase = if (map.grimeLevel(i) == 3 && r.look != Atlas.SNOW) Atlas.BARE * Atlas.PER_LOOK else base
                reach?.trees = true
                surface.blend(treeBase + treeSprite(tx, ty), (tx - x0) * s, (ty - y0) * s)
                reach?.trees = false
            } else {
                // A lot cleared lately shows as dug ground until the town builds on it.
                if (map.rubble[i].toInt() != 0 && map.terrain[i] != Terrain.WATER && map.road[i] == Road.NONE && map.rail[i] == Rail.NONE) {
                    surface.blend(base + Atlas.SITE_SMALL, (tx - x0) * s, (ty - y0) * s)
                }
                if (map.streetTrees[i].toInt() != 0) surface.blend(base + Atlas.STREET_TREES, (tx - x0) * s, (ty - y0) * s)
                // Cable underground isn't seen from above. A phone line shares the power poles where there are any.
                if (map.power[i] != Power.NONE && !map.cable(i)) surface.blend(base + lineSprite(tx, ty), (tx - x0) * s, (ty - y0) * s)
                else if (map.phone[i].toInt() != 0 && !map.duct(i)) surface.blend(base + phoneSprite(tx, ty), (tx - x0) * s, (ty - y0) * s)
            }
        }
        surface.raiseAbove(BakeSurface.NO_ROOFS)
        r.plumes = stacks.toIntArray()
        val day = Baked(
            surface.finish(), surface.finishRoofs(),
            water = if (reach != null) lifeRects(x0, y0, x1, y1, s) { x, y, part -> openWater(x, y, reach.clear[(y - y0) * CHUNK + x - x0], part) } else NO_RECTS,
            trees = if (reach != null) lifeRects(x0, y0, x1, y1, s) { x, y, part -> leafy(x, y, reach.clearOfBuilt[(y - y0) * CHUNK + x - x0], part) } else NO_RECTS,
        )
        return if (r.lights >= 0) bakeLights(r, day) else day
    }

    /**
     * The lights alone for [r], over the map and roofs of [reuse]: the street
     * lamps, then the sprites in the same order as [bake], each hiding the
     * lights behind it and lighting its own windows.
     *
     * Where there's a glow, the lights are baked with a pixel round the chunk
     * from the tiles next to it, so the glow carries on across chunk edges.
     */
    private fun bakeLights(r: Request, reuse: Baked): Baked {
        val level = r.level
        val s = TILE shr level
        val m = if (level == LEVELS - 1) 0 else 1
        val surface = newSurface(atlas, level, CHUNK * s + 2 * m)
        val x0 = r.cx * CHUNK
        val y0 = r.cy * CHUNK
        val x1 = min(x0 + CHUNK, map.width)
        val y1 = min(y0 + CHUNK, map.height)
        val base = r.look * Atlas.PER_LOOK
        bakeShown.clear()
        val stacks = ArrayList<Int>()
        surface.beginLights()
        streetLamps(surface, x0, y0, x1, y1, s, level, r.lights / WindowLights.STAGES, m)
        // One more column on the right and row above, whose sprites reach into the margin.
        for (ty in max(0, y0 - m) until min(y1 + SPRITE_ROWS, map.height)) for (tx in max(0, x0 - WIDEST + 1) until min(x1 + m, map.width)) {
            val i = map.index(tx, ty)
            if (map.buildingType[i].toInt() != 0) {
                val (ax, ay) = anchor(tx, ty)
                if (ax != tx || ty != bottom(tx, ty)) continue
                val sprite = buildingSprite(ax, ay)
                val dx = (ax - x0) * s + m
                val dy = (ay - y0) * s + m
                surface.cover(base + sprite, dx, dy)
                lightWindows(surface, level, sprite, ax, ay, dx, dy, r.lights % WindowLights.STAGES, r.staff)
                if (ax in x0 until x1 && ay in y0 until y1 && Atlas.plumeCount[sprite] > 0) {
                    stacks += map.index(ax, ay)
                    stacks += sprite
                }
                if (map.forSale[i]) surface.cover(base + Atlas.FOR_SALE, dx, dy)
                continue
            }
            val dx = (tx - x0) * s + m
            val dy = (ty - y0) * s + m
            if (map.terrain[i] == Terrain.TREES) {
                val treeBase = if (map.grimeLevel(i) == 3 && r.look != Atlas.SNOW) Atlas.BARE * Atlas.PER_LOOK else base
                surface.cover(treeBase + treeSprite(tx, ty), dx, dy)
            } else {
                if (map.streetTrees[i].toInt() != 0) surface.cover(base + Atlas.STREET_TREES, dx, dy)
                if (map.power[i] != Power.NONE && !map.cable(i)) surface.cover(base + lineSprite(tx, ty), dx, dy)
                else if (map.phone[i].toInt() != 0 && !map.duct(i)) surface.cover(base + phoneSprite(tx, ty), dx, dy)
            }
        }
        r.plumes = stacks.toIntArray()
        return Baked(reuse.image, reuse.roofs, surface.finishLights(m), reuse.water, reuse.trees)
    }

    /**
     * Lights some of the windows of the building drawn at [dx], [dy] from its
     * top left tile [ax], [ay]: in homes with people living in them, and at
     * work as it's staffed ([staff], by building) and open, more or fewer by the
     * [stage] of the night.
     */
    private fun lightWindows(surface: BakeSurface, level: Int, sprite: Int, ax: Int, ay: Int, dx: Int, dy: Int, stage: Int, staff: ByteArray) {
        val i = map.index(ax, ay)
        if (map.site[i].toInt() != 0 || map.forSale[i] || map.fire[i].toInt() != 0) return
        val panes = atlas.lights.panes(level, sprite) ?: return
        val type = map.buildingType[i].toInt() - 1
        val zone = BuildingType.entries[type].zone
        val home = zone == Zone.RESIDENTIAL || zone == Zone.MIXED
        // Work shut by floodwater is dark, as the sim shuts it.
        if (!home && (map.flood[i].toInt() and 0xff) >= Balance.FLOODED) return
        val staffed = if (i < staff.size) staff[i].toInt() else 100
        val share = if (home) WindowLights.HOME_SHARE[stage] else WindowLights.WORK_SHARE[stage] * staffed / 100
        if (share == 0) return
        // The same seed all night, so the windows lit later are some of those lit earlier.
        val seed = tileHash(ax, ay)
        surface.light(panes, sprite, dx, dy, seed, share, if (home) WindowLights.HOME_COLOURS else WindowLights.WORK_COLOURS)
    }

    /**
     * Pools of light under the street lamps of [era] ([StreetLamps.era]), from
     * lamps on the chunk and a tile round it, so a pool over its edge carries
     * on into the next chunk. Laid before the sprites, which hide them.
     */
    private fun streetLamps(surface: BakeSurface, x0: Int, y0: Int, x1: Int, y1: Int, s: Int, level: Int, era: Int, margin: Int) {
        val peak = StreetLamps.PEAK[era] * StreetLamps.LEVEL_SHARE[level] / 4
        val radius = s * StreetLamps.RADIUS[era] / 32f
        val colour = StreetLamps.COLOURS[era]
        for (ty in max(0, y0 - 1) until min(map.height, y1 + 1)) for (tx in max(0, x0 - 1) until min(map.width, x1 + 1)) {
            val side = lampSide(tx, ty, era)
            if (side < 0) continue
            // The lamp stands on the curb by the lots, so its pool leans that way.
            val ox = if (side == 1) LAMP_LEAN else if (side == 3) -LAMP_LEAN else 0f
            val oy = if (side == 0) -LAMP_LEAN else 0f
            surface.pool((tx - x0 + 0.5f + ox) * s + margin, (ty - y0 + 0.5f + oy) * s + margin, radius, peak, colour)
        }
    }

    /**
     * Whether road tile [tx], [ty] has a street lamp in [era], and if so which
     * side it leans to: 0 north, 1 east, 3 west or 4 the middle; -1
     * for none. Streets have them every other tile where they pass built lots
     * other than farms, every third with gas; highways only where they meet another road.
     */
    private fun lampSide(tx: Int, ty: Int, era: Int): Int {
        val i = map.index(tx, ty)
        val road = RoadType.of(map.road[i]) ?: return -1
        if (map.terrain[i] == Terrain.WATER) return -1
        val h = tileHash(tx, ty)
        if ((h ushr 8) % StreetLamps.OUT == 0) return -1
        when (road) {
            RoadType.HIGHWAY -> return if (era > 0 && map.control[i] == Junction.INTERCHANGE) 4 else -1
            RoadType.RAMP -> return if (era > 0 && (tx + ty) % 2 == 0) 4 else -1
            else -> {}
        }
        if ((tx + ty) % (if (era == 0) 3 else 2) != 0) return -1
        fun built(x: Int, y: Int): Boolean {
            if (!map.inside(x, y)) return false
            val type = map.buildingType[map.index(x, y)].toInt()
            return type != 0 && BuildingType.entries[type - 1].zone != Zone.FARMLAND
        }
        // The north side first, since buildings to the south stand up over the road and hide a pool on their side.
        if (built(tx, ty - 1)) return 0
        val east = built(tx + 1, ty)
        val west = built(tx - 1, ty)
        if (east && west) return if (h and 1 == 0) 1 else 3
        if (east) return 1
        if (west) return 3
        // Lots only to the south, or across the diagonal at a corner.
        return if (built(tx, ty + 1) || built(tx - 1, ty - 1) || built(tx + 1, ty - 1) || built(tx - 1, ty + 1) || built(tx + 1, ty + 1)) 4 else -1
    }

    /** Banks along the sides of a water tile that touch land, and in corners where only the diagonal does. */
    private fun shores(surface: BakeSurface, base: Int, tx: Int, ty: Int, dx: Int, dy: Int) {
        val n = land(tx, ty - 1)
        val e = land(tx + 1, ty)
        val s = land(tx, ty + 1)
        val w = land(tx - 1, ty)
        if (n) surface.blend(base + Atlas.SHORE, dx, dy)
        if (e) surface.blend(base + Atlas.SHORE + 1, dx, dy)
        if (s) surface.blend(base + Atlas.SHORE + 2, dx, dy)
        if (w) surface.blend(base + Atlas.SHORE + 3, dx, dy)
        if (!n && !e && land(tx + 1, ty - 1)) surface.blend(base + Atlas.CORNER, dx, dy)
        if (!s && !e && land(tx + 1, ty + 1)) surface.blend(base + Atlas.CORNER + 1, dx, dy)
        if (!s && !w && land(tx - 1, ty + 1)) surface.blend(base + Atlas.CORNER + 2, dx, dy)
        if (!n && !w && land(tx - 1, ty - 1)) surface.blend(base + Atlas.CORNER + 3, dx, dy)
    }

    private fun land(x: Int, y: Int) = map.inside(x, y) && map.terrainAt(x, y) != Terrain.WATER

    /**
     * The part of water tile [x], [y] that shimmers, into [part] as left, top,
     * right and bottom: clear of the shore and the top [clear] rows, as far as
     * nothing from below reaches up over it. False if there's none.
     */
    private fun openWater(x: Int, y: Int, clear: Int, part: IntArray): Boolean {
        val i = map.index(x, y)
        if (map.terrain[i] != Terrain.WATER || map.building[i] != 0 || map.road[i] != Road.NONE || map.rail[i] != Rail.NONE) return false
        if (map.bridge[i].toInt() != 0) return false
        val top = if (land(x, y - 1) || land(x - 1, y - 1) || land(x + 1, y - 1)) SHORE_IN else 0
        val bottom = if (land(x, y + 1) || land(x - 1, y + 1) || land(x + 1, y + 1)) TILE - SHORE_IN else TILE
        part[0] = if (land(x - 1, y)) SHORE_IN else 0
        part[1] = top
        part[2] = if (land(x + 1, y)) TILE - SHORE_IN else TILE
        part[3] = min(bottom, clear)
        return part[3] - part[1] >= LIFE_LEAST
    }

    /** The part of tree tile [x], [y] in leaf whose leaves move, as for [openWater]. */
    private fun leafy(x: Int, y: Int, clear: Int, part: IntArray): Boolean {
        val i = map.index(x, y)
        if (map.terrain[i] != Terrain.TREES || map.buildingType[i].toInt() != 0 || map.grimeLevel(i) == 3) return false
        part[0] = 0
        part[1] = 0
        part[2] = TILE
        part[3] = clear
        return clear >= LIFE_LEAST
    }

    /**
     * The look-free sprite that stands on a tile and casts a shadow: a tree, a
     * power pole, or a building from its top left tile. Null if nothing does.
     */
    private fun spriteAt(tx: Int, ty: Int, anchorOnly: Boolean): Int? {
        val i = map.index(tx, ty)
        val type = map.buildingType[i].toInt()
        if (type != 0) {
            val (ax, ay) = anchor(tx, ty)
            if (anchorOnly && (ax != tx || ay != ty)) return null
            return buildingSprite(ax, ay)
        }
        if (map.terrain[i] == Terrain.TREES) return treeSprite(tx, ty)
        if (map.power[i] != Power.NONE && !map.cable(i)) return lineSprite(tx, ty)
        if (map.phone[i].toInt() != 0 && !map.duct(i)) return phoneSprite(tx, ty)
        if (map.streetTrees[i].toInt() != 0) return Atlas.STREET_TREES
        return null
    }

    /** What a bridge of [kind] is built of underneath: timber, stone or concrete, or steel plate. */
    private fun deckOf(kind: BridgeKind?): Int = when (kind) {
        null, BridgeKind.TRESTLE -> DECK_WOOD
        BridgeKind.SWING, BridgeKind.TRUSS, BridgeKind.LIFT -> DECK_STEEL
        else -> DECK_STONE
    }

    /** What runs along its sides. */
    private fun sidesOf(kind: BridgeKind?): Int = when (kind) {
        null, BridgeKind.TRESTLE -> SIDES_WOOD
        BridgeKind.CONCRETE -> SIDES_STONE
        BridgeKind.TRUSS -> SIDES_TRUSS
        BridgeKind.SWING, BridgeKind.LIFT -> SIDES_GIRDER
        BridgeKind.SUSPENSION, BridgeKind.CABLE_STAYED -> SIDES_CABLE
    }

    /**
     * What stands up from the bridge of [kind] on tile [x], [y], by where the
     * tile is along it: a suspension bridge's towers a quarter of the way in
     * from each end, a cable-stayed one's pylon and a swing bridge's pivot in
     * the middle, a lift bridge's towers at each end; or -1 for nothing.
     */
    private fun pierFor(kind: BridgeKind, x: Int, y: Int, ew: Boolean): Int {
        val dx = if (ew) 1 else 0
        val dy = if (ew) 0 else 1
        fun on(k: Int) = map.inside(x + dx * k, y + dy * k) && map.bridged(map.index(x + dx * k, y + dy * k))
        var before = 0
        while (on(-(before + 1))) before++
        var after = 0
        while (on(after + 1)) after++
        val n = before + after + 1
        return when (kind) {
            BridgeKind.SUSPENSION -> if (before == n / 4 || after == n / 4) PIER_TOWER else -1
            BridgeKind.CABLE_STAYED -> if (before == n / 2) PIER_PYLON else -1
            BridgeKind.SWING -> if (before == n / 2) PIER_PIVOT else -1
            BridgeKind.LIFT -> if (before == 0 || after == 0) PIER_LIFT else -1
            else -> -1
        }
    }

    /**
     * The sprite for the building whose top left tile is [x], [y]. When the
     * building next to it on the west or north is the same type and shows the
     * same variant, it takes its next variant instead, so a row of them varies.
     */
    private fun buildingSprite(x: Int, y: Int, shown: HashMap<Int, Int> = bakeShown): Int {
        val type = map.buildingType[map.index(x, y)].toInt() - 1
        val t = BuildingType.entries[type]
        // A building still going up is its site, dug or framed.
        val site = map.site[map.index(x, y)].toInt()
        if (site > 0) {
            // A site the shape of the lot.
            val sprite = when {
                t.width == 1 && t.height == 1 -> Atlas.SITE_SMALL
                t.width == 2 && t.height == 1 -> Atlas.SITE_WIDE
                t.width == 1 && t.height == 2 -> Atlas.SITE_DEEP
                t.width >= 3 && t.height >= 3 -> Atlas.SITE_HUGE
                else -> Atlas.SITE_LARGE
            }
            return sprite + site - 1
        }
        if (t.railway) {
            // The pair of looks for the side the track is on, south or east being the second pair.
            val side = Rail.trackSide(map, t, x, y)
            val far = side == Heading.SOUTH.toInt() || side == Heading.EAST.toInt()
            return BuildingSprites.sprite(type, (if (far) 2 else 0) + (map.buildingVariant[map.index(x, y)].toInt() and 0xff) % 2)
        }
        if (t.port) {
            // Likewise the side the water's on.
            val side = Port.waterSide(map, t, x, y)
            val far = side == Heading.SOUTH.toInt() || side == Heading.EAST.toInt()
            return BuildingSprites.sprite(type, (if (far) 2 else 0) + (map.buildingVariant[map.index(x, y)].toInt() and 0xff) % 2)
        }
        return BuildingSprites.sprite(type, shownVariant(x, y, type, BuildingSprites.variants(type), shown))
    }

    /**
     * The variant shown on [x], [y], which follows from those shown to its west
     * and north, so it's worked out from the north-west and remembered for the
     * bake in [shown]. The same map always gives the same answer, whichever
     * chunk asks.
     */
    private fun shownVariant(x: Int, y: Int, type: Int, n: Int, shown: HashMap<Int, Int>): Int {
        val i = map.index(x, y)
        var v = (map.buildingVariant[i].toInt() and 0xff) % n
        if (n == 1) return v
        shown[i]?.let { return it }
        val west = if (sameType(x - 1, y, type)) shownVariant(x - 1, y, type, n, shown) else -1
        val north = if (sameType(x, y - 1, type)) shownVariant(x, y - 1, type, n, shown) else -1
        repeat(n) { if (v == west || v == north) v = (v + 1) % n }
        shown[i] = v
        return v
    }

    private fun sameType(x: Int, y: Int, type: Int) = map.inside(x, y) && map.buildingType[map.index(x, y)].toInt() - 1 == type

    /**
     * Variants worked out during one bake, on the baking thread, and during
     * one [updateCover], on the screen's: one map each, as both can run at once.
     */
    private val bakeShown = HashMap<Int, Int>()
    private val coverShown = HashMap<Int, Int>()

    /** The top left tile of the building on [x], [y]. */
    // ---- what's behind the buildings ---------------------------------------------

    /**
     * For each tile, in each quarter across it, how far down from its top a
     * building in front of it covers it, in 32nds of a tile; 32 where none
     * does. Buildings stand taller than their own tiles, so they hide what
     * moves on the tiles behind them.
     */
    private val cover = ByteArray(map.size * QUARTERS) { FULL.toByte() }

    /** The chunks whose [cover] needs working out again, and whether any do. */
    private val coverDirty = BooleanArray(chunksX * chunksY) { true }
    private var coverStale = true

    /** For each building sprite, by its place in the atlas: in each quarter tile across it, its first row with anything drawn, in 32nds of a tile from its top. */
    private val spriteTops = HashMap<Int, IntArray>()

    /** Works out [cover] again on the chunks where buildings have changed, from the sprites at [level] in [look]. */
    fun updateCover(level: Int, look: Int) {
        if (!coverStale) return
        coverStale = false
        for (c in coverDirty.indices) {
            if (!coverDirty[c]) continue
            coverDirty[c] = false
            coverChunk(c % chunksX, c / chunksX, level, look)
        }
    }

    /** Works out [cover] on one chunk, from the buildings below it and to its left whose sprites reach into it. */
    private fun coverChunk(cx: Int, cy: Int, level: Int, look: Int) {
        val x0 = cx * CHUNK
        val y0 = cy * CHUNK
        val x1 = min(x0 + CHUNK, map.width)
        val y1 = min(y0 + CHUNK, map.height)
        for (ty in y0 until y1) for (tx in x0 until x1) {
            val k = map.index(tx, ty) * QUARTERS
            for (q in 0 until QUARTERS) cover[k + q] = FULL.toByte()
        }
        coverShown.clear()
        val pixels = atlas.pixels(level, look)
        val width = atlas.width(level)
        for (ty in y0 + 1 until min(map.height, y1 + SPRITE_ROWS + TALLEST + 1)) for (tx in max(0, x0 - WIDEST - 1) until x1) {
            val i = map.index(tx, ty)
            if (map.buildingType[i].toInt() == 0) continue
            val (ax, ay) = anchor(tx, ty)
            if (ax != tx || ty != bottom(tx, ty)) continue
            val sprite = look * Atlas.PER_LOOK + buildingSprite(ax, ay, coverShown)
            val lift = Atlas.rects[sprite * 5 + 4]
            if (lift <= 0) continue
            val tops = spriteTops.getOrPut(sprite) { tops(sprite, pixels, width, level) }
            // The sprite's top edge in 32nds of a tile down from the map's top, at its footprint's top row.
            val base = ay * FULL - lift
            for ((q, top) in tops.withIndex()) {
                val qx = ax * QUARTERS + q
                val x = qx / QUARTERS
                if (x >= x1) break
                if (x < x0) continue
                val from = base + top
                // Down the rows above the footprint that this part of the sprite reaches into, on this chunk.
                var row = max(from.floorDiv(FULL), y0)
                while (row < min(ay, y1)) {
                    if (row >= 0) {
                        val k = map.index(x, row) * QUARTERS + qx % QUARTERS
                        val starts = (from - row * FULL).coerceIn(0, FULL)
                        if (starts < cover[k]) cover[k] = starts.toByte()
                    }
                    row++
                }
            }
        }
    }

    /**
     * Where shadows fall, for darkening what moves through them: for each
     * tile, a bit for each of [SHADE_CELLS] by [SHADE_CELLS] cells, row by
     * row. Kept from the last bake of each chunk.
     */
    private val shade = LongArray(map.size)

    private fun keepShade(mask: BooleanArray?, x0: Int, y0: Int, x1: Int, y1: Int, s: Int) {
        val size = CHUNK * s
        for (ty in y0 until y1) for (tx in x0 until x1) {
            var bits = 0L
            if (mask != null) {
                for (cy in 0 until SHADE_CELLS) for (cx in 0 until SHADE_CELLS) {
                    val px = (tx - x0) * s + (cx * 2 + 1) * s / (SHADE_CELLS * 2)
                    val py = (ty - y0) * s + (cy * 2 + 1) * s / (SHADE_CELLS * 2)
                    if (mask[py * size + px]) bits = bits or (1L shl (cy * SHADE_CELLS + cx))
                }
            }
            shade[map.index(tx, ty)] = bits
        }
    }

    /** The shadow cells on tile [i], see [shade]. */
    fun shadeOf(i: Int): Long = shade[i]

    /** How far down from its top quarter [q] of tile [i] is covered by a building in front, in 32nds of a tile. */
    fun coverOf(i: Int, q: Int): Int = cover[i * QUARTERS + q].toInt()

    /** Whether something on the map at [x], [y] tiles is behind a building in front of it. */
    fun hidden(x: Float, y: Float): Boolean {
        val tx = x.toInt()
        val ty = y.toInt()
        if (x < 0 || y < 0 || tx >= map.width || ty >= map.height) return false
        val q = ((x - tx) * QUARTERS).toInt().coerceIn(0, QUARTERS - 1)
        return (y - ty) * FULL >= cover[map.index(tx, ty) * QUARTERS + q]
    }

    private fun tops(sprite: Int, pixels: IntArray, width: Int, level: Int): IntArray {
        val r = sprite * 5
        val sx = Atlas.rects[r] shr level
        val sy = Atlas.rects[r + 1] shr level
        val w = Atlas.rects[r + 2] shr level
        val h = Atlas.rects[r + 3] shr level
        val step = (FULL / QUARTERS) shr level
        val quarters = (Atlas.rects[r + 2] + FULL / QUARTERS - 1) / (FULL / QUARTERS)
        return IntArray(quarters) { q ->
            var top = h
            for (col in q * step until minOf(w, (q + 1) * step)) {
                for (row in 0 until h) {
                    if (row >= top) break
                    if ((pixels[(sy + row) * width + sx + col] ushr 24) >= OPAQUE) {
                        top = row
                        break
                    }
                }
            }
            top shl level
        }
    }

    private fun anchor(x: Int, y: Int): Pair<Int, Int> {
        val id = map.building[map.index(x, y)]
        var ax = x
        var ay = y
        while (ax > 0 && map.building[map.index(ax - 1, y)] == id) ax--
        while (ay > 0 && map.building[map.index(ax, ay - 1)] == id) ay--
        return ax to ay
    }

    /** The bottom row of the building on [x], [y]. */
    private fun bottom(x: Int, y: Int): Int {
        val id = map.building[map.index(x, y)]
        var by = y
        while (by < map.height - 1 && map.building[map.index(x, by + 1)] == id) by++
        return by
    }

    /** A pole or a pylon, with its wires to the neighbours that carry the same kind of line. */
    private fun lineSprite(x: Int, y: Int): Int {
        val kind = map.power[map.index(x, y)]
        // Over track there's no pole, just the wires across.
        if (map.rail[map.index(x, y)] != Rail.NONE) return (if (kind == Power.HIGH) Atlas.HV_SPAN else Atlas.POWER_SPAN) + spanAcross(x, y)
        return (if (kind == Power.HIGH) Atlas.HV_LINE else Atlas.POWER_LINE) + powerMask(x, y, kind)
    }

    /** Which neighbours a line's wires run to: lines of its kind, power stations and substations. */
    /** A phone line's pole and wires, joined to the line each way and to exchanges and masts. */
    private fun phoneSprite(x: Int, y: Int): Int {
        val kind = map.phone[map.index(x, y)]
        if (map.rail[map.index(x, y)] != Rail.NONE) return (if (kind == com.rm.infill.sim.Phone.FIBRE) Atlas.FIBRE_SPAN else Atlas.COPPER_SPAN) + spanAcross(x, y)
        fun joins(nx: Int, ny: Int): Boolean {
            if (!map.inside(nx, ny)) return false
            val j = map.index(nx, ny)
            if (map.phone[j] == kind) return true
            val type = map.buildingType[j].toInt() - 1
            return type == BuildingType.EXCHANGE.ordinal || type == BuildingType.CELL_TOWER.ordinal
        }
        var m = 0
        if (joins(x, y - 1)) m = m or 1
        if (joins(x + 1, y)) m = m or 2
        if (joins(x, y + 1)) m = m or 4
        if (joins(x - 1, y)) m = m or 8
        return (if (kind == com.rm.infill.sim.Phone.FIBRE) Atlas.FIBRE_LINE else Atlas.COPPER_LINE) + m
    }

    /** 1 when the track under a span runs north to south, so the wires go east to west. */
    private fun spanAcross(x: Int, y: Int): Int {
        fun rail(nx: Int, ny: Int) = map.inside(nx, ny) && map.rail[map.index(nx, ny)] != Rail.NONE
        return if (rail(x, y - 1) || rail(x, y + 1)) 1 else 0
    }

    private fun powerMask(x: Int, y: Int, kind: Byte): Int {
        var m = 0
        if (carries(x, y - 1, kind)) m = m or 1
        if (carries(x + 1, y, kind)) m = m or 2
        if (carries(x, y + 1, kind)) m = m or 4
        if (carries(x - 1, y, kind)) m = m or 8
        return m
    }

    private fun carries(x: Int, y: Int, kind: Byte): Boolean {
        if (!map.inside(x, y)) return false
        val i = map.index(x, y)
        if (map.building[i] == 0) return map.power[i] == kind
        val type = map.buildingType[i].toInt() - 1
        if (type < 0) return false
        val t = BuildingType.entries[type]
        return Generation.station(t) || t == BuildingType.SUBSTATION
    }

    /**
     * The way from a lot off the road to the road: a narrow path down its west
     * side or along its south side, or a back lane along one edge. Gone when
     * zoomed well out, where it would only be noise.
     */
    private fun pathway(surface: BakeSurface, p: Int, tx: Int, ty: Int, dx: Int, dy: Int, s: Int, level: Int) {
        if (level >= 2) return
        // Everything's drawn along a tile's bottom and left edges, where every house has open yard: the
        // roofs stand in the rest. A lane on a lot's top or right side is drawn by the tile beyond it.
        val below = if (map.inside(tx, ty + 1)) map.pathway[map.index(tx, ty + 1)].toInt() else 0
        val left = if (map.inside(tx - 1, ty)) map.pathway[map.index(tx - 1, ty)].toInt() else 0
        if (p == 0 && below and LANE_N == 0 && left and LANE_E == 0) return
        val w = max(1, s * 4 / 32)
        val lane = max(2, s * 5 / 32)
        // Paths meet at each tile's bottom left corner: north is up the left edge from it, east along the
        // bottom edge. South and west are drawn by the tile beyond, unless that's the road the path meets.
        if (p != 0) {
            val colour = pathColour(p)
            // A shop's or works' way is as wide as a lane, for the deliveries.
            val pw = if (p and WIDE_WAY != 0) lane else w
            val alpha = if (p and WIDE_WAY != 0) BACK_LANE_ALPHA else PATH_ALPHA
            if (p and 1 != 0 || (p and 4 != 0 && roadAt(tx, ty + 1))) surface.fill(dx, dy, pw, s, colour, alpha)
            if (p and 2 != 0 || (p and 8 != 0 && roadAt(tx - 1, ty))) surface.fill(dx, dy + s - pw, s, pw, colour, alpha)
            if (p and LANE_S != 0) surface.fill(dx, dy + s - lane, s, lane, colour, BACK_LANE_ALPHA)
            if (p and LANE_W != 0) surface.fill(dx, dy, lane, s, colour, BACK_LANE_ALPHA)
            // A path that comes onto a lane running along this tile's top or right side meets it at the bottom
            // left corner like any other, so it carries on up the left edge or along the bottom to reach it.
            if (p and 15 != 0) {
                if (p and LANE_N != 0) surface.fill(dx, dy, pw, s, colour, alpha)
                if (p and LANE_E != 0) surface.fill(dx, dy + s - pw, s, pw, colour, alpha)
            }
        }
        if (below and LANE_N != 0) surface.fill(dx, dy + s - lane, s, lane, pathColour(below), BACK_LANE_ALPHA)
        if (left and LANE_E != 0) surface.fill(dx, dy, lane, s, pathColour(left), BACK_LANE_ALPHA)
    }

    /**
     * Where a path or lane meets this road, across the grass verge at the
     * road's edge to the pavement, so it's seen to get there.
     */
    private fun verges(surface: BakeSurface, tx: Int, ty: Int, dx: Int, dy: Int, s: Int, level: Int) {
        if (level >= 2) return
        fun at(x: Int, y: Int) = if (map.inside(x, y) && map.road[map.index(x, y)] == Road.NONE) map.pathway[map.index(x, y)].toInt() else 0
        fun colour(p: Int) = pathColour(p)
        val reach = vergeOf(map.road[map.index(tx, ty)])
        if (reach == 0) return
        val verge = max(1, s * reach / 32)
        val w = max(1, s * 4 / 32)
        val lane = max(2, s * 5 / 32)
        val n = at(tx, ty - 1)
        val so = at(tx, ty + 1)
        val we = at(tx - 1, ty)
        val ea = at(tx + 1, ty)
        // Paths: down the left edge from above or below, along the bottom from either side.
        fun width(p: Int) = if (p and WIDE_WAY != 0) lane else w
        fun alpha(p: Int) = if (p and WIDE_WAY != 0) BACK_LANE_ALPHA else PATH_ALPHA
        if (n and 4 != 0) surface.fill(dx, dy, width(n), verge, colour(n), alpha(n))
        if (so and 1 != 0) surface.fill(dx, dy + s - verge, width(so), verge, colour(so), alpha(so))
        if (we and 2 != 0) surface.fill(dx, dy + s - width(we), verge, width(we), colour(we), alpha(we))
        if (ea and 8 != 0) surface.fill(dx + s - verge, dy + s - width(ea), verge, width(ea), colour(ea), alpha(ea))
        // Lanes along a row reach in from the side; lanes down a column from above or below.
        fun rowLane(x: Int, y: Int): Int {
            val own = at(x, y)
            if (own and LANE_S != 0) return own
            val below = at(x, y + 1)
            return if (below and LANE_N != 0) below else 0
        }
        fun columnLane(x: Int, y: Int): Int {
            val own = at(x, y)
            if (own and LANE_W != 0) return own
            val left = at(x - 1, y)
            return if (left and LANE_E != 0) left else 0
        }
        rowLane(tx - 1, ty).let { if (it != 0) surface.fill(dx, dy + s - lane, verge, lane, colour(it), BACK_LANE_ALPHA) }
        rowLane(tx + 1, ty).let { if (it != 0) surface.fill(dx + s - verge, dy + s - lane, verge, lane, colour(it), BACK_LANE_ALPHA) }
        columnLane(tx, ty - 1).let { if (it != 0) surface.fill(dx, dy, lane, verge, colour(it), BACK_LANE_ALPHA) }
        columnLane(tx, ty + 1).let { if (it != 0) surface.fill(dx, dy + s - verge, lane, verge, colour(it), BACK_LANE_ALPHA) }
    }

    /**
     * How far in from a road tile's edge a path or lane may run, in 32nds: to
     * where the sidewalk starts on a street, to the gravel or dirt on a
     * country road, and not at all where the pavement meets the lot.
     */
    private fun vergeOf(road: Byte): Int = when (RoadType.of(road)) {
        RoadType.DIRT, RoadType.GRAVEL -> ROAD_EDGE
        RoadType.LANE -> LANE_EDGE
        RoadType.STREET, RoadType.ONE_WAY_STREET -> STREET_EDGE
        else -> 0
    }

    /** What a path or lane's made of, by [CityMap.pathway]: where two meet on a tile their marks add up, so the better wins. */
    private fun pathColour(p: Int) = PATH_COLOURS[minOf(PATH_COLOURS.size - 1, (p shr 8) and 3)]

    private fun roadAt(x: Int, y: Int) = map.inside(x, y) && map.road[map.index(x, y)] != Road.NONE

    /** Grime over the ground: a darker wash and, the worse it is, more bare dirt showing. */
    private fun soot(surface: BakeSurface, level: Int, h: Int, dx: Int, dy: Int, s: Int, atlasLevel: Int) {
        surface.fill(dx, dy, s, s, SOOT, SOOT_ALPHA[level])
        val patch = max(1, 4 shr atlasLevel)
        val spots = level * 3
        for (k in 0 until spots) {
            val px = ((h ushr (k * 3)) + k * 7) % (s - patch + 1)
            val py = ((h ushr (k * 2 + 1)) + k * 11) % (s - patch + 1)
            surface.fill(dx + px, dy + py, patch, patch, DIRT, 150)
        }
    }

    /** Fouled works land: dark, bare, rust-stained ground. */
    private fun brownfield(surface: BakeSurface, h: Int, dx: Int, dy: Int, s: Int, atlasLevel: Int) {
        surface.fill(dx, dy, s, s, SOOT, 170)
        val patch = max(1, 6 shr atlasLevel)
        for (k in 0 until 6) {
            val px = ((h ushr (k * 3)) + k * 5) % (s - patch + 1)
            val py = ((h ushr (k * 2 + 1)) + k * 9) % (s - patch + 1)
            surface.fill(dx + px, dy + py, patch, patch, if (k % 2 == 0) RUST else DIRT, 170)
        }
    }

    /**
     * A road tile in its type's art. A boulevard gets half its median on the
     * side it shares with the other carriageway, except where a road crosses,
     * and one-way roads get an arrow every few tiles along straight runs.
     */
    private fun roadTile(surface: BakeSurface, base: Int, type: RoadType, i: Int, tx: Int, ty: Int, mask: Int, dx: Int, dy: Int, level: Int) {
        surface.blend(base + roadArt(type) + mask, dx, dy)
        // Where a ramp meets a highway, the edge line opens for it.
        if (type.limited) {
            val s = TILE shr level
            val a = s * 8 / 32
            val b = s * 24 / 32
            val e = max(1, s * 5 / 32)
            val colour = if (base / Atlas.PER_LOOK == Atlas.SNOW) RAMP_JOIN_SNOW else RAMP_JOIN
            fun ramp(nx: Int, ny: Int) = map.inside(nx, ny) && RoadType.of(map.roadAt(nx, ny))?.ramp == true
            if (ramp(tx, ty - 1)) surface.fill(dx + a, dy, b - a, e, colour, 255)
            if (ramp(tx, ty + 1)) surface.fill(dx + a, dy + s - e, b - a, e, colour, 255)
            if (ramp(tx - 1, ty)) surface.fill(dx, dy + a, e, b - a, colour, 255)
            if (ramp(tx + 1, ty)) surface.fill(dx + s - e, dy + a, e, b - a, colour, 255)
        }
        val heading = map.roadHeading[i].toInt()
        if (heading == 0) return
        if (type.width == 2) {
            // To the left of the way it runs, and the right.
            val left = (heading + 2) % 4 + 1
            val right = Heading.opposite(left)
            val lx = tx + Heading.DX[left]
            val ly = ty + Heading.DY[left]
            val paired = map.inside(lx, ly) && map.roadHeading[map.index(lx, ly)].toInt() == Heading.opposite(heading)
            // No median where a road crosses or where the boulevard ends, since traffic turns there.
            val crossed = road(tx + Heading.DX[right], ty + Heading.DY[right])
            val end = !road(tx + Heading.DX[heading], ty + Heading.DY[heading]) || !road(tx - Heading.DX[heading], ty - Heading.DY[heading])
            if (paired && !crossed && !end) surface.blend(base + Atlas.MEDIAN + left - 1, dx, dy)
        }
        val along = if (heading == Heading.NORTH.toInt() || heading == Heading.SOUTH.toInt()) ty else tx
        val straight = mask == 5 || mask == 10 || (type.width == 2 && (mask == 7 || mask == 13 || mask == 11 || mask == 14))
        if (level < 2 && straight && along % ARROW_EVERY == 0) surface.blend(base + Atlas.ARROW + heading - 1, dx, dy)
    }

    private fun roadArt(road: RoadType): Int = when (road) {
        RoadType.DIRT -> Atlas.ROAD_DIRT
        RoadType.GRAVEL -> Atlas.ROAD_GRAVEL
        RoadType.LANE -> Atlas.ROAD_LANE
        RoadType.STREET, RoadType.ONE_WAY_STREET -> Atlas.ROAD_STREET
        RoadType.AVENUE, RoadType.ONE_WAY_AVENUE, RoadType.BOULEVARD -> Atlas.ROAD_AVENUE
        RoadType.HIGHWAY -> Atlas.ROAD_HIGHWAY
        RoadType.RAMP -> Atlas.ROAD_RAMP
    }

    /**
     * An earth embankment: a grassy ridge along the tile, joined to the next
     * stretch on each side it carries on to, with a pale path along its crest.
     */
    private fun embankment(surface: BakeSurface, tx: Int, ty: Int, dx: Int, dy: Int, s: Int, snow: Boolean) {
        fun bank(x: Int, y: Int) = map.inside(x, y) && map.bank[map.index(x, y)].toInt() != 0
        val lo = s * 7 / 32
        val hi = s * 25 / 32
        val body = if (snow) BANK_SNOW else BANK_GRASS
        val crest = if (snow) BANK_CREST_SNOW else BANK_CREST
        surface.fill(dx + lo, dy + lo, hi - lo, hi - lo, body, 255)
        if (bank(tx, ty - 1)) surface.fill(dx + lo, dy, hi - lo, lo, body, 255)
        if (bank(tx, ty + 1)) surface.fill(dx + lo, dy + hi, hi - lo, s - hi, body, 255)
        if (bank(tx - 1, ty)) surface.fill(dx, dy + lo, lo, hi - lo, body, 255)
        if (bank(tx + 1, ty)) surface.fill(dx + hi, dy + lo, s - hi, hi - lo, body, 255)
        val c0 = s * 15 / 32
        val w = maxOf(1, s * 2 / 32)
        val northSouth = bank(tx, ty - 1) || bank(tx, ty + 1)
        val eastWest = bank(tx - 1, ty) || bank(tx + 1, ty)
        if (northSouth || !eastWest) surface.fill(dx + c0, dy + (if (bank(tx, ty - 1)) 0 else lo), w, (if (bank(tx, ty + 1)) s else hi) - (if (bank(tx, ty - 1)) 0 else lo), crest, 200)
        if (eastWest) surface.fill(dx + (if (bank(tx - 1, ty)) 0 else lo), dy + c0, (if (bank(tx + 1, ty)) s else hi) - (if (bank(tx - 1, ty)) 0 else lo), w, crest, 200)
    }

    /** Which neighbours are track: north 1, east 2, south 4, west 8. */
    private fun railMask(x: Int, y: Int): Int {
        fun track(tx: Int, ty: Int) = map.inside(tx, ty) && map.rail[map.index(tx, ty)] != Rail.NONE
        var m = 0
        if (track(x, y - 1) || opensTo(x, y - 1, Heading.SOUTH.toInt(), rail = true)) m = m or 1
        if (track(x + 1, y) || opensTo(x + 1, y, Heading.WEST.toInt(), rail = true)) m = m or 2
        if (track(x, y + 1) || opensTo(x, y + 1, Heading.NORTH.toInt(), rail = true)) m = m or 4
        if (track(x - 1, y) || opensTo(x - 1, y, Heading.EAST.toInt(), rail = true)) m = m or 8
        return m
    }

    /** Whether tile [x], [y] is a tunnel's portal opening toward [h], for track if [rail], else road: what's in front of it joins it. */
    private fun opensTo(x: Int, y: Int, h: Int, rail: Boolean): Boolean {
        if (!map.inside(x, y)) return false
        val i = map.index(x, y)
        return map.portal[i].toInt() == h && (if (rail) map.lowRail[i].toInt() != 0 else map.lowRoad[i].toInt() != 0)
    }

    /** A bus and tram lane: a red band along each curb, the way the road runs, left off at crossings. */
    private fun lanes(surface: BakeSurface, tx: Int, ty: Int, dx: Int, dy: Int, s: Int) {
        val mask = roadMask(tx, ty)
        val across = mask and 10 != 0 && mask and 5 == 0
        val down = mask and 5 != 0 && mask and 10 == 0
        if (!across && !down) return
        val a = s * 22 / 100
        val b = s * 66 / 100
        val w = maxOf(1, s * 16 / 100)
        if (across) {
            surface.fill(dx, dy + a, s, w, LANE, LANE_ALPHA)
            surface.fill(dx, dy + b, s, w, LANE, LANE_ALPHA)
        } else {
            surface.fill(dx + a, dy, w, s, LANE, LANE_ALPHA)
            surface.fill(dx + b, dy, w, s, LANE, LANE_ALPHA)
        }
    }

    /** A cycle lane: a green strip right at each curb, the way the road runs, left off at crossings. */
    private fun cycleLanes(surface: BakeSurface, tx: Int, ty: Int, dx: Int, dy: Int, s: Int) {
        val mask = roadMask(tx, ty)
        val across = mask and 10 != 0 && mask and 5 == 0
        val down = mask and 5 != 0 && mask and 10 == 0
        if (!across && !down) return
        val w = maxOf(1, s * 9 / 100)
        val a = s * 8 / 100
        val b = s - a - w
        if (across) {
            surface.fill(dx, dy + a, s, w, CYCLE, CYCLE_ALPHA)
            surface.fill(dx, dy + b, s, w, CYCLE, CYCLE_ALPHA)
        } else {
            surface.fill(dx + a, dy, w, s, CYCLE, CYCLE_ALPHA)
            surface.fill(dx + b, dy, w, s, CYCLE, CYCLE_ALPHA)
        }
    }

    /** Tram track set in the street, and the stops at its curb. */
    private fun transitOn(surface: BakeSurface, base: Int, i: Int, tx: Int, ty: Int, dx: Int, dy: Int) {
        if (map.tram[i].toInt() != 0) surface.blend(base + Atlas.TRAMWAY + tramMask(tx, ty), dx, dy)
        if (map.wire[i].toInt() != 0) surface.blend(base + Atlas.TROLLEY_WIRE + layerMask(map.wire, tx, ty), dx, dy)
        val stops = map.stop[i].toInt()
        if (stops and Stop.TRAM != 0) surface.blend(base + Atlas.TRAM_STOP, dx, dy)
        else if (stops and Stop.BUS != 0) surface.blend(base + Atlas.BUS_STOP, dx, dy)
    }

    /** Which neighbours have something in [layer]: north 1, east 2, south 4, west 8. */
    private fun layerMask(layer: ByteArray, x: Int, y: Int): Int {
        fun on(tx: Int, ty: Int) = map.inside(tx, ty) && layer[map.index(tx, ty)].toInt() != 0
        var m = 0
        if (on(x, y - 1)) m = m or 1
        if (on(x + 1, y)) m = m or 2
        if (on(x, y + 1)) m = m or 4
        if (on(x - 1, y)) m = m or 8
        return m
    }

    /** Which neighbours have tram track: north 1, east 2, south 4, west 8. */
    private fun tramMask(x: Int, y: Int): Int {
        fun tram(tx: Int, ty: Int) = map.inside(tx, ty) && map.tram[map.index(tx, ty)].toInt() != 0
        var m = 0
        if (tram(x, y - 1)) m = m or 1
        if (tram(x + 1, y)) m = m or 2
        if (tram(x, y + 1)) m = m or 4
        if (tram(x - 1, y)) m = m or 8
        return m
    }

    /** Which neighbours are road: north 1, east 2, south 4, west 8. */
    private fun roadMask(x: Int, y: Int): Int {
        // A highway's drawn joined only to more highway: ramps meet its edge and roads cross over it on decks.
        val limited = map.inside(x, y) && RoadType.of(map.roadAt(x, y))?.limited == true
        fun joins(nx: Int, ny: Int) = road(nx, ny) && (!limited || RoadType.of(map.roadAt(nx, ny))?.limited == true)
        var m = 0
        if (joins(x, y - 1) || opensTo(x, y - 1, Heading.SOUTH.toInt(), rail = false)) m = m or 1
        if (joins(x + 1, y) || opensTo(x + 1, y, Heading.WEST.toInt(), rail = false)) m = m or 2
        if (joins(x, y + 1) || opensTo(x, y + 1, Heading.NORTH.toInt(), rail = false)) m = m or 4
        if (joins(x - 1, y) || opensTo(x - 1, y, Heading.EAST.toInt(), rail = false)) m = m or 8
        return m
    }

    private fun road(x: Int, y: Int) = map.inside(x, y) && map.roadAt(x, y) != Road.NONE

    /**
     * A zone is a wash of its colour dotted with it, so it reads as zoned on any
     * ground, with a line along the sides where the zone ends. Low density has
     * sparse dots and rural sparser still, high density big ones and towers bigger still.
     */
    private fun zoneTint(surface: BakeSurface, zone: Byte, density: Byte, tx: Int, ty: Int, dx: Int, dy: Int, s: Int, level: Int) {
        val colour = ZONE_COLOURS[zone.toInt()]
        surface.fill(dx, dy, s, s, ZONE_WASHES[zone.toInt()], ZONE_WASH)
        val spacing = when (density) {
            Density.RURAL -> ZONE_DOTS * 3
            Density.LOW -> ZONE_DOTS * 2
            else -> ZONE_DOTS
        } shr level
        val dot = max(1, (if (density == Density.TOWER) 6 else if (density == Density.HIGH) 4 else 2) shr level)
        if (spacing >= 4) {
            for (row in 0 until s / spacing) for (col in 0 until s / spacing) {
                val shift = if (row % 2 == 0) 0 else spacing / 2
                surface.fill(dx + col * spacing + shift + 1, dy + row * spacing + 1, dot, dot, colour, ZONE_DOT)
            }
        }
        val line = max(1, 2 shr level)
        if (!sameZone(tx, ty - 1, zone)) surface.fill(dx, dy, s, line, colour, ZONE_LINE)
        if (!sameZone(tx + 1, ty, zone)) surface.fill(dx + s - line, dy, line, s, colour, ZONE_LINE)
        if (!sameZone(tx, ty + 1, zone)) surface.fill(dx, dy + s - line, s, line, colour, ZONE_LINE)
        if (!sameZone(tx - 1, ty, zone)) surface.fill(dx, dy, line, s, colour, ZONE_LINE)
    }

    private fun sameZone(x: Int, y: Int, zone: Byte) = map.inside(x, y) && map.zoneAt(x, y) == zone

    /** A tree tile among others is a bit of woods, and one on its own is a single tree. */
    private fun treeSprite(tx: Int, ty: Int): Int {
        var around = 0
        if (trees(tx, ty - 1)) around++
        if (trees(tx + 1, ty)) around++
        if (trees(tx, ty + 1)) around++
        if (trees(tx - 1, ty)) around++
        val h = tileHash(tx, ty)
        return if (around >= 2) Atlas.FOREST + h % Atlas.FOREST_COUNT else Atlas.TREE + h % Atlas.TREE_COUNT
    }

    private fun trees(x: Int, y: Int) = map.inside(x, y) && map.terrainAt(x, y) == Terrain.TREES

    /**
     * The shadows of sprite [id]'s casters, with its first tile's top left at
     * [dx], [dy]. A tree's trunk is a thick line and its crown an oval stretched
     * away from the sun; a building's is its footprint swept along the shadow.
     */
    private fun shadows(surface: BakeSurface, level: Int, id: Int, dx: Int, dy: Int, sun: Sun, thin: Boolean) {
        val scale = 1f / (1 shl level)
        val c = Atlas.casters
        val angle = atan2(sun.shadowY, sun.shadowX)
        val ux = cos(angle)
        val uy = sin(angle)
        // A round crown's shadow lengthens as the sun gets lower.
        val stretch = sqrt(1f + sun.length * sun.length)
        val trunk = max(0.5f, 1.5f * scale)
        for (k in 0 until Atlas.casterCount[id]) {
            val i = (Atlas.casterStart[id] + k) * 6
            if (c[i] == Atlas.BOX) {
                val left = dx + c[i + 1] * scale
                val top = dy + c[i + 2] * scale
                val right = dx + c[i + 3] * scale
                val bottom = dy + c[i + 4] * scale
                val height = c[i + 5] * scale
                val ox = sun.shadowX * height
                val oy = sun.shadowY * height
                box[0] = left; box[1] = top; box[2] = right; box[3] = top
                box[4] = right; box[5] = bottom; box[6] = left; box[7] = bottom
                for (p in 0 until 4) {
                    box[8 + p * 2] = box[p * 2] + ox
                    box[9 + p * 2] = box[p * 2 + 1] + oy
                }
                surface.shadowPolygon(hull(box))
                continue
            }
            val fx = dx + c[i + 1] * scale
            val fy = dy + c[i + 2] * scale
            val height = c[i + 3] * scale
            val radius = c[i + 4] * scale
            val sx = fx + sun.shadowX * height
            val sy = fy + sun.shadowY * height
            surface.shadowLine(fx, fy, sx, sy, trunk)
            // Bare branches let most of the light through, leaving a thin streak.
            surface.shadowOval(sx, sy, ux, uy, radius * stretch, radius * if (thin) 0.4f else 0.85f)
        }
    }

    private val box = FloatArray(16)

    /** The convex hull of eight points given as x, y pairs, as x, y pairs going round. */
    private fun hull(p: FloatArray): FloatArray {
        val idx = (0 until 8).sortedWith(compareBy({ p[it * 2] }, { p[it * 2 + 1] }))
        fun cross(o: Int, a: Int, b: Int) =
            (p[a * 2] - p[o * 2]) * (p[b * 2 + 1] - p[o * 2 + 1]) - (p[a * 2 + 1] - p[o * 2 + 1]) * (p[b * 2] - p[o * 2])
        val out = IntArray(16)
        var n = 0
        for (i in idx) {
            while (n >= 2 && cross(out[n - 2], out[n - 1], i) <= 0f) n--
            out[n++] = i
        }
        val lower = n + 1
        for (i in idx.reversed().drop(1)) {
            while (n >= lower && cross(out[n - 2], out[n - 1], i) <= 0f) n--
            out[n++] = i
        }
        n--
        return FloatArray(n * 2) { k -> p[out[k / 2] * 2 + k % 2] }
    }

    /** Marks a bitmap as in use. True if it's there and up to date. */
    private fun touch(k: Long, cx: Int, cy: Int): Boolean {
        val e = cache[k] ?: return false
        e.used = frame
        return fresh(e, cx, cy)
    }

    private fun fresh(e: Entry?, cx: Int, cy: Int) = e != null && e.version == versions[cy * chunksX + cx] && (!e.lit || e.staffCount == staffCount)

    private fun want(k: Long, cx: Int, cy: Int, level: Int, look: Int, step: Int, sun: Sun, lights: Int, month: Int) {
        if (k in baking || !queued.add(k)) return
        val version = versions[cy * chunksX + cx]
        val request = Request(k, cx, cy, level, look, if (step >= 0) sun else null, version, lights)
        request.staff = staff
        request.staffCount = staffCount
        // Only the lights have changed: take the map from these lights baked for other staffing, the last lights, or the day.
        if (lights >= 0) {
            val from = cache[k]?.takeIf { it.version == version }
                ?: cache[key(cx, cy, level, specOf(look, step, lastLights, month))]?.takeIf { it.version == version }
                ?: cache[key(cx, cy, level, specOf(look, step, -1, month))]?.takeIf { it.version == version }
            request.reuse = from?.baked
        }
        queue += request
    }

    /** Every chunk in the range that's on the map, nearest to [midX], [midY] first. */
    private inline fun forEachOutward(x0: Int, y0: Int, x1: Int, y1: Int, midX: Int, midY: Int, action: (Int, Int) -> Unit) {
        val left = max(0, x0)
        val top = max(0, y0)
        val right = min(chunksX - 1, x1)
        val bottom = min(chunksY - 1, y1)
        if (left > right || top > bottom) return
        val reach = max(max(abs(midX - left), abs(right - midX)), max(abs(midY - top), abs(bottom - midY)))
        for (ring in 0..reach) {
            for (cy in midY - ring..midY + ring) {
                if (cy < top || cy > bottom) continue
                val edge = cy == midY - ring || cy == midY + ring
                var cx = midX - ring
                while (cx <= midX + ring) {
                    if (cx in left..right) action(cx, cy)
                    cx += if (edge || ring == 0) 1 else 2 * ring
                }
            }
        }
    }

    private fun key(cx: Int, cy: Int, level: Int, spec: Int): Long = keyOf(cx, cy, level, spec)

    companion object {
        private val NO_STAFF = ByteArray(0)

        /**
         * What a chunk's baked for, in one number: look in bits 0-2, lights + 1
         * in bits 3-9 (at most 120), shadow step + 1 in bits 10-17 (steps run
         * to 127) and, with shadows, the month + 1 in bits 18-21, since the
         * sun's path changes with it. Without shadows the month makes no odds.
         */
        internal fun specOf(look: Int, step: Int, lights: Int, month: Int): Int =
            look or ((lights + 1) shl 3) or ((step + 1) shl 10) or (if (step >= 0) (month + 1) shl 18 else 0)

        private const val SPEC_MASK = (1L shl 22) - 1
        private const val LIGHTS_BITS = 0x7F shl 3

        /** A chunk's place in the cache: x in bits 40-55, y in 24-39, level in 22-23 and the [specOf] under them. */
        internal fun keyOf(cx: Int, cy: Int, level: Int, spec: Int): Long =
            (cx.toLong() shl 40) or (cy.toLong() shl 24) or (level.toLong() shl 22) or spec.toLong()

        /** Real seconds a new look, sun or lights takes to fade in. */
        const val FADE_SECONDS = 1.5

        /** The longest bitmaps are held back for the rest of a change, in real seconds. */
        private const val HOLD_MOST = 0.6

        /** How far a street lamp's pool sits from the middle of its road tile towards the lots, in tiles. */
        private const val LAMP_LEAN = 0.18f

        /** Residential, commercial and industrial, as RGB: the edge and dots, and the pale wash over the ground. */
        private const val LANE = 0xB8443A
        private const val LANE_ALPHA = 190
        private const val CYCLE = 0x3F9A4A
        private const val CYCLE_ALPHA = 210
        val ZONE_COLOURS = intArrayOf(0, 0x4CC23A, 0x3C78D7, 0xDCAA28, 0xA6703C, 0x9B5CC8, 0x1FA89A)
        private val ZONE_WASHES = intArrayOf(0, 0xDDF7B8, 0xC4DAFF, 0xFFE9A6, 0xEBD7B4, 0xE6D4F2, 0xC2EEE8)
        private const val ZONE_WASH = 95
        private const val ZONE_LINE = 230
        private const val ZONE_DOT = 255

        /** Dots every this many pixels at 32 px a tile, fewer as the tiles get smaller, none when they'd run together. */
        private const val ZONE_DOTS = 8

        /** Grime: soot over land, murk over water, and dirt showing through, by grime level. */
        private const val SOOT = 0x3F3830

        /** Paths and back lanes: worn dirt, gravel, then paving; a path's a little fainter than a lane. */
        /** Back lanes in [CityMap.pathway], along a tile's north, east, south and west edges. */
        private const val LANE_N = 0x10
        private const val LANE_E = 0x20
        private const val LANE_S = 0x40
        private const val LANE_W = 0x80

        /** A shop's or works' way to the road, as wide as a lane. */
        private const val WIDE_WAY = 0x400

        /** The widest building, in tiles. */
        private val WIDEST = com.rm.infill.sim.BuildingType.entries.maxOf { it.width }

        // Bridge parts, in the order the atlas has them, each north to south then east to west.
        private const val DECK_WOOD = 0
        private const val DECK_STONE = 1
        private const val DECK_STEEL = 2
        private const val SIDES_WOOD = 0
        private const val SIDES_STONE = 1
        private const val SIDES_TRUSS = 2
        private const val SIDES_GIRDER = 3
        private const val SIDES_CABLE = 4
        private const val PIER_TOWER = 0
        private const val PIER_PYLON = 1
        private const val PIER_PIVOT = 2
        private const val PIER_LIFT = 3

        /** The deepest building, in tiles. */
        private val TALLEST = com.rm.infill.sim.BuildingType.entries.maxOf { it.height }

        /** The asphalt where a ramp joins a highway, summer and snow. */
        private const val RAMP_JOIN = 0x67645F
        private const val RAMP_JOIN_SNOW = 0xB4B6B8

        /** How far in from a road tile's edge each kind of road starts, in 32nds, as tools/gen_tiles.py draws them: a street's sidewalk, a country road, a lane. */
        private const val STREET_EDGE = 4
        private const val ROAD_EDGE = 7
        private const val LANE_EDGE = 9

        private val PATH_COLOURS = intArrayOf(0xC4A672, 0xD2C8AE, 0xDAD6CC)
        private const val PATH_ALPHA = 230
        private const val BACK_LANE_ALPHA = 235
        private val SOOT_ALPHA = intArrayOf(0, 45, 85, 130)
        private const val MURK = 0x5C5A3C

        /** New land from filled-in water, raw at first. */
        private const val FILL = 0xB4A27A
        private const val FILL_ALPHA = 220

        /** Embankments: grass, and the path along the top. */
        private const val BANK_GRASS = 0x4E7A34
        private const val BANK_CREST = 0xB8A57A
        private const val BANK_SNOW = 0xDCE4EA
        private const val BANK_CREST_SNOW = 0xB9C3CB

        /** Sewage in the water: a brown-green scum, thicker the fouler it is. */
        private const val SEWAGE = 0x5E5A2A
        private val SEWAGE_ALPHA = intArrayOf(0, 55, 95, 135)
        private val MURK_ALPHA = intArrayOf(0, 45, 85, 125)
        private const val DIRT = 0x6E5E48
        private const val RUST = 0x8A4A2A

        /** How many rows below a chunk have sprites tall enough to reach into it. */
        val SPRITE_ROWS get() = BuildingSprites.rows

        /** One-way roads get an arrow every this many tiles. */
        private const val ARROW_EVERY = 3

        private val NO_PLUMES = IntArray(0)
        val NO_RECTS = IntArray(0)

        /** How far the shore art reaches into a water tile at the closest level, 5 pixels, and a pixel more. */
        private const val SHORE_IN = 6

        /** The fewest pixel rows of a tile worth giving life to. */
        private const val LIFE_LEAST = 4

        /** Bakes of a chunk dropped in a row, as the map changed under them, before one's kept anyway. */
        private const val MOST_DROPS = 3

        const val CHUNK = 16

        /** Cover is kept in quarters across a tile, in 32nds of a tile down it; a pixel this solid hides what's behind. */
        const val QUARTERS = 4
        const val FULL = 32
        const val SHADE_CELLS = 8
        private const val OPAQUE = 128
        const val TILE = 32
        const val LEVELS = 3

        /** The tile size on screen, in pixels, at which each level takes over. */
        private val THRESHOLDS = floatArrayOf(24f, 12f, 0f)

        /** The atlas level for a zoom of [tilePx], never sharper than [sharpest]. */
        fun levelFor(tilePx: Float, sharpest: Int): Int = THRESHOLDS.indexOfFirst { tilePx >= it }.coerceAtLeast(sharpest)

        /**
         * The nearest zoom, in log terms, at which a level's art is drawn at a
         * whole number of screen pixels to its pixel, between [least] and
         * [most]; [tilePx] itself if there's none within [CRISP_NEAR] of it,
         * so a pinch isn't undone. Under the coarsest
         * level's own size it's drawn smaller and filtered anyway, so it stays.
         */
        fun crispZoom(tilePx: Float, sharpest: Int, least: Float, most: Float): Float {
            if (tilePx < (TILE shr (LEVELS - 1)) * CRISP_BELOW) return tilePx
            var best = tilePx
            var bestOff = ln(CRISP_NEAR)
            for (level in sharpest until LEVELS) {
                val art = TILE shr level
                var n = 1
                while (art * n <= most) {
                    val c = (art * n).toFloat()
                    if (c >= least && levelFor(c, sharpest) == level) {
                        val off = abs(ln(c / tilePx))
                        if (off <= bestOff) {
                            bestOff = off
                            best = c
                        }
                    }
                    n++
                }
            }
            return best
        }

        /** A pinch is eased to a crisp zoom only this close to it, as a ratio. */
        private const val CRISP_NEAR = 1.12f

        /** Below this share of the coarsest art's size a pinch isn't eased to a crisp zoom. */
        private const val CRISP_BELOW = 0.75f

        /** Start baking the sharper level at this share of the way to its threshold. */
        private const val NEAR_SHARPER = 0.75f
        private const val RING = 1
        private const val SHADOW_MARGIN = 3
        const val SHADOW_ALPHA = 0.32f

        /** The same scatter of numbers for a tile every time, for picking variants. */
        fun tileHash(x: Int, y: Int): Int {
            var h = x * 73856093 xor y * 19349663
            h = (h xor (h ushr 13)) * 1274126177
            return (h xor (h ushr 16)) and 0x7fffffff
        }
    }
}
