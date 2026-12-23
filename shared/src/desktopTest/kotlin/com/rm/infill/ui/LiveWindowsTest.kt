package com.rm.infill.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.dp
import com.rm.infill.GameState
import com.rm.infill.sim.City
import com.rm.infill.sim.Ordinance
import com.rm.infill.sim.SaveGame
import com.rm.infill.sim.Series
import com.rm.infill.ui.theme.InfillTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The windows that dock, drawn over and over while a grown town runs on the sim's thread. */
@OptIn(ExperimentalComposeUiApi::class)
class LiveWindowsTest {
    private val files = listOf("src/commonMain/composeResources/files", "shared/src/commonMain/composeResources/files")
        .map(::File).first { it.isDirectory }

    private val saved by lazy { File(files, "challenges/renewal.infill").readBytes() }

    /** A town of forty thousand with every law it can pass and bonds to pay. */
    private fun town() = GameState(SaveGame.read(saved)).apply {
        for (o in Ordinance.entries) if (city.allows(o)) setOrdinance(o, true)
        repeat(3) { sellBond(1) }
        assertTrue(Ordinance.entries.any { city.has(it) })
        assertTrue(city.bonds.isNotEmpty())
    }

    /** Has everything showing a town drawn again, as a day or a change does. */
    private val again = GameState::class.java.getDeclaredMethod("setRevision", Int::class.javaPrimitiveType).apply { isAccessible = true }

    /** Draws a window for [seconds] with the town running flat out, and on until it's changed. */
    private fun live(game: GameState, seconds: Double, window: @Composable (turn: Int) -> Unit) {
        var failed: Throwable? = null
        val queue = ConcurrentLinkedQueue<Runnable>()
        val turns = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                queue += block
            }
        }
        val context = turns + CoroutineExceptionHandler { _, e -> if (failed == null) failed = e }
        var turn by mutableStateOf(0)
        val scene = ImageComposeScene(420, 1000, coroutineContext = context) {
            InfillTheme(dark = true) {
                CompositionLocalProvider(LocalDock provides Dock(true, true, { false }, {}, {})) { window(turn) }
            }
        }
        val sim = CoroutineScope(context + Job())
        sim.launch { while (true) game.advance(30) }
        val seen = HashSet<Int>()
        val end = System.nanoTime() + (seconds * 1e9).toLong()
        var frame = 0
        try {
            while (failed == null && (System.nanoTime() < end || seen.size < 2 && System.nanoTime() < end + PATIENCE)) {
                scene.render(frame * 16_000_000L).use { image -> if (frame % 5 == 0) seen += image.peekPixels()!!.buffer.bytes.contentHashCode() }
                while (true) (queue.poll() ?: break).run()
                again.invoke(game, game.revision + 1)
                if (++frame % 4 == 0) turn++
            }
        } catch (e: Exception) {
            failed = e
        }
        sim.cancel()
        scene.close()
        assertNull(failed, failed?.stackTraceToString())
        assertTrue(seen.size > 1, "nothing moved")
    }

    /** One of each kind of building, and a spread of everything else. */
    private fun tiles(game: GameState): List<Pair<Int, Int>> {
        val map = game.city.map
        val kinds = (0 until map.size).filter { map.building[it] != 0 }.distinctBy { game.city.buildingAt(it % map.width, it / map.width)?.type }
        return (kinds + (0 until map.size step 97)).map { it % map.width to it / map.width }
    }

    /** Every figure the windows show, read as fast as they'll come while the days go by. */
    @Test
    fun figuresHoldUpWhileTheTownRuns() {
        val game = town()
        val failed = AtomicReference<Throwable>()
        val started = game.shownYear * 12 + game.shownMonth
        val sim = thread {
            runCatching { runBlocking { while (!Thread.currentThread().isInterrupted) game.advance(1) } }
                .onFailure { if (it !is InterruptedException && it !is CancellationException) failed.compareAndSet(null, it) }
        }
        val windows = listOf<(City) -> Any>(::BudgetFigures, ::DemandFigures, ::PeopleFigures, ::OpinionFigures) +
            listOf(false, true).map { all -> { c: City -> GraphFigures(c, Series.Income, all) } } +
            tiles(game).take(12).map { (x, y) -> { c: City -> TileFigures(c, x, y, {}, {}) } }
        val readings = windows.map { Reading(game, it) }
        var fresh = 0
        val start = System.nanoTime()
        // For three seconds, and on until a month has turned, which a busy machine takes longer over.
        fun going() = (System.nanoTime() - start).let {
            it < 3_000_000_000L || it < PATIENCE && game.shownYear * 12 + game.shownMonth == started
        }
        while (going() && failed.get() == null) for (reading in readings) {
            runCatching { reading.latest() }.onFailure { failed.compareAndSet(null, it) }
            if (!reading.behind) fresh++ else Thread.sleep(1)
        }
        sim.interrupt()
        sim.join()
        assertNull(failed.get(), failed.get()?.stackTraceToString())
        assertTrue(fresh > readings.size * 2, "$fresh")
        assertTrue(game.shownYear * 12 + game.shownMonth > started)
    }

    @Test
    fun budget() {
        val game = town()
        live(game, 1.0) { BudgetWindow(game, {}) }
    }

    @Test
    fun demand() {
        val game = town()
        live(game, 1.0) { DemandWindow(game) {} }
    }

    @Test
    fun people() {
        val game = town()
        live(game, 1.0) { PeopleWindow(game, {}, {}, {}) }
    }

    @Test
    fun opinion() {
        val game = town()
        live(game, 1.0) { OpinionWindow(game, { _, _ -> }, {}) }
    }

    @Test
    fun graphs() {
        val game = town()
        live(game, 1.0) { GraphsWindow(game) {} }
    }

    @Test
    fun inspect() {
        val game = town()
        val tiles = tiles(game)
        live(game, 2.0) { turn ->
            val (x, y) = tiles[turn % tiles.size]
            key(x, y) { InspectPanel(game, x, y, {}, {}, {}, 400.dp, docked = true) }
        }
    }

    private companion object {
        const val PATIENCE = 20_000_000_000L
    }
}
