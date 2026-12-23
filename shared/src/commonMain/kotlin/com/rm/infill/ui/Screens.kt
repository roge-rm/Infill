package com.rm.infill.ui

import androidx.compose.foundation.LocalIndication
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import com.rm.infill.res.chronicle
import com.rm.infill.res.opinion
import com.rm.infill.res.money_of_1900
import com.rm.infill.res.money_of_the_day
import com.rm.infill.res.money_shown
import com.rm.infill.res.ordinances
import com.rm.infill.res.tool_leisure
import com.rm.infill.res.climate_dry
import com.rm.infill.res.climate_coastal
import com.rm.infill.res.climate_northern
import com.rm.infill.res.climate_temperate
import com.rm.infill.res.climate
import com.rm.infill.res.app_icon
import org.jetbrains.compose.resources.painterResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import kotlin.math.roundToInt
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rm.infill.map.GraphicsLevel
import com.rm.infill.map.imageBitmapOf
import com.rm.infill.platform.AUTOSAVE
import com.rm.infill.platform.Settings
import com.rm.infill.platform.ThemeChoice
import com.rm.infill.platform.ToolSide
import com.rm.infill.res.tool_districts
import com.rm.infill.res.tool_traffic
import com.rm.infill.res.disasters
import com.rm.infill.res.disasters_off
import com.rm.infill.res.disasters_fewer
import com.rm.infill.res.disasters_normal
import com.rm.infill.res.earthquakes
import com.rm.infill.res.*
import com.rm.infill.GameState
import com.rm.infill.sim.Climate
import com.rm.infill.sim.CityMap
import com.rm.infill.sim.TownNames
import com.rm.infill.sim.SaveSummary
import com.rm.infill.sim.Terrain
import com.rm.infill.sim.TerrainGen
import com.rm.infill.sim.TerrainOptions
import com.rm.infill.sim.Resource
import com.rm.infill.ui.theme.Infill
import com.rm.infill.ui.theme.focusRing
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.rm.infill.sim.City
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.pluralStringResource
import kotlin.random.Random

/** A wide button for the screens and menus. [primary] is the one most likely wanted. */
@Composable
fun BigButton(text: String, primary: Boolean = false, enabled: Boolean = true, glyph: Glyph? = null, tight: Boolean = false, onClick: () -> Unit) {
    val c = Infill.colors
    val tint = if (primary) c.onAccent else if (enabled) c.text else c.textDim
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (primary) c.accent else c.button)
            .clickable(interactionSource = null, indication = if (primary) focusRing(c.onAccent) else LocalIndication.current, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = if (tight) 8.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        glyph?.let { GlyphIcon(it, tint, Modifier.size(20.dp)) }
        Text(text, color = tint, fontSize = 16.sp, fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Normal)
    }
}

private val PAGE_WIDTH = 420.dp

/** A full screen page on the plain background, its content in a column that scrolls and keeps clear of the cutout. */
@Composable
fun Page(background: ImageBitmap? = null, maxWidth: Dp = PAGE_WIDTH, content: @Composable () -> Unit) {
    val c = Infill.colors
    Box(Modifier.fillMaxSize().background(c.page)) {
        if (background != null) {
            Image(
                background, null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.None,
                alpha = 0.35f,
            )
        }
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Column(Modifier.widthIn(max = maxWidth), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
        }
    }
}

/** The first screen: carry on, start a new city, load one, or change settings. The buttons wait until the saves are [ready]. */
@Composable
fun StartScreen(
    ready: Boolean,
    lastSave: SaveSummary?,
    onContinue: () -> Unit,
    onNew: () -> Unit,
    onLoad: () -> Unit,
    onSettings: () -> Unit,
) {
    val c = Infill.colors
    val backdrop = remember { terrainImage(TerrainGen.let { CityMap(96, 160).also { m -> it.generate(m, 1900) } }) }
    val title: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Image(painterResource(Res.drawable.app_icon), null, Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)))
            Text(stringResource(Res.string.app_name), color = c.text, fontSize = 44.sp, fontWeight = FontWeight.Bold)
        }
    }
    val buttons: @Composable () -> Unit = buttons@{
        if (!ready) return@buttons
        if (lastSave != null) {
            BigButton(stringResource(Res.string.continue_town, lastSave.name), primary = true, onClick = onContinue)
            Text(summaryLine(lastSave), color = c.textDim, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        }
        BigButton(stringResource(Res.string.new_city), primary = lastSave == null, onClick = onNew)
        BigButton(stringResource(Res.string.load), onClick = onLoad)
        BigButton(stringResource(Res.string.settings), onClick = onSettings)
        LocalHelp.current?.let { help -> BigButton(stringResource(Res.string.help)) { help(null) } }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // A phone on its side: the title beside the buttons.
        if (startBeside(maxWidth, maxHeight)) Page(backdrop, maxWidth = 680.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                title()
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) { buttons() }
            }
        } else Page(backdrop) {
            Box(Modifier.padding(bottom = 16.dp)) { title() }
            buttons()
        }
    }
}

@Composable
fun summaryLine(s: SaveSummary): String {
    val months = stringArrayResource(Res.array.month_short)
    return pluralStringResource(Res.plurals.save_line, s.population, stringResource(Res.string.date, months.getOrElse(s.month) { "" }, s.year), groupThousands(s.population.toLong()))
}

/**
 * The map for a new city, or a new region of nine: its name, which map, how
 * much water and woods, and a river or not, with a picture of it.
 */
@Composable
fun NewCityScreen(
    firstTown: Boolean,
    onStart: (name: String, seed: Long, options: TerrainOptions, grid: Int, side: Int, guide: Boolean, sandbox: Boolean, elections: Boolean) -> Unit,
    onChallenge: (com.rm.infill.sim.Challenge) -> Unit,
    onBack: () -> Unit,
) {
    val c = Infill.colors
    var region by remember { mutableStateOf(false) }
    // A town's size in tiles a side, and for a region how many towns across.
    var side by remember { mutableStateOf(City.DEFAULT_SIZE) }
    var grid by remember { mutableStateOf(3) }
    var seed by remember { mutableStateOf(Random.nextLong(1, 1_000_000)) }
    // The name comes from the map number until one is typed in or asked for.
    var typed by remember { mutableStateOf<String?>(null) }
    var rolled by remember { mutableStateOf<Long?>(null) }
    val name = typed ?: TownNames.make(rolled ?: seed)
    var water by remember { mutableStateOf(30) }
    var trees by remember { mutableStateOf(40) }
    var river by remember { mutableStateOf(true) }
    var quakes by remember { mutableStateOf(false) }
    var climate by remember { mutableStateOf(Climate.TEMPERATE) }
    var sea by remember { mutableStateOf(com.rm.infill.sim.Sea.NONE) }
    // The sides a coast runs along, as SeaSide bits: the east to start with.
    var seaSides by remember { mutableStateOf(com.rm.infill.sim.SeaSide.EAST) }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    var guide by remember { mutableStateOf(firstTown) }
    var challenge by remember { mutableStateOf(false) }
    var sandbox by remember { mutableStateOf(false) }
    // On except in a sandbox, until it's switched by hand.
    var electionsPicked by remember { mutableStateOf<Boolean?>(null) }
    val elections = electionsDefault(electionsPicked, sandbox && !region)
    LaunchedEffect(seed, water, trees, river, climate, region, side, grid, sea, seaSides) {
        // A moment's wait, so holding a button doesn't make a map for every step.
        delay(120)
        val across = if (region) side * grid else side
        // Away from the screen, since the biggest region's land takes a moment.
        preview = withContext(Dispatchers.Default) {
            val m = CityMap(across, across)
            TerrainGen.generate(m, seed, TerrainOptions(water, trees, river, climate = climate, sea = sea, seaSides = seaSides))
            terrainImage(m)
        }
    }
    val anotherMap = stringResource(Res.string.another_map)
    val title: @Composable () -> Unit = { Text(stringResource(Res.string.new_city), color = c.text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold) }
    // A town, a region, or a challenge: a town already under way with goals to meet.
    val kinds: @Composable () -> Unit = {
        FillChips(listOf(0, 1, 2), if (challenge) 2 else if (region) 1 else 0, {
            stringResource(when (it) { 1 -> Res.string.kind_region; 2 -> Res.string.kind_challenge; else -> Res.string.kind_town })
        }) { challenge = it == 2; region = it == 1 }
    }
    // The preview: a tap on it makes another map.
    val map: @Composable (Modifier) -> Unit = { modifier ->
        Box(
            modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(c.button)
                .clickable(onClickLabel = anotherMap, role = Role.Button) { seed = Random.nextLong(1, 1_000_000) },
        ) {
            preview?.let { Image(it, null, Modifier.fillMaxSize(), filterQuality = FilterQuality.None) }
            // A region's squares.
            if (region) androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val n = grid
                for (k in 1 until n) {
                    val a = size.width * k / n
                    drawLine(androidx.compose.ui.graphics.Color(0xCCF2EEE4), androidx.compose.ui.geometry.Offset(a, 0f), androidx.compose.ui.geometry.Offset(a, size.height), 2.dp.toPx())
                    drawLine(androidx.compose.ui.graphics.Color(0xCCF2EEE4), androidx.compose.ui.geometry.Offset(0f, a), androidx.compose.ui.geometry.Offset(size.width, a), 2.dp.toPx())
                }
            }
        }
    }
    // The name and the map's number, each with a button for another.
    val identity: @Composable (Boolean) -> Unit = { wide ->
        SideBySide(wide, {
            FormField(
                name, { typed = it.take(30) }, stringResource(if (region) Res.string.region_name else Res.string.city_name), Modifier.fillMaxWidth(),
                anotherLabel = stringResource(Res.string.another_name),
            ) {
                typed = null
                rolled = Random.nextLong(1, Long.MAX_VALUE)
            }
        }, {
            FormField(
                seed.toString(), { v -> v.filter { it.isDigit() }.take(12).toLongOrNull()?.let { seed = it } },
                stringResource(Res.string.seed), Modifier.fillMaxWidth(), KeyboardOptions(keyboardType = KeyboardType.Number),
                anotherLabel = anotherMap,
            ) { seed = Random.nextLong(1, 1_000_000) }
        })
    }
    // The rest of the choices, two to a row where they fit.
    val options: @Composable (Boolean) -> Unit = { wide ->
        SideBySide(wide, {
            StepSlider(Res.string.town_size, com.rm.infill.sim.Region.SIDES, side, { stringResource(Res.string.tiles_a_side, it) }) { side = it }
        }, {
            StepSlider(Res.string.sea, SEA_CHOICES, sea, { stringResource(seaName(it)) }) { sea = it }
        })
        if (region) StepSlider(Res.string.region_grid, com.rm.infill.sim.Region.GRIDS, grid, { stringResource(Res.string.grid_of, it, it) }) { grid = it }
        // Which sides the coast runs along, any of the four.
        if (sea == com.rm.infill.sim.Sea.COAST) {
            val sides = listOf(
                com.rm.infill.sim.SeaSide.NORTH to Res.string.side_north, com.rm.infill.sim.SeaSide.EAST to Res.string.side_east,
                com.rm.infill.sim.SeaSide.SOUTH to Res.string.side_south, com.rm.infill.sim.SeaSide.WEST to Res.string.side_west,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((bit, label) in sides) {
                    TogglePill(stringResource(label), seaSides and bit != 0, Modifier.weight(1f)) { on ->
                        seaSides = if (on) seaSides or bit else seaSides and bit.inv()
                    }
                }
            }
        }
        // The label beside its choices where there's room.
        if (wide) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(Res.string.climate), color = c.text, fontSize = 15.sp)
            Box(Modifier.weight(1f)) { FillChips(Climate.entries, climate, { stringResource(climateName(it)) }) { climate = it } }
        } else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(Res.string.climate), color = c.text, fontSize = 15.sp)
            FillChips(Climate.entries, climate, { stringResource(climateName(it)) }) { climate = it }
        }
        SideBySide(wide, {
            StepSlider(Res.string.water, (0..100 step 10).toList(), water, { stringResource(Res.string.percent, it) }) { water = it }
        }, {
            StepSlider(Res.string.woods, (0..100 step 10).toList(), trees, { stringResource(Res.string.percent, it) }) { trees = it }
        })
        // The rest are on or off, lit when on.
        val toggles = buildList<Triple<String, Boolean, (Boolean) -> Unit>> {
            add(Triple(stringResource(Res.string.river), river) { river = it })
            add(Triple(stringResource(Res.string.earthquakes), quakes) { quakes = it })
            add(Triple(stringResource(Res.string.elections), elections) { electionsPicked = it })
            if (!region) {
                add(Triple(stringResource(Res.string.sandbox), sandbox) { sandbox = it })
                add(Triple(stringResource(Res.string.show_me_how), guide) { guide = it })
            }
        }
        for (row in if (wide) toggles.chunked(3) else toggles.chunked(2)) {
            // As tall as the tallest, where a name takes two lines.
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((text, on, set) in row) TogglePill(text, on, Modifier.weight(1f).fillMaxHeight(), set)
            }
        }
    }
    val footer: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { BigButton(stringResource(Res.string.back), onClick = onBack) }
            Box(Modifier.weight(2f)) {
                BigButton(stringResource(Res.string.start), primary = true) {
                    onStart(name.ifBlank { TownNames.make(seed) }, seed, TerrainOptions(water, trees, river, quakes, climate, sea, seaSides), if (region) grid else 0, side, guide && !region, sandbox && !region, elections)
                }
            }
        }
    }
    if (challenge) Page {
        title()
        kinds()
        ChallengeList(onChallenge)
        BigButton(stringResource(Res.string.back), onClick = onBack)
    } else NewCityLayout(map, title, kinds, identity, options, footer)
}

/** Whether a new town holds elections: as [picked], or on except in a [sandbox]. */
internal fun electionsDefault(picked: Boolean?, sandbox: Boolean): Boolean = picked ?: !sandbox

/** How wide the choices have to be for two to a row, and the widest they get above the map. */
private val PAIRS_FROM = 480.dp
private val CHOICES_MOST = 560.dp

/** On a screen about square: the band across the top at least this tall, and the whole no wider than this. */
private val BAND_LEAST = 160.dp
private val BAND_MOST = 760.dp

/** The widest the map and the choices together get on a wide screen, the two of them in the middle beyond that. */
private val SPREAD_MOST = 1100.dp

/**
 * The new town's screen, laid out for its shape. Wider than it's tall: the
 * map on the left and the choices beside it in a centred, bounded panel. About
 * square: a band across the top with a smaller map and, beside it, the
 * title, name and map number, and the rest the full width below. Taller
 * than it's wide: the map above the choices, a third of the height so they start
 * soon. The choices scroll if they must, and [footer] stays in view below.
 */
@Composable
private fun NewCityLayout(
    map: @Composable (Modifier) -> Unit,
    title: @Composable () -> Unit,
    kinds: @Composable () -> Unit,
    identity: @Composable (Boolean) -> Unit,
    options: @Composable (Boolean) -> Unit,
    footer: @Composable () -> Unit,
) {
    val c = Infill.colors
    // The choices that scroll, two to a row where they fit.
    @Composable
    fun ColumnScope.choices(withIdentity: Boolean) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val wide = maxWidth >= PAIRS_FROM
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (withIdentity) identity(wide)
                options(wide)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(c.page).windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp)) {
        val w = maxWidth
        val h = maxHeight
        val ratio = w / h
        when {
            ratio > 1.2f -> {
                val across = minOf(w, SPREAD_MOST)
                val square = minOf(h, maxOf(across - PAIRS_FROM - 16.dp, across * 0.35f))
                // Keep the actions near the form on large monitors, while leaving
                // room for the choices to scroll in shorter windows.
                val panelHeight = minOf(h, maxOf(square, 640.dp))
                Row(
                    Modifier.height(panelHeight).widthIn(max = SPREAD_MOST).fillMaxWidth().align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // The map leaves the choices room for two to a row, and is no taller than the screen.
                    map(Modifier.size(square))
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        title()
                        kinds()
                        choices(withIdentity = true)
                        footer()
                    }
                }
            }
            ratio >= 0.85f -> Column(
                Modifier.fillMaxHeight().widthIn(max = BAND_MOST).fillMaxWidth().align(Alignment.TopCenter),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val band = (h * 0.38f).coerceIn(BAND_LEAST, w * 0.4f)
                Row(Modifier.fillMaxWidth().height(band), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    map(Modifier.size(band))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                        title()
                        identity(false)
                    }
                }
                kinds()
                choices(withIdentity = false)
                footer()
            }
            else -> Column(
                Modifier.fillMaxHeight().widthIn(max = CHOICES_MOST).fillMaxWidth().align(Alignment.TopCenter),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                title()
                kinds()
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { map(Modifier.size(minOf(w, h * 0.32f))) }
                choices(withIdentity = true)
                footer()
            }
        }
    }
}

/** [first] and [second] side by side, an equal share each, when [wide]; else one above the other. */
@Composable
private fun SideBySide(wide: Boolean, first: @Composable () -> Unit, second: @Composable () -> Unit) {
    if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { first() }
        Box(Modifier.weight(1f)) { second() }
    } else {
        first()
        second()
    }
}

/** A choice that's on or off, lit when on. */
@Composable
private fun TogglePill(text: String, on: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val c = Infill.colors
    Box(
        modifier.clip(RoundedCornerShape(8.dp)).background(if (on) c.accent else c.button)
            .semantics(mergeDescendants = true) {}
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (on) c.onAccent else c.text, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 2)
    }
}

/** What a climate's called. */
fun climateName(c: Climate) = when (c) {
    Climate.TEMPERATE -> Res.string.climate_temperate
    Climate.NORTHERN -> Res.string.climate_northern
    Climate.COASTAL -> Res.string.climate_coastal
    Climate.DRY -> Res.string.climate_dry
}

/** A labelled slider that stops at each of [options], the one chosen named beside the label. */
@Composable
fun <T> StepSlider(label: StringResource, options: List<T>, value: T, name: @Composable (T) -> String, set: (T) -> Unit) {
    val c = Infill.colors
    val at = options.indexOf(value).coerceAtLeast(0)
    val title = stringResource(label)
    val shown = name(value)
    Column {
        // The slider reads out its name and value itself, so this line is for the eyes only.
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(label), color = c.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(name(value), color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = at.toFloat(),
            onValueChange = { v -> options.getOrNull(v.roundToInt())?.let { if (it != value) set(it) } },
            valueRange = 0f..(options.size - 1).toFloat(),
            steps = (options.size - 2).coerceAtLeast(0),
            modifier = Modifier.semantics { contentDescription = title; stateDescription = shown },
            colors = SliderDefaults.colors(
                thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = c.button,
                activeTickColor = c.onAccent, inactiveTickColor = c.textDim,
            ),
        )
    }
}

/** What each kind of sea is called. */
fun seaName(sea: com.rm.infill.sim.Sea) = when (sea) {
    com.rm.infill.sim.Sea.NONE -> Res.string.sea_none
    com.rm.infill.sim.Sea.ONE_SIDE -> Res.string.sea_one_side
    com.rm.infill.sim.Sea.TWO_SIDES -> Res.string.sea_two_sides
    com.rm.infill.sim.Sea.THREE_SIDES -> Res.string.sea_three_sides
    com.rm.infill.sim.Sea.ISLAND -> Res.string.sea_island
    com.rm.infill.sim.Sea.ISLANDS -> Res.string.sea_islands
    com.rm.infill.sim.Sea.COAST -> Res.string.sea_coast
}

/** The sea choices for a new town: the sides of a coast are chosen beside it. */
private val SEA_CHOICES = listOf(com.rm.infill.sim.Sea.NONE, com.rm.infill.sim.Sea.COAST, com.rm.infill.sim.Sea.ISLAND, com.rm.infill.sim.Sea.ISLANDS)

/** A row of choices with the chosen one lit, wrapping when they don't fit. */
@Composable
fun <T> Chips(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    val c = Infill.colors
    // One of a set, read out as chosen or not.
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (o in options) {
            val on = o == selected
            Text(
                label(o),
                color = if (on) c.onAccent else c.text,
                fontSize = 14.sp,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (on) c.accent else c.button)
                    .selectable(selected = on, role = Role.RadioButton) { onSelect(o) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

/** One of a set across the whole width, each choice an equal share and all as tall as the tallest. */
@Composable
fun <T> FillChips(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    val c = Infill.colors
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (o in options) {
            val on = o == selected
            Box(
                Modifier.weight(1f).fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (on) c.accent else c.button)
                    .selectable(selected = on, role = Role.RadioButton) { onSelect(o) }
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label(o), color = if (on) c.onAccent else c.text, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 2)
            }
        }
    }
}

/** The saved regions and cities, the autosave first, to load or delete. */
@Composable
fun LoadWindow(
    saves: List<Pair<String, SaveSummary>>,
    onLoad: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClose: () -> Unit,
    /** Regions, by file, name, how many towns and room for how many: opening one shows its map. */
    regions: List<RegionRow> = emptyList(),
    onRegion: (String) -> Unit = {},
    /** Opening a town from a file elsewhere on the device. */
    onOpenFile: (() -> Unit)? = null,
) {
    val c = Infill.colors
    var deleting by remember { mutableStateOf<String?>(null) }
    Window(Res.string.load, onClose, Glyph.List) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onOpenFile != null) BigButton(stringResource(Res.string.open_town), glyph = Glyph.Plus, onClick = onOpenFile)
            if (saves.isEmpty() && regions.isEmpty()) Text(stringResource(Res.string.no_saves), color = c.textDim, fontSize = 14.sp)
            for ((file, name, towns, room) in regions) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.button)
                        .clickable(role = Role.Button) { onRegion(file) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(c.accent), contentAlignment = Alignment.Center) {
                        GlyphIcon(Glyph.District, c.onAccent, Modifier.size(18.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(name, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(Res.string.region_towns, towns, room), color = c.textDim, fontSize = 13.sp)
                    }
                    ActionButton(ActionItem(Glyph.Remove, stringResource(Res.string.delete), confirm = true) { onDelete(file) })
                }
            }
            for ((file, s) in saves) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.button)
                        .clickable(role = Role.Button) { onLoad(file) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // A town, or the autosave of one.
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(c.accent), contentAlignment = Alignment.Center) {
                        GlyphIcon(if (file == AUTOSAVE) Glyph.Renew else Glyph.Building, c.onAccent, Modifier.size(18.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (file == AUTOSAVE) stringResource(Res.string.autosave_of, s.name) else s.name,
                            color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            GlyphIcon(Glyph.Person, c.textDim, Modifier.size(12.dp))
                            Text(summaryLine(s), color = c.textDim, fontSize = 13.sp)
                        }
                    }
                    ActionButton(ActionItem(Glyph.Remove, stringResource(Res.string.delete), confirm = true) { onDelete(file) })
                }
            }
        }
    }
}

/** Starting a disaster on purpose: one button each, greyed where the town hasn't what it needs. */
@Composable
fun DisastersWindow(game: GameState, onStarted: () -> Unit, onClose: () -> Unit) {
    game.revision
    Window(Res.string.start_disaster, onClose, Glyph.Flame) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (kind in com.rm.infill.sim.DisasterKind.entries) {
                val can = game.city.canStart(kind)
                BigButton(stringResource(disasterName(kind)), enabled = can, glyph = disasterGlyph(kind)) {
                    if (can) {
                        game.startDisaster(kind)
                        onStarted()
                    }
                }
            }
        }
    }
}

private fun disasterName(kind: com.rm.infill.sim.DisasterKind): StringResource = when (kind) {
    com.rm.infill.sim.DisasterKind.FIRE -> Res.string.disaster_fire
    com.rm.infill.sim.DisasterKind.FLOOD -> Res.string.disaster_flood
    com.rm.infill.sim.DisasterKind.GALE -> Res.string.disaster_gale
    com.rm.infill.sim.DisasterKind.STORM_SURGE -> Res.string.disaster_storm_surge
    com.rm.infill.sim.DisasterKind.EARTHQUAKE -> Res.string.disaster_earthquake
    com.rm.infill.sim.DisasterKind.EPIDEMIC -> Res.string.disaster_epidemic
    com.rm.infill.sim.DisasterKind.ACCIDENT -> Res.string.disaster_accident
}

private fun disasterGlyph(kind: com.rm.infill.sim.DisasterKind): Glyph = when (kind) {
    com.rm.infill.sim.DisasterKind.FIRE -> Glyph.Flame
    com.rm.infill.sim.DisasterKind.FLOOD -> Glyph.Rain
    com.rm.infill.sim.DisasterKind.GALE -> Glyph.Smoke
    com.rm.infill.sim.DisasterKind.STORM_SURGE -> Glyph.Anchor
    com.rm.infill.sim.DisasterKind.EARTHQUAKE -> Glyph.Warn
    com.rm.infill.sim.DisasterKind.EPIDEMIC -> Glyph.Cross
    com.rm.infill.sim.DisasterKind.ACCIDENT -> Glyph.Crate
}

/** A region in the load list: its file, name, how many towns and room for how many. */
data class RegionRow(val file: String, val name: String, val towns: Int, val room: Int)

/** The game's menu: save, load, start again, settings, or back to the main screen. */
@Composable
fun MenuWindow(
    onSave: () -> Unit,
    onLoad: () -> Unit,
    onNew: () -> Unit,
    onSettings: () -> Unit,
    onMain: () -> Unit,
    onClose: () -> Unit,
    /** Back to the region's map, for a town in one. */
    onRegion: (() -> Unit)? = null,
    /** Starting a disaster, when there's a town. */
    onDisasters: (() -> Unit)? = null,
    /** Sending the town as a file, and a picture of it, when there's a town. */
    onShare: (() -> Unit)? = null,
    onPicture: (() -> Unit)? = null,
    onAchievements: () -> Unit = {},
    /** Skipping ahead, when the strip has no room for its button. */
    onSkip: (() -> Unit)? = null,
) {
    val help = LocalHelp.current
    val buttons = buildList {
        add(MenuButton(Res.string.save, Glyph.Check, onSave, primary = true))
        if (onSkip != null) add(MenuButton(Res.string.skip_ahead, Glyph.Skip, onSkip))
        if (onRegion != null) add(MenuButton(Res.string.menu_region, Glyph.District, onRegion))
        add(MenuButton(Res.string.load, Glyph.List, onLoad))
        add(MenuButton(Res.string.new_city, Glyph.Plus, onNew))
        add(MenuButton(Res.string.settings, Glyph.Auto, onSettings))
        if (onShare != null) add(MenuButton(Res.string.share_town, Glyph.Arrows, onShare))
        if (onPicture != null) add(MenuButton(Res.string.town_picture, Glyph.Target, onPicture))
        if (onDisasters != null) add(MenuButton(Res.string.disasters, Glyph.Flame, onDisasters))
        add(MenuButton(Res.string.achievements, Glyph.Star, onAchievements))
        if (help != null) add(MenuButton(Res.string.help, Glyph.Book, { help(null) }))
        add(MenuButton(Res.string.main_screen, Glyph.Building, onMain))
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val shape = menuShape(maxWidth, maxHeight, buttons.size)
        Window(Res.string.menu, onClose, Glyph.List, maxWidth = if (shape.columns > 1) MENU_WIDE else WINDOW_WIDTH) {
            val gap = if (shape.tight) 6.dp else 8.dp
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                // Across then down, which is also the order the keys and a screen reader take them in.
                for (row in buttons.chunked(shape.columns)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        for (b in row) Box(Modifier.weight(1f)) {
                            BigButton(stringResource(b.label), primary = b.primary, glyph = b.glyph, tight = shape.tight, onClick = b.onClick)
                        }
                        if (row.size < shape.columns) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private class MenuButton(val label: StringResource, val glyph: Glyph, val onClick: () -> Unit, val primary: Boolean = false)

private val ACTION_NAMES: Map<KeyAction, StringResource> = mapOf(
    KeyAction.CursorUp to Res.string.key_cursor_up,
    KeyAction.CursorDown to Res.string.key_cursor_down,
    KeyAction.CursorLeft to Res.string.key_cursor_left,
    KeyAction.CursorRight to Res.string.key_cursor_right,
    KeyAction.Use to Res.string.key_use,
    KeyAction.PanUp to Res.string.key_pan_up,
    KeyAction.PanDown to Res.string.key_pan_down,
    KeyAction.PanLeft to Res.string.key_pan_left,
    KeyAction.PanRight to Res.string.key_pan_right,
    KeyAction.ZoomIn to Res.string.key_zoom_in,
    KeyAction.ZoomOut to Res.string.key_zoom_out,
    KeyAction.ToolInspect to Res.string.tool_inspect,
    KeyAction.ToolBulldoze to Res.string.tool_bulldoze,
    KeyAction.ToolRoad to Res.string.tool_road,
    KeyAction.ToolRail to Res.string.tool_rail,
    KeyAction.ToolZone to Res.string.tool_zone,
    KeyAction.ToolPower to Res.string.tool_power,
    KeyAction.ToolWater to Res.string.tool_water,
    KeyAction.ToolServices to Res.string.tool_services,
    KeyAction.ToolTransit to Res.string.tool_transit,
    KeyAction.ToolTraffic to Res.string.tool_traffic,
    KeyAction.ToolDistricts to Res.string.tool_districts,
    KeyAction.ToolPhone to Res.string.tool_phone,
    KeyAction.ToolPorts to Res.string.tool_port,
    KeyAction.ToolAir to Res.string.tool_air,
    KeyAction.ToolLeisure to Res.string.tool_leisure,
    KeyAction.Ordinances to Res.string.ordinances,
    KeyAction.Chronicle to Res.string.chronicle,
    KeyAction.Opinion to Res.string.opinion,
    KeyAction.Tools to Res.string.key_tools,
    KeyAction.PrevChoice to Res.string.key_prev_choice,
    KeyAction.NextChoice to Res.string.key_next_choice,
    KeyAction.PrevTab to Res.string.key_prev_tab,
    KeyAction.NextTab to Res.string.key_next_tab,
    KeyAction.PrevGroup to Res.string.key_prev_group,
    KeyAction.NextGroup to Res.string.key_next_group,
    KeyAction.PrevDensity to Res.string.key_prev_density,
    KeyAction.NextDensity to Res.string.key_next_density,
    KeyAction.Pause to Res.string.pause,
    KeyAction.SkipAhead to Res.string.skip_ahead,
    KeyAction.Budget to Res.string.budget,
    KeyAction.Graphs to Res.string.graphs,
    KeyAction.People to Res.string.people,
    KeyAction.Demand to Res.string.demand,
    KeyAction.NextOverlay to Res.string.overlay,
    KeyAction.Back to Res.string.key_back,
    KeyAction.Menu to Res.string.menu,
)

/** A heading and its choices, kept in one column. */
@Composable
private fun Setting(content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
}

@Composable
private fun SettingHead(title: StringResource, glyph: Glyph) {
    val c = Infill.colors
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        GlyphIcon(glyph, c.accent, Modifier.size(15.dp))
        val words = stringResource(title)
        Text(
            words.uppercase(), color = c.textDim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp,
            modifier = Modifier.semantics { heading(); contentDescription = words },
        )
    }
}

/** How wide the controller's column is in the keys, to fit its longest name. */
private val PAD_CHIP = 116.dp

/** The settings' tabs. */
private enum class SettingsTab { Display, Sound, Game, Keys }

/** Graphics, theme, the size of controls and text, sound, disasters and the keys, a tab each. */
@Composable
fun SettingsWindow(settings: Settings, onClose: () -> Unit) {
    val c = Infill.colors
    var tab by remember { mutableStateOf(SettingsTab.Display) }
    var capturing by remember { mutableStateOf<KeyAction?>(null) }
    // Waiting for a controller's button rather than a key.
    var capturingPad by remember { mutableStateOf<KeyAction?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(capturing) { if (capturing != null) focus.requestFocus() }
    PadListener(enabled = capturingPad != null) { b, pressed ->
        val action = capturingPad
        if (pressed && action != null && b.bindable) {
            settings.bindPad(action, b)
            capturingPad = null
        }
        true
    }
    Box(
        Modifier
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { e ->
                val action = capturing ?: return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyDown) {
                    settings.bind(action, e.key)
                    capturing = null
                }
                true
            },
    ) {
        val tabs = listOf(
            TrayTab(SettingsTab.Display, stringResource(Res.string.settings_display), Glyph.Mountain),
            TrayTab(SettingsTab.Sound, stringResource(Res.string.sound), Glyph.Speaker),
            TrayTab(SettingsTab.Game, stringResource(Res.string.settings_game), Glyph.Warn),
            TrayTab(SettingsTab.Keys, stringResource(Res.string.keys), Glyph.List),
        )
        Window(Res.string.settings, onClose, Glyph.Auto, help = "settings-and-sound", columns = 2, gap = 10.dp, minHeight = 340.dp, top = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (t in tabs) TabButton(t, t.key == tab, stacked = false, Modifier.weight(1f)) { tab = t.key as SettingsTab }
            }
        }) {
            // At least as tall as the tallest short tab, so the tabs stay put when moving between them.
            when (tab) {
                SettingsTab.Display -> {
                    Setting {
                        SettingHead(Res.string.graphics, Glyph.Mountain)
                        Chips(GraphicsLevel.entries, settings.graphics, {
                            stringResource(
                                when (it) {
                                    GraphicsLevel.Low -> Res.string.graphics_low
                                    GraphicsLevel.Medium -> Res.string.graphics_medium
                                    GraphicsLevel.High -> Res.string.graphics_high
                                },
                            )
                        }) { settings.graphics = it }
                    }
                    Setting {
                        SettingHead(Res.string.theme, Glyph.Lights)
                        Chips(ThemeChoice.entries, settings.theme, {
                            stringResource(
                                when (it) {
                                    ThemeChoice.Auto -> Res.string.theme_auto
                                    ThemeChoice.Light -> Res.string.theme_light
                                    ThemeChoice.Dark -> Res.string.theme_dark
                                },
                            )
                        }) { settings.theme = it }
                    }
                    Setting {
                        SettingHead(Res.string.tool_side, Glyph.Arrows)
                        Chips(ToolSide.entries, settings.toolSide, {
                            stringResource(
                                when (it) {
                                    ToolSide.Auto -> Res.string.tool_side_auto
                                    ToolSide.Left -> Res.string.tool_side_left
                                    ToolSide.Right -> Res.string.tool_side_right
                                },
                            )
                        }) { settings.toolSide = it }
                    }
                    Setting {
                        SettingHead(Res.string.ui_size, Glyph.Zone)
                        Chips(Settings.SCALES, settings.uiScale, { stringResource(Res.string.percent, (it * 100).toInt()) }) { settings.uiScale = it }
                    }
                    // Only once there's more than one language to pick.
                    if (Settings.LANGUAGES.size > 1) {
                        Setting {
                            SettingHead(Res.string.language, Glyph.Book)
                            // Each language by its own name, so it can be found whatever's showing.
                            Chips(listOf("") + Settings.LANGUAGES.keys, settings.language, {
                                if (it.isEmpty()) stringResource(Res.string.language_auto) else Settings.LANGUAGES.getValue(it)
                            }) { settings.language = it }
                        }
                    }
                }
                SettingsTab.Sound -> {
                    val levels = (0..100 step 10).toList()
                    @Composable
                    fun level(v: Int) = if (v == 0) stringResource(Res.string.volume_off) else stringResource(Res.string.percent, v)
                    StepSlider(Res.string.volume_master, levels, settings.master / 10 * 10, { level(it) }) { settings.master = it }
                    StepSlider(Res.string.volume_town, levels, settings.townVolume / 10 * 10, { level(it) }) { settings.townVolume = it }
                    StepSlider(Res.string.volume_effects, levels, settings.effectsVolume / 10 * 10, { level(it) }) { settings.effectsVolume = it }
                    StepSlider(Res.string.volume_music, levels, settings.musicVolume / 10 * 10, { level(it) }) { settings.musicVolume = it }
                }
                SettingsTab.Game -> {
                    Setting {
                        SettingHead(Res.string.disasters, Glyph.Warn)
                        Chips(listOf(0, 1, 2), settings.disasters, {
                            stringResource(listOf(Res.string.disasters_off, Res.string.disasters_fewer, Res.string.disasters_normal)[it])
                        }) { settings.disasters = it }
                    }
                    Setting {
                        SettingHead(Res.string.money_shown, Glyph.Coins)
                        Chips(listOf(false, true), settings.dayDollars, {
                            stringResource(if (it) Res.string.money_of_the_day else Res.string.money_of_1900)
                        }) { settings.dayDollars = it }
                    }
                }
                SettingsTab.Keys -> {
                    // The controller's buttons show once one's been used.
                    val pad = Pad.seen
                    @Composable
                    fun chip(text: String, waiting: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) = Text(
                        text,
                        color = if (waiting) c.onAccent else c.text,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        modifier = modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (waiting) c.accent else c.button)
                            .clickable(role = Role.Button, onClick = onClick)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                    if (pad) {
                        Setting {
                            SettingHead(Res.string.controller, Glyph.Arrows)
                            Chips(PadScheme.entries, settings.padScheme, {
                                stringResource(
                                    when (it) {
                                        PadScheme.TwinStick -> Res.string.pad_twin_stick
                                        PadScheme.Classic -> Res.string.pad_classic
                                        PadScheme.LeftHand -> Res.string.pad_left_hand
                                        PadScheme.RightHand -> Res.string.pad_right_hand
                                        PadScheme.Custom -> Res.string.pad_custom
                                    },
                                )
                            }) { settings.padScheme = it }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Spacer(Modifier.weight(1f))
                                Text(stringResource(Res.string.keys), color = c.textDim, fontSize = 12.sp)
                                Text(stringResource(Res.string.controller), color = c.textDim, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.width(PAD_CHIP))
                            }
                        }
                    }
                    for ((action, title) in ACTION_NAMES) {
                        val keys = settings.keys.filterValues { it == action }.keys.map { keyName(it) }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(title), color = c.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            chip(
                                if (capturing == action) stringResource(Res.string.press_a_key) else keys.joinToString("  ").ifEmpty { "—" },
                                capturing == action,
                            ) { capturingPad = null; capturing = if (capturing == action) null else action }
                            if (pad) {
                                // On its own, or with the scheme's shift held.
                                val button = settings.pad.entries.firstOrNull { it.value == action }?.key
                                val shifted = settings.padMap(true).entries.firstOrNull { it.value == action }?.key
                                val name = when {
                                    button != null -> padName(button)
                                    shifted != null -> stringResource(Res.string.pad_with, padName(settings.padScheme.shift), padName(shifted))
                                    else -> "—"
                                }
                                chip(
                                    if (capturingPad == action) stringResource(Res.string.press_a_button) else name,
                                    capturingPad == action,
                                    Modifier.width(PAD_CHIP),
                                ) { capturing = null; capturingPad = if (capturingPad == action) null else action }
                            }
                        }
                    }
                    Box(Modifier.spanColumns()) { BigButton(stringResource(Res.string.reset_keys)) { settings.resetKeys() } }
                }
            }
        }
    }
}

/** A map drawn one pixel a tile, for previews and the start screen. */
fun terrainImage(m: CityMap): ImageBitmap {
    val pixels = IntArray(m.size) { i ->
        when (m.terrain[i]) {
            Terrain.WATER -> 0xFF3A6FB0.toInt()
            Terrain.TREES -> 0xFF2F6B2A.toInt()
            // Seams show in the preview, rusty for ore and black for coal.
            else -> when (m.resource[i]) {
                Resource.ORE -> 0xFF9A4E36.toInt()
                Resource.COAL -> 0xFF2E2E34.toInt()
                Resource.OIL -> 0xFF5A3A6A.toInt()
                else -> 0xFF5A9A3C.toInt()
            }
        }
    }
    return imageBitmapOf(pixels, m.width, m.height)
}
