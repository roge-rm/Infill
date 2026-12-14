package com.rm.infill.map

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer

import com.rm.infill.sim.Concern
import com.rm.infill.res.Res
import com.rm.infill.res.district_mood_map
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.rm.infill.platform.platform
import com.rm.infill.sim.Specs
import com.rm.infill.sim.Balance
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.ln
import kotlin.math.log2
import com.rm.infill.sim.Precipitation
import kotlinx.coroutines.delay
import com.rm.infill.sound.TownSound
import com.rm.infill.audio.AudioEngine
import com.rm.infill.sim.BuildingType
import com.rm.infill.sim.Zone
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.rm.infill.GameState
import com.rm.infill.ui.Preview
import com.rm.infill.ui.theme.Infill
import kotlinx.coroutines.withContext
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.time.TimeSource

/** What the map does with a finger or the mouse, besides moving the view. Tiles are given as x, y. */
class MapGestures(
    /** A tool that works by dragging is picked, so one finger uses it and two move the view. */
    val toolActive: Boolean,
    val onToolDown: (Int, Int) -> Unit,
    val onToolMove: (Int, Int) -> Unit,
    val onToolUp: () -> Unit,
    val onToolCancel: () -> Unit,
    val onTap: (Int, Int) -> Unit,
)

/**
 * The map. [look] is the season, [sunStep] and [sun] where the sun is, and
 * [tint] the light of the hour, multiplied over everything with the weather's
 * grey. Lit windows are drawn over that, as strong as [dark] (from [Sky.dark]).
 * [preview] is drawn over it while a tool is being dragged, and stays a moment
 * after until what it built is baked.
 */
@Composable
fun MapView(
    game: GameState,
    atlas: TileAtlas?,
    camera: Camera,
    look: Int,
    sunStep: Int,
    sun: Sun,
    tint: Color,
    /** 0 by day to 1 at night, for the lights. */
    dark: Float = 0f,
    weather: WeatherLook,
    running: Boolean,
    /** How fast the game's going, 1 at normal speed; what travels across the map goes at [visualPace] of it. */
    pace: Float = 1f,
    graphics: Graphics,
    gestures: MapGestures,
    preview: Preview?,
    costText: String,
    overlay: Overlay,
    underground: Boolean = false,
    /** What the tool would put down at a tile, shown under the mouse or the keyboard's cursor before a drag. */
    placeAt: ((Int, Int) -> Preview?)? = null,
    /** The map tile being inspected, for the views that follow one road; -1 if none. */
    focus: Int = -1,
    /** Districts to draw over the map, by id and name, while they're being painted. */
    districts: List<Pair<Int, String>> = emptyList(),
    /** Transit lines to draw over the map, by id and the tiles each runs over; 0 for one being planned. */
    lines: List<Pair<Int, IntArray>> = emptyList(),
    /** The hour of the game's day, for the town's sound. */
    hour: Float = 12f,
    /** The month the sun is worked out for, as [Sky.sun] takes it. */
    sunMonth: Int = 0,
    /** Going fast enough that the shadows are held ([Graphics.FAST_SHADOWS]). */
    fast: Boolean = false,
    /** The keyboard's cursor, if keys are being used to play. */
    cursor: Pair<Int, Int>? = null,
    /** Kept up to date with the map as drawn, for a picture of the town. */
    photo: MapPhoto? = null,
    modifier: Modifier = Modifier,
) {
    val photoLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    photo?.layer = photoLayer
    val map = game.city.map
    val page = Infill.colors.page
    val cursorColour = Infill.colors.accent
    val renderer = remember(map, atlas, graphics) { atlas?.let { MapRenderer(map, it, graphics) } }
    val measurer = rememberTextMeasurer()
    var redraw by remember { mutableIntStateOf(0) }
    var hoverX by remember { mutableIntStateOf(-1) }
    var hoverY by remember { mutableIntStateOf(-1) }
    // Where the mouse is over the map, x then y, or -1 when it isn't, for the tile under it as the view moves.
    val mouseAt = remember { floatArrayOf(-1f, -1f) }
    // The building or whatever the tool puts down, its whole footprint, under the mouse or else the keyboard's cursor.
    val pointX = if (hoverX >= 0) hoverX else cursor?.first ?: -1
    val pointY = if (hoverX >= 0) hoverY else cursor?.second ?: -1
    val pointed = remember(pointX, pointY, placeAt, gestures.toolActive, preview) {
        if (preview == null && gestures.toolActive && pointX >= 0) placeAt?.invoke(pointX, pointY) else null
    }
    val g by rememberUpdatedState(gestures)
    val sharpestNow by rememberUpdatedState(graphics.sharpest)
    // Made away from the screen's thread, so loading a town doesn't wait on them; no clouds until then.
    val clouds by produceState<CloudTextures?>(null) { value = withContext(Dispatchers.Default) { CloudTextures.make() } }

    // Two clocks, in seconds: real time for what falls and flickers (rain, snow,
    // fires, smoke), which carries on while the game's paused, and travel time
    // at the visual pace for what travels (clouds, traffic, trains, ships and
    // planes), which stops. Doubles, so they stay exact however long the game
    // runs; each view takes its place in its own cycle from them in Double.
    var realTime by remember { mutableDoubleStateOf(0.0) }
    var travelTime by remember { mutableDoubleStateOf(0.0) }
    val services = remember(game.city) { ServiceTrips() }
    val movers = remember(game.city) { TripMovers() }
    // The trams and buses, trains and ships, each kept on from frame to frame.
    val transitFleet = remember(game.city) { TransitFleet() }
    val trainFleet = remember(game.city) { TrainFleet() }
    val shipFleet = remember(game.city) { ShipFleet() }
    val ferryFleet = remember(game.city) { FerryFleet() }
    // How far the looping traffic shows, 0 to 1, fading against the trips, and the real clock it was last eased at.
    val loopFade = remember(game.city) { FloatArray(1) { -1f } }
    val loopFadeAt = remember(game.city) { DoubleArray(1) { Double.NaN } }
    val moving = remember(renderer) { renderer?.let { MovingLayer(map, it) } }
    // The weather as drawn, easing towards the day's; smoke starting and stopping; and what the map is still fading or settling.
    val weatherEase = remember(game.city) { WeatherEase() }
    val plumeRamps = remember(game.city) { PlumeRamps() }
    var settling by remember { mutableStateOf(false) }
    val fadeLayer = remember { FadeLayer() }
    val overlayLayer = remember { FadeLayer() }
    val linger = remember { Linger() }
    val levelFade = remember(renderer) { LevelFade() }
    val life = remember(renderer) { if (graphics.life) MapLife() else null }
    // Whether the last frame drew the water and leaves moving, so the map keeps redrawing for them while the game runs.
    var lifeShown by remember { mutableStateOf(false) }
    val nightLights = remember(renderer) { renderer?.let { NightLights(it) } }
    // The month the renderer last took how staffed work is.
    val staffMonth = remember(renderer) { IntArray(1) { -1 } }
    val paceNow by rememberUpdatedState(visualPace(pace))
    val runningNow by rememberUpdatedState(running)
    // The crossings road traffic waits short of this frame, and room for the loopers.
    val stopped = remember { Tiles() }
    val looperRoom = remember { LooperRoom() }
    val fires = game.city.burningNow > 0
    // How hard each building with stacks is going, and where people sleep rough, looked over every couple of seconds while the town's free.
    var plumes by remember(game.city) { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    var rough by remember(game.city) { mutableStateOf(IntArray(0)) }
    LaunchedEffect(game.city, graphics.plumes) {
        while (true) {
            game.tryLocked {
                plumes = if (graphics.plumes > 0) plumesOf(game.city) else emptyMap()
                rough = roughSpots(game.city)
            }
            plumeRamps.update(plumes, realTime)
            delay(SURVEY_EVERY_MS)
        }
    }
    val traffic = graphics.vehicles > 0 && game.city.stats.population > 0
    // Kept on while their fleets still have some fading out after the last route's gone.
    val trains = graphics.trains > 0 && (game.city.trainRoutes.isNotEmpty() || trainFleet.runs.isNotEmpty())
    val ships = graphics.trains > 0 && (game.city.shipRoutes.isNotEmpty() || shipFleet.runs.isNotEmpty())
    val ferries = graphics.trains > 0 && (game.city.ferryRoutes.isNotEmpty() || ferryFleet.runs.isNotEmpty())
    val planes = graphics.trains > 0 && game.city.airTier > 0
    // Whether the last frame drew any smoke, so smoke off screen or too small to see doesn't keep the map redrawing.
    var plumesShown by remember { mutableStateOf(false) }
    // What travels moves only while the game runs; rain, snow, fires and smoke move while it's paused too.
    val travels = running && (traffic || trains || ships || ferries || planes || weather.moving && graphics.cloudShadows)
    val animate = travels || fires || plumesShown || settling || weather.moving && graphics.particles > 0f || running && lifeShown
    // Worked out through the town's traffic, which the sim changes as it goes: only when the town's free,
    // keeping the last lot meanwhile.
    val lastFocus = remember { arrayOfNulls<IntArray>(1) }
    val focusData = remember(overlay, focus, game.revision) {
        when {
            focus < 0 -> null
            overlay == Overlay.Trips -> game.tryLocked { game.city.tripsThrough(focus) } ?: lastFocus[0]
            overlay == Overlay.Reach -> game.tryLocked { game.city.travelTimes(focus) } ?: lastFocus[0]
            else -> null
        }.also { lastFocus[0] = it }
    }
    // Each district's name, mood and what its people mind most, for the Mood view; worked out under the town's lock.
    val concernNames = Concern.entries.map { stringResource(com.rm.infill.ui.concernName(it)).lowercase() }
    val moodTemplate = stringResource(Res.string.district_mood_map)
    val lastMoods = remember { arrayOfNulls<List<Triple<Int, String, Int>>>(1) }
    val moodLabels = remember(overlay, game.revision) {
        if (overlay != Overlay.Mood) emptyList()
        else (game.tryLocked {
            game.city.districts.mapNotNull { d ->
                val f = game.city.districtFigures(d.id)
                val worst = f.worst ?: return@mapNotNull null
                Triple(d.id, moodTemplate.replace("%1\$s", d.name).replace("%2\$d", f.mood.toString()).replace("%3\$s", concernNames[worst.ordinal]), f.mood)
            }
        } ?: lastMoods[0] ?: emptyList()).also { lastMoods[0] = it }
    }
    // The view over the map, built away from the screen's thread under the town's lock, again as the town changes; each new one fades in over the last.
    val overlayFade = remember(game.city) { OverlayFade() }
    LaunchedEffect(game.city, overlay, focusData) {
        if (overlay == Overlay.None) {
            overlayFade.show(null, overlay, realTime)
            return@LaunchedEffect
        }
        snapshotFlow { game.revision }.conflate().collect {
            val built = withContext(Dispatchers.Default) {
                game.locked {
                    overlayImage(overlay, map, { game.city.building(map.building[it])?.people }, { game.city.wearAt(it) }, { game.city.building(map.building[it])?.uncollected == true }, { i ->
                        game.city.building(map.building[i])?.takeIf { it.kind >= 0 || it.type.zone == Zone.FARMLAND || it.type.zone == Zone.COMMERCIAL && !it.type.office ||
                            it.type.root == BuildingType.COAL_PLANT || it.type.root == BuildingType.OIL_PLANT }?.local ?: -1
                    }, { game.city.junctionWait(it) }, focusData, { game.city.lineLoad(it) }, visitorAt = { i ->
                        val b = game.city.building(map.building[i])
                        when {
                            b == null -> -1
                            b.type.hotel -> if (b.room == 0) 0 else maxOf(30, b.served * 255 / b.room)
                            b.type == BuildingType.PARK || game.city.isHeritage(b) || (Specs.of(b.type)?.draw ?: 0.0) > 0 -> 255
                            b.type.station || b.type.port -> 200
                            else -> -1
                        }
                    }, leisureAt = { game.city.leisureAt(it) }, growthAt = { i ->
                        // Under the town's lock, as it looks at the buildings the sim may be changing.
                        // A lot built as far as it's let isn't held back, so it shows nothing.
                        if (map.zone[i] == Zone.NONE) -1
                        else game.tryLocked {
                            when (game.city.whyNotAt(i)) {
                                null -> 0
                                com.rm.infill.sim.AdviceKind.ZONE_MORE -> -1
                                else -> 255
                            }
                        } ?: -1
                    }, moodAt = { i ->
                        // Under the town's lock, as it looks at the buildings the sim may be changing.
                        if (map.building[i] == 0) -1 else game.tryLocked { game.city.moodAt(i) } ?: -1
                    }, heritageAt = { i ->
                        val b = game.city.building(map.building[i])
                        when {
                            b == null || b.type.zone == Zone.NONE -> -1
                            game.city.isHeritage(b) -> 255
                            b.type.heritage -> 60
                            else -> -1
                        }
                    }) {
                        game.city.tramRiders(it) + game.city.busRiders(it) + game.city.trolleyRiders(it) + game.city.subwayRiders(it)
                    }
                }
            }
            overlayFade.show(built, overlay, realTime)
            // At most one a while, so the sim gets the town between them and the fade settles.
            delay(OVERLAY_EVERY_MS)
        }
    }
    // Where the clouds have drifted to, in tiles: on a little each frame at the wind of the moment, so a change of wind doesn't jump them.
    var cloudDrift by remember { mutableStateOf(Offset.Zero) }
    val windNow by rememberUpdatedState(weather)
    // A change of cover fades in from the one before.
    val cloudTexture = clouds?.forCloud(weather.cloud)
    var cloudBefore by remember { mutableStateOf<ImageBitmap?>(null) }
    var cloudShown by remember { mutableStateOf(cloudTexture) }
    var cloudSince by remember { mutableDoubleStateOf(-CLOUD_FADE.toDouble()) }
    LaunchedEffect(cloudTexture) {
        if (cloudTexture === cloudShown) return@LaunchedEffect
        cloudBefore = cloudShown
        cloudShown = cloudTexture
        cloudSince = realTime
    }
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            // A frame counts for [MOST_FRAME] at most, so a stall doesn't jump what moves.
            val seconds = min((now - last) / 1e9f, MOST_FRAME)
            last = now
            realTime += seconds
            if (!runningNow) continue
            val step = seconds * paceNow
            travelTime += step
            val w = windNow
            val drift = (CLOUD_DRIFT + w.wind * CLOUD_WIND_DRIFT) * step
            cloudDrift += Offset(w.windX * drift, w.windY * drift)
        }
    }

    // A fling, an eased zoom or a glide moves the camera on each frame while there's one.
    LaunchedEffect(camera) {
        while (true) {
            snapshotFlow { camera.moving }.first { it }
            var last = withFrameNanos { it }
            while (camera.moving) {
                val now = withFrameNanos { it }
                camera.step(min((now - last) / 1e9f, MOST_FRAME))
                last = now
            }
        }
    }

    // The town's sound, from where the camera is, a few times a second. What
    // makes sound is looked over again when the town changes, at most every
    // couple of seconds; the trains are placed where they're drawn.
    val viewBox = remember { FloatArray(2) }
    val hourNow by rememberUpdatedState(hour)
    val dpPerPx = 1f / LocalDensity.current.density
    LaunchedEffect(game.city) {
        val city = game.city
        val sound = TownSound(city)
        val frame = TownSound.Frame()
        var surveyed = -1
        var lastSurvey = TimeSource.Monotonic.markNow()
        var last = TimeSource.Monotonic.markNow()
        val seeds = kotlin.random.Random(city.seed)
        try {
            while (true) {
                delay(SOUND_EVERY_MS)
                val dt = last.elapsedNow().inWholeMilliseconds / 1000f
                last = TimeSource.Monotonic.markNow()
                if (game.revision != surveyed && (surveyed < 0 || lastSurvey.elapsedNow().inWholeMilliseconds >= SURVEY_EVERY_MS)) {
                    surveyed = game.revision
                    lastSurvey = TimeSource.Monotonic.markNow()
                    // Over the whole town, so only when the sim's not working on it; it's tried again shortly.
                    if (game.tryLocked { sound.survey() } == null) surveyed = -2
                }
                val view = Size(viewBox[0], viewBox[1])
                if (view.width <= 0f) continue
                val topLeft = camera.screenToTile(Offset.Zero, view)
                val bottomRight = camera.screenToTile(Offset(view.width, view.height), view)
                val tileDp = camera.tilePx * dpPerPx
                val closeness = (ln(tileDp / FAR_TILE_DP) / ln(NEAR_TILE_DP / FAR_TILE_DP)).coerceIn(0f, 1f)
                val listener = TownSound.Listener(
                    camera.centreX, camera.centreY, (bottomRight.x - topLeft.x) / 2f, (bottomRight.y - topLeft.y) / 2f, closeness,
                )
                val kind = when {
                    city.year < Balance.STEAM_TRAINS_UNTIL -> 0f
                    city.year < ELECTRIC_TRAINS_FROM -> 1f
                    else -> 2f
                }
                val trains = trainSounds(trainFleet, map.width, graphics.trains, kind)
                sound.frame(listener, hourNow, dt, trains, frame)
                AudioEngine.scene(frame.count, frame.keys, frame.recipes, frame.flags, frame.params)
                for (shot in frame.shots) AudioEngine.event(shot.recipe, shot.params, shot.delay, seeds.nextInt())
            }
        } finally {
            AudioEngine.scene(0, IntArray(0), IntArray(0), IntArray(0), FloatArray(0))
        }
    }

    // Bakes what the last frame asked for, in its order. Where baking shares the
    // screen's thread it stops for a frame whenever it has used its share.
    LaunchedEffect(renderer) {
        val r = renderer ?: return@LaunchedEffect
        r.requests.collect {
            var started = TimeSource.Monotonic.markNow()
            while (true) {
                val request = r.nextRequest() ?: break
                val image = withContext(bakeDispatcher) { r.bake(request) }
                if (r.store(request, image)) redraw++
                val budget = bakeBudgetMs
                if (budget != null && started.elapsedNow().inWholeMilliseconds >= budget) {
                    withFrameNanos { }
                    started = TimeSource.Monotonic.markNow()
                }
            }
        }
    }

    Canvas(
        modifier.keepEdgeSwipesOff().then(
            if (photo == null) Modifier else Modifier.drawWithContent {
                photoLayer.record { this@drawWithContent.drawContent() }
                drawLayer(photoLayer)
            },
        ).pointerInput(camera) {
            fun view() = Size(size.width.toFloat(), size.height.toFloat())
            fun tileAt(p: Offset): Pair<Int, Int> {
                val t = camera.screenToTile(p, view())
                return floor(t.x).toInt().coerceIn(0, map.width - 1) to floor(t.y).toInt().coerceIn(0, map.height - 1)
            }
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull() ?: continue
                    when (event.type) {
                        PointerEventType.Scroll -> {
                            // In notches, however the platform counts them; a hard flick zooms a few steps, never the whole way.
                            val notches = (change.scrollDelta.y / platform.scrollPerNotch).coerceIn(-WHEEL_MOST, WHEEL_MOST)
                            if (notches != 0f) camera.zoomToward(WHEEL_STEP.pow(-notches), change.position, view())
                            change.consume()
                        }
                        PointerEventType.Move -> if (change.type == PointerType.Mouse && !change.pressed) {
                            val (x, y) = tileAt(change.position)
                            hoverX = x
                            hoverY = y
                            mouseAt[0] = change.position.x
                            mouseAt[1] = change.position.y
                        }
                        PointerEventType.Exit -> {
                            hoverX = -1
                            mouseAt[0] = -1f
                        }
                        PointerEventType.Press -> {
                            // A new touch or click stops a fling or a glide where it is, and does nothing else unless it moves on.
                            val stopping = camera.moving
                            camera.stop()
                            gesture(event, camera, ::view, ::tileAt, { g }, stopping) {
                                MapRenderer.crispZoom(it, sharpestNow, camera.minTilePx, camera.maxTilePx)
                            }
                        }
                        else -> {}
                    }
                }
            }
        },
    ) {
        redraw // Drawn again when a chunk the screen was waiting on has been baked.
        game.revision // and when the city changes.
        viewBox[0] = size.width
        viewBox[1] = size.height
        camera.view = size
        // The tile under the mouse, kept up as the view moves under it.
        if (hoverX >= 0 && mouseAt[0] >= 0f) {
            val t = camera.screenToTile(Offset(mouseAt[0], mouseAt[1]), size)
            val x = floor(t.x).toInt().coerceIn(0, map.width - 1)
            val y = floor(t.y).toInt().coerceIn(0, map.height - 1)
            if (x != hoverX) hoverX = x
            if (y != hoverY) hoverY = y
        }
        drawRect(page)
        if (renderer == null) return@Canvas
        // A tool let go: its preview stays until what it built is baked, so the map doesn't blink between them.
        if (preview != null) {
            linger.last = preview
            linger.preview = null
        } else if (linger.last != null) {
            linger.preview = linger.last?.takeIf { it.plan.ok }
            linger.last = null
            linger.since = realTime
            linger.took = false
        }
        val took = game.takeChanges({
            linger.editing = true
            linger.editSince = realTime
        }) { i -> renderer.changed(i % map.width, i / map.width) }
        if (took) linger.took = true
        // How staffed each work building is changes with the month; taken when the sim lets go of the town.
        if (game.city.monthNow != staffMonth[0]) {
            game.tryLocked {
                renderer.staffing(game.city.staffShareByLot())
                staffMonth[0] = game.city.monthNow
            }
        }
        val level = renderer.levelFor(camera.tilePx)
        // A change of level fades in over the old one once the new one is all baked.
        levelFade.update(level, renderer.settled, realTime)
        val levelT = levelFade.progress(realTime)
        val levelFrom = levelFade.from
        val chunk = MapRenderer.CHUNK
        val topLeft = camera.screenToTile(Offset.Zero, size)
        val bottomRight = camera.screenToTile(Offset(size.width, size.height), size)
        // Rows further down too, since sprites there reach up onto the screen.
        val cx0 = floor(topLeft.x / chunk).toInt()
        val cy0 = floor(topLeft.y / chunk).toInt()
        val cx1 = floor(bottomRight.x / chunk).toInt()
        val cy1 = floor((bottomRight.y + MapRenderer.SPRITE_ROWS) / chunk).toInt()
        // The player's own changes show as soon as they're baked, with no fade.
        renderer.quick = linger.preview != null || linger.editing
        renderer.fast = fast
        renderer.plan(level, cx0, cy0, cx1, cy1, look, sunStep, sun, camera.tilePx, lightsFor(dark, hour, game.city.monthNow), sunMonth, realTime)
        renderer.updateCover(level, look)
        if (linger.preview != null && (linger.took && renderer.settled || realTime - linger.since >= LINGER_MOST)) linger.preview = null
        if (linger.editing && (renderer.settled || realTime - linger.editSince >= LINGER_MOST)) linger.editing = false
        val easing = weatherEase.update(weather, realTime)
        val overlayFading = overlayFade.progress(realTime) < 1f
        val busy = renderer.busy || easing || overlayFading || linger.preview != null || linger.editing || levelT < 1f
        if (busy != settling) settling = busy
        // What moves on the roads and track goes on a layer of its own, so it can sit in the shadows and go behind buildings.
        val layer = moving ?: return@Canvas
        val behind: (Float, Float) -> Boolean = layer::mark
        if (!renderer.ready) return@Canvas
        // What moves records its lamps here at night, to draw them again over the tint.
        val night = if (dark > 0f) nightLights else null
        // The lights at night, dimmed by fog, rain and heavy cloud.
        val glow = dark * weatherEase.through
        // While a new look, sun or lights, or a change to the map, fades in over the old bitmaps.
        val fading = renderer.fading(level)
        // The chunks, or on High the roofs over what moves, or the lit windows over the dark.
        fun chunks(roofs: Boolean, lights: Boolean = false) {
            // Old and new lights or roofs crossfade in a layer of their own, so what only the old ones have fades out
            // too; lights laid over the dark as strong as the glow.
            val layered = (lights || roofs) && fading
            if (layered) fadeLayer.begin(this, if (lights) glow else 1f)
            for (cy in max(0, cy0)..min(cy1, (map.height - 1) / chunk)) {
                for (cx in max(0, cx0)..min(cx1, (map.width - 1) / chunk)) {
                    val baked = renderer.baked(cx, cy, level) ?: continue
                    val under = if (fading) renderer.before(cx, cy, level) else null
                    val fade = if (under != null) renderer.beforeFade else 1f
                    // Whole pixels from each edge, so neighbouring chunks meet without a seam.
                    val a = camera.tileToScreen((cx * chunk).toFloat(), (cy * chunk).toFloat(), size)
                    val b = camera.tileToScreen(((cx + 1) * chunk).toFloat(), ((cy + 1) * chunk).toFloat(), size)
                    val left = a.x.roundToInt()
                    val top = a.y.roundToInt()
                    val dst = IntOffset(left, top)
                    val dstSize = IntSize(b.x.roundToInt() - left, b.y.roundToInt() - top)
                    val now = when {
                        lights -> baked.lights
                        roofs -> baked.roofs
                        else -> baked.image
                    }
                    val old = when {
                        lights -> under?.lights
                        roofs -> under?.roofs
                        else -> under?.image
                    }
                    // The level before, under the map while this one fades in over it.
                    val lower = if (lights || roofs || levelT >= 1f || levelFrom < 0) null else renderer.baked(cx, cy, levelFrom)?.image
                    val m = if (lower != null && lower !== now) levelT else 1f
                    if (m < 1f) putChunk(lower, dst, dstSize, 1f)
                    when {
                        lights && !fading -> putChunk(now, dst, dstSize, glow)
                        // Lights alone changing leave the map and roofs the same bitmaps.
                        under == null || old === now -> putChunk(now, dst, dstSize, m)
                        layered -> {
                            putChunk(old, dst, dstSize, 1f - fade)
                            putChunk(now, dst, dstSize, fade, BlendMode.Plus)
                        }
                        else -> {
                            putChunk(old, dst, dstSize, m)
                            putChunk(now, dst, dstSize, fade * m)
                        }
                    }
                }
            }
            if (layered) fadeLayer.end(this)
        }
        chunks(roofs = false)
        // Water shimmering and leaves moving, over the closest level only.
        val lifeNow = life != null && level == 0 && levelT >= 1f
        val lifeDrawn = lifeNow && life.draw(this, renderer, camera, cx0, cy0, cx1, cy1, look, realTime)
        if (lifeDrawn != lifeShown) lifeShown = lifeDrawn
        drawNeighbours(game.city.neighbours, map, camera, atlas, look)
        drawFloods(map, camera)
        drawWorks(map, camera)
        // Road traffic waits for a train at a crossing, and for a bridge that's open for a ship.
        stopped.clear()
        if (ships) {
            shipFleet.update(game.city.shipRoutes, graphics.trains, travelTime, realTime)
            drawShips(shipFleet, map, camera, travelTime, graphics.smoke && game.city.year < Balance.STEAM_UNTIL, stopped, night)
        }
        layer.begin(this)
        if (trains) {
            trainFleet.update(game.city.trainRoutes, graphics.trains, travelTime, realTime)
            drawTrains(trainFleet, map, camera, graphics.smoke, stopped, steam = game.city.year < Balance.STEAM_TRAINS_UNTIL, behind = behind, night = night, time = travelTime)
        }
        if (ferries) {
            ferryFleet.update(game.city.ferryRoutes, graphics.trains, travelTime, realTime)
            drawFerries(ferryFleet, map, camera, night)
        }
        if (traffic) {
            drawSignals(map, camera, travelTime, behind, night)
            val sample = game.city.tripSample
            // Traffic and trams and buses wait for each other only where they're drawn.
            val shared = transitShown(camera)
            transitFleet.update(map, game.city.lineStatesById(), travelTime, realTime, if (shared) movers else null, stopped)
            movers.update(
                sample, map, travelTime, realTime, graphics.movers, stopped, if (shared) transitFleet else null, services, game.revision,
                hour, wet = weather.precipitation != Precipitation.None, running = running,
            )
            // No trips to follow, in a new town say, or graphics too low for them: traffic looping by last month's
            // volumes instead, fading out over a second as the trips fade in, and back.
            val loops = sample.size == 0 || graphics.movers == 0
            // Paused, the map isn't drawn again to fade them: straight there.
            if (loopFade[0] < 0f || !running) loopFade[0] = if (loops) 1f else 0f
            val since = if (loopFadeAt[0].isNaN()) 0f else (realTime - loopFadeAt[0]).toFloat().coerceIn(0f, FILL_FADE)
            loopFadeAt[0] = realTime
            loopFade[0] = if (loops) min(1f, loopFade[0] + since / FILL_FADE) else max(0f, loopFade[0] - since / FILL_FADE)
            if (loopFade[0] > 0f) {
                drawPeople(game.city, map, camera, game.city.year, travelTime, behind, loopFade[0])
                drawVehicles(map, camera, game.city.year, travelTime, graphics.vehicles, stopped, looperRoom, behind = behind, night = night, alpha = loopFade[0])
            }
            with(movers) { draw(map, camera, game.city.year, behind, night) }
            drawTransit(map, camera, transitFleet, behind, night)
            services.update(game.city.callouts, map, travelTime, game.city.year, movers, stopped)
            with(services) { draw(map, camera, game.city.year, realTime, behind, night) }
        }
        layer.end(this, camera, MapRenderer.SHADOW_ALPHA * sun.strength, roofs = renderer.exact)
        if (renderer.exact) chunks(roofs = true)
        if (planes) drawPlanes(game.city.airportsShown(), camera, travelTime, jets = game.city.year >= Balance.JET_YEAR)
        drawRough(rough, map.width, camera)
        val smoke = drawPlumes(renderer, map, camera, plumes, weather, realTime, graphics.plumes, plumeRamps)
        if (smoke != plumesShown) plumesShown = smoke
        if (fires) drawFires(map, camera, weather, realTime)
        val cloudFade = if (animate) ((realTime - cloudSince) / CLOUD_FADE).toFloat().coerceIn(0f, 1f) else 1f
        drawWeather(weather, camera, clouds, cloudDrift, realTime, sun.strength, graphics, cloudBefore, cloudFade, weatherEase)
        // Modulate rather than Multiply: the same for an opaque tint, and Android before 10 has only this one.
        val light = if (weatherEase.grey > 0f || weatherEase.smog > 0f) weatherTint(tint, weatherEase.grey, weatherEase.smog) else tint
        if (light != Color.White) drawRect(light, blendMode = BlendMode.Modulate)
        if (dark > 0f) chunks(roofs = false, lights = true)
        night?.draw(this, glow)
        if (underground) drawUnderground(map, camera, game.city.monthNow)
        drawOverlays(overlayFade, overlayLayer, map, camera, realTime)
        if (districts.isNotEmpty()) drawDistricts(districts, map, camera, measurer)
        else if (overlay == Overlay.Mood) drawDistrictMoods(moodLabels, map, camera, measurer)
        if (lines.isNotEmpty()) drawLines(lines, map, camera)
        if (preview != null) drawPreview(preview, map, camera, measurer, costText)
        else if (linger.preview != null) linger.preview?.let { drawPreview(it, map, camera, measurer, "") }
        else if (pointed != null) drawPreview(pointed, map, camera, measurer, "")
        else if (gestures.toolActive && hoverX >= 0) drawHover(hoverX, hoverY, camera)
        cursor?.let { (x, y) -> drawCursor(x, y, camera, cursorColour) }
    }
}

/**
 * One press through to the last finger or button coming up. With a tool picked,
 * one finger or the left button uses it and a second finger turns it into a
 * pan and pinch. Otherwise, and with the right or middle button, it moves the
 * view, and a press that doesn't move is a tap.
 */
private suspend fun AwaitPointerEventScope.gesture(
    first: PointerEvent,
    camera: Camera,
    view: () -> Size,
    tileAt: (Offset) -> Pair<Int, Int>,
    gestures: () -> MapGestures,
    /** The press stopped the view moving, so it's no tap and only uses a tool if it goes on to move. */
    stopping: Boolean,
    /** The nearest crisp zoom to a zoom, for easing to once a pinch ends. */
    crisp: (Float) -> Float,
) {
    val start = first.changes.first()
    // How far the view's been panned, for the speed it's let go at.
    val tracker = VelocityTracker()
    var panX = 0f
    var panY = 0f
    var pinched = false
    var zoomed = 1f
    var centre = start.position
    var lastTime = start.uptimeMillis
    tracker.addPosition(lastTime, Offset.Zero)
    val panButton = first.buttons.isSecondaryPressed || first.buttons.isTertiaryPressed
    var tool = gestures().toolActive && !panButton
    var moved = false
    // Whether the tool has been told of the press, at once or once a press that stopped the view moves.
    var down = tool && !stopping
    if (down) tileAt(start.position).let { (x, y) -> gestures().onToolDown(x, y) }
    start.consume()
    while (true) {
        val event = awaitPointerEvent()
        val pressed = event.changes.filter { it.pressed }
        lastTime = event.changes.maxOf { it.uptimeMillis }
        if (pressed.isEmpty()) break
        if (pressed.size >= 2 && tool) {
            if (down) gestures().onToolCancel()
            tool = false
            down = false
            moved = true
        }
        val lead = pressed.first()
        if ((lead.position - start.position).getDistance() > viewConfiguration.touchSlop) moved = true
        if (tool && !down && moved) {
            down = true
            tileAt(start.position).let { (x, y) -> gestures().onToolDown(x, y) }
        }
        if (tool) {
            if (down) tileAt(lead.position).let { (x, y) -> gestures().onToolMove(x, y) }
        } else {
            val pan = event.calculatePan()
            camera.panBy(pan.x, pan.y)
            panX += pan.x
            panY += pan.y
            tracker.addPosition(lastTime, Offset(panX, panY))
            val zoom = event.calculateZoom()
            val centroid = event.calculateCentroid()
            if (zoom != 1f && centroid.isSpecified) {
                camera.zoomBy(zoom, centroid, view())
                // A two-finger pan wobbles the zoom a little; past this it's a pinch.
                zoomed *= zoom
                if (zoomed > PINCH_LEAST || zoomed < 1f / PINCH_LEAST) pinched = true
                centre = centroid
            }
        }
        event.changes.forEach { it.consume() }
    }
    if (!tool && moved) {
        if (pinched) {
            camera.easeZoomTo(crisp(camera.tilePx), centre, view())
        } else {
            // Where it was let go too, so a drag held still before letting go doesn't fling.
            tracker.addPosition(lastTime, Offset(panX, panY))
            val v = tracker.calculateVelocity()
            camera.fling(v.x, v.y)
        }
    }
    if (tool) {
        if (down) gestures().onToolUp()
    } else if (!moved && !panButton && !stopping) {
        tileAt(start.position).let { (x, y) -> gestures().onTap(x, y) }
    }
}

/** A pinch zooming by less than this share either way, in all, is taken for a pan. */
private const val PINCH_LEAST = 1.02f

/** Each notch of the wheel zooms by this much. */
private const val WHEEL_STEP = 1.15f
private const val WHEEL_MOST = 3f

/** How often the town's sound is worked out, and how often what makes it is looked over again at most. */
private const val SOUND_EVERY_MS = 100L
private const val SURVEY_EVERY_MS = 2000L

/** Tile sizes, in dp, that count as far out and right in for the town's sound. */
private const val FAR_TILE_DP = 6f
private const val NEAR_TILE_DP = 64f

/** One chunk's bitmap, stretched to whole pixels at [dst]. */
private fun DrawScope.putChunk(image: ImageBitmap?, dst: IntOffset, dstSize: IntSize, alpha: Float, blend: BlendMode = BlendMode.SrcOver) {
    if (image == null || alpha <= 0f) return
    // Filtered when drawn smaller than baked, so the art doesn't lose whole rows of pixels; sharp otherwise.
    val filter = if (dstSize.width < image.width) FilterQuality.Low else FilterQuality.None
    drawImage(image, IntOffset.Zero, IntSize(image.width, image.height), dst, dstSize, alpha, blendMode = blend, filterQuality = filter)
}

/** The longest a tool's preview stays after it's let go, waiting on what it built, in real seconds. */
private const val LINGER_MOST = 1.5

/** Real seconds a data view takes to fade in or out, or into its next picture, and the least time between pictures. */
private const val OVERLAY_FADE = 0.4
private const val OVERLAY_EVERY_MS = 500L

/**
 * The atlas level shown, and the one before while it fades in over it. The
 * fade waits while the new level is still baking, up to [LEVEL_WAIT_MOST].
 */
internal class LevelFade {
    var shown = -1
        private set
    var from = -1
        private set
    private var since = 0.0
    private var switched = 0.0

    fun update(level: Int, ready: Boolean, now: Double) {
        if (shown < 0) {
            shown = level
        } else if (level != shown) {
            // Mid-fade, the one more on screen is the one faded from.
            if (from < 0 || progress(now) >= 0.5f) from = shown
            shown = level
            since = now
            switched = now
            if (from == shown) from = -1
        }
        if (from >= 0 && !ready && now - switched < LEVEL_WAIT_MOST) since = now
    }

    fun progress(now: Double): Float {
        if (from < 0) return 1f
        val t = ((now - since) / LEVEL_FADE).toFloat().coerceIn(0f, 1f)
        if (t >= 1f) from = -1
        return t
    }
}

/** Real seconds a change of level takes to fade in, and the longest it waits for the new one to bake. */
internal const val LEVEL_FADE = 0.2
internal const val LEVEL_WAIT_MOST = 1.0

/** A tool's preview kept on after it's let go, until what it built is baked; [took] once the changes have been taken since. */
private class Linger {
    var last: Preview? = null
    var preview: Preview? = null
    var since = 0.0
    var took = false

    // A change by the player taken since [editSince], still waiting to be baked.
    var editing = false
    var editSince = 0.0
}

/** The data view over the map and the one before it, which fades out as the new one fades in. */
private class OverlayFade {
    var shown by mutableStateOf<ImageBitmap?>(null)
        private set
    var shownKind = Overlay.None
        private set
    var before: ImageBitmap? = null
        private set
    var beforeKind = Overlay.None
        private set
    private var since by mutableDoubleStateOf(-OVERLAY_FADE)

    fun show(image: ImageBitmap?, kind: Overlay, now: Double) {
        if (image === shown) return
        before = shown
        beforeKind = shownKind
        shown = image
        shownKind = kind
        since = now
    }

    fun progress(now: Double): Float = ((now - since) / OVERLAY_FADE).toFloat().coerceIn(0f, 1f)
}

/** The data view, crossfading from the last one: a new picture of the same view in a layer, so what both show keeps its strength. */
private fun DrawScope.drawOverlays(fade: OverlayFade, layer: FadeLayer, map: com.rm.infill.sim.CityMap, camera: Camera, now: Double) {
    val t = fade.progress(now)
    val shown = fade.shown
    val before = if (t < 1f) fade.before else null
    when {
        before == null -> shown?.let { drawOverlay(it, map, camera, fade.shownKind, overlayAlpha(fade.shownKind) * t) }
        shown == null -> drawOverlay(before, map, camera, fade.beforeKind, overlayAlpha(fade.beforeKind) * (1f - t))
        fade.shownKind == fade.beforeKind -> {
            layer.begin(this, overlayAlpha(fade.shownKind))
            drawOverlay(before, map, camera, fade.beforeKind, 1f - t)
            drawOverlay(shown, map, camera, fade.shownKind, t, BlendMode.Plus)
            layer.end(this)
        }
        else -> {
            drawOverlay(before, map, camera, fade.beforeKind, overlayAlpha(fade.beforeKind) * (1f - t))
            drawOverlay(shown, map, camera, fade.shownKind, overlayAlpha(fade.shownKind) * t)
        }
    }
}

/** The longest a frame counts for on the map's clocks, in real seconds. */
private const val MOST_FRAME = 0.1f

/**
 * How fast what travels on the map goes for the game's [pace]: the same up
 * to normal speed, then half a step more for each doubling, so at 30x
 * traffic goes about 3.5 times as fast and stays easy to follow.
 */
internal fun visualPace(pace: Float): Float = if (pace <= 1f) pace else 1f + log2(pace) / 2f

/** From when trains are electric, after diesel. */
private const val ELECTRIC_TRAINS_FROM = 1995

/** What the chunks are lit for at night, for [MapRenderer.plan]: the windows' stage and the street lamps' era, or -1 by day. */
private fun lightsFor(dark: Float, hour: Float, month: Int): Int =
    if (dark > 0f) WindowLights.stage(hour) + WindowLights.STAGES * StreetLamps.era(1900 + month / 12) else -1
