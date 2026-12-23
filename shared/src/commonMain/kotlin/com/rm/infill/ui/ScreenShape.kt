package com.rm.infill.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class ScreenShape { Tall, Wide, Square }

/** How the screen is laid out, from the window's size. */
data class ScreenLayout(val shape: ScreenShape, val large: Boolean, val short: Boolean, val narrow: Boolean) {
    /** Square phones get smaller buttons and tighter bars. */
    val compact get() = shape == ScreenShape.Square && !large
}

fun screenLayout(width: Dp, height: Dp): ScreenLayout {
    val longSide = maxOf(width, height)
    val shortSide = minOf(width, height)
    val shape = when {
        shortSide <= 0.dp -> ScreenShape.Tall
        longSide / shortSide < SQUARE_RATIO && shortSide < LARGE_SHORT -> ScreenShape.Square
        width > height -> ScreenShape.Wide
        else -> ScreenShape.Tall
    }
    return ScreenLayout(shape, large = shortSide >= LARGE_SHORT, short = height < SHORT_HEIGHT, narrow = width < NARROW_WIDTH)
}

/** The widest a window gets, unless it asks for more. */
val WINDOW_WIDTH = 480.dp

/** The widest the menu gets in two columns, and the graphs with the chart beside their buttons. */
val MENU_WIDE = 560.dp
val GRAPHS_WIDE = 760.dp

/** Whether windows can sit docked beside the map, on a large screen this size. */
fun windowsDock(width: Dp, height: Dp): Boolean = width >= DOCK_FROM && height >= LARGE_SHORT

private val DOCK_FROM = 1100.dp

/** How wide a docked window is, and the space round it. */
val DOCK_WIDTH = 380.dp
val DOCK_GAP = 10.dp

/**
 * How high a docked window's content is shown: as high as it is, but kept at
 * the [last] height while it's shorter by no more than [slack], so the window
 * doesn't jump about as lines come and go. Never past [room]. In pixels.
 */
fun dockHeight(content: Int, last: Int, slack: Int, room: Int): Int =
    minOf(if (content < last && last - content <= slack) last else content, room)

/** The widest the tray gets, and on a large screen, where its tiles have their names. */
private val TRAY_WIDTH = 520.dp
private val TRAY_LARGE = 900.dp

fun trayWidth(large: Boolean): Dp = if (large) TRAY_LARGE else TRAY_WIDTH

/** The most of a large screen's height the tray takes with names on its tiles. */
const val TRAY_SHARE = 1f / 3

/**
 * The height there is for tiles with names, in pixels: what [share] of the
 * screen leaves under the tray's tabs and line, which take the [total] less
 * what's [left]. Pictures can have all that's left, so none are out of reach.
 */
fun namedRoom(share: Int, total: Int, left: Int): Int = (share - (total - left)).coerceIn(0, left)

/** The room the tools take down the side of a large screen. */
val RAIL_ROOM = 82.dp

/** Whether the widest tray, in the middle of [width] of map, stays clear of the tools down the side. */
fun trayClearsRail(width: Dp): Boolean = width >= TRAY_LARGE + RAIL_ROOM * 2

/** Tiles with names in a tray: how many go across, and how wide and high each is, in pixels. */
data class TrayTiles(val across: Int, val width: Int, val height: Int)

/**
 * How [count] tiles with names go in a tray [width] by [room], in pixels: in
 * the fewest rows, then as wide as that leaves them, between [least] and
 * [most]. [height] gives how high tiles of a width are, or null where a name
 * doesn't fit. Null if they can't all go in, and the tray shows only pictures.
 */
fun trayTiles(width: Int, room: Int, count: Int, gap: Int, least: Int, most: Int, height: (Int) -> Int?): TrayTiles? {
    if (count == 0) return null
    var best: TrayTiles? = null
    var fewest = Int.MAX_VALUE
    for (across in minOf(count, (width + gap) / (least + gap)) downTo 1) {
        val rows = (count + across - 1) / across
        if (rows > fewest) break
        val tile = minOf((width - gap * (across - 1)) / across, most)
        val high = height(tile) ?: continue
        if (rows * high + (rows - 1) * gap > room) continue
        fewest = rows
        best = TrayTiles(across, tile, high)
    }
    return best
}

/** How many columns a window can set its sections out in, when given [width]. */
fun windowColumns(width: Dp): Int = when {
    width >= THREE_COLUMNS_FROM -> 3
    width >= TWO_COLUMNS_FROM -> 2
    else -> 1
}

private val TWO_COLUMNS_FROM = 720.dp
private val THREE_COLUMNS_FROM = 1080.dp

/** The most columns any window has, the widest one gets and the space between two. */
const val MOST_COLUMNS = 3
val COLUMN_WIDTH = 400.dp
val COLUMN_GAP = 24.dp

/**
 * Splits blocks of the given [heights], in order, into level columns: the
 * tallest column as short as it can be, then the rest as even as they go.
 * Gives the first block of each column, with no column empty.
 */
fun splitColumns(heights: List<Int>, columns: Int, gap: Int): IntArray {
    val n = heights.size
    val k = columns.coerceIn(1, maxOf(1, n))
    if (k == 1) return intArrayOf(0)
    val sums = LongArray(n + 1)
    for (i in 0 until n) sums[i + 1] = sums[i] + heights[i] + gap
    fun height(from: Int, to: Int) = sums[to] - sums[from] - gap
    // The least tallest column for the first j blocks in c columns.
    var least = LongArray(n + 1) { if (it == 0) 0L else height(0, it) }
    for (c in 2..k) {
        val fewer = least
        least = LongArray(n + 1) { j -> (c - 1 until j).minOfOrNull { i -> maxOf(fewer[i], height(i, j)) } ?: Long.MAX_VALUE }
    }
    val tallest = least[n]
    // Then the least sum of squares with no column past that.
    var cost = DoubleArray(n + 1) { j -> if (j > 0 && height(0, j) <= tallest) height(0, j).toDouble().let { it * it } else Double.MAX_VALUE }
    val cuts = Array(k) { IntArray(n + 1) }
    for (c in 1 until k) {
        val fewer = cost
        cost = DoubleArray(n + 1) { Double.MAX_VALUE }
        for (j in c + 1..n) for (i in c until j) {
            val h = height(i, j)
            if (h > tallest || fewer[i] == Double.MAX_VALUE) continue
            val total = fewer[i] + h.toDouble() * h
            // On a tie the earlier columns are the taller ones.
            if (total <= cost[j]) {
                cost[j] = total
                cuts[c][j] = i
            }
        }
    }
    val starts = IntArray(k)
    var end = n
    for (c in k - 1 downTo 1) {
        starts[c] = cuts[c][end]
        end = starts[c]
    }
    return starts
}

/**
 * The split to show: the [last] one while it's still within [slack] of the
 * [best], so sections don't jump between columns as figures change.
 */
fun keepSplit(heights: List<Int>, last: IntArray?, best: IntArray, gap: Int, slack: Int): IntArray {
    if (last == null || last.size != best.size || last.last() >= heights.size) return best
    fun tallest(starts: IntArray) = starts.indices.maxOf { c ->
        val to = if (c + 1 < starts.size) starts[c + 1] else heights.size
        (starts[c] until to).sumOf { heights[it] + gap } - gap
    }
    return if (tallest(last) <= tallest(best) + slack) last else best
}

/** An era's things with their names, across a window with [room] for them: how wide each is and the space between. */
data class EraTiles(val width: Dp, val gap: Dp)

/** Wide enough for the longest word in either language, and closer together where that keeps [ERA_ACROSS] across. */
fun eraTiles(room: Dp): EraTiles {
    // A little under a share of the width, so rounding to whole pixels doesn't put the last on a row of its own.
    val width = ((room - 2.dp) / ERA_ACROSS).coerceAtMost(ERA_TILE)
    if (width < ERA_LEAST) return EraTiles(ERA_TILE, ERA_GAP)
    return EraTiles(width, ((room - 1.dp - width * ERA_ACROSS) / (ERA_ACROSS - 1)).coerceIn(0.dp, ERA_GAP))
}

private const val ERA_ACROSS = 4
private val ERA_TILE = 80.dp
private val ERA_LEAST = 77.dp
private val ERA_GAP = 8.dp

/** A window's margins, padding and title row, above and below what's in it. */
private val WINDOW_CHROME = 110.dp

/** The height of a column of [rows] buttons in a window, each [button] high with [gap] between. */
private fun buttonsHeight(rows: Int, button: Dp, gap: Dp) = WINDOW_CHROME + button * rows + gap * (rows - 1)

/** How the menu's buttons are set out: in one column or two, and [tight] for smaller ones. */
data class MenuShape(val columns: Int, val tight: Boolean)

/** Two columns when [buttons] in one don't fit the window's height and it's wide enough, smaller if two still don't. */
fun menuShape(width: Dp, height: Dp, buttons: Int): MenuShape {
    if (width < MENU_WIDE || height >= buttonsHeight(buttons, 48.dp, 8.dp)) return MenuShape(1, false)
    return MenuShape(2, tight = height < buttonsHeight((buttons + 1) / 2, 48.dp, 8.dp))
}

/** The graph goes beside its buttons in a window that's wider than high and too short for one above the other. */
fun graphBeside(width: Dp, height: Dp): Boolean = width > height && width >= MENU_WIDE && height < GRAPHS_STACKED

private val GRAPHS_STACKED = 620.dp

/** The graphs window: the chart beside its buttons or under them, how wide the window gets and how high the chart. */
data class GraphShape(val beside: Boolean, val window: Dp, val chart: Dp)

/** On a large screen the chart goes beside the buttons and takes the room, or under them when [docked]. */
fun graphShape(width: Dp, height: Dp, docked: Boolean = false): GraphShape = when {
    docked -> GraphShape(false, DOCK_WIDTH, (height * 0.3f).coerceIn(CHART_HEIGHT, 300.dp))
    width >= GRAPHS_LARGE_FROM && height >= GRAPHS_LARGE_HIGH -> GraphShape(true, GRAPHS_LARGE, (height * 0.5f).coerceIn(280.dp, 560.dp))
    graphBeside(width, height) -> GraphShape(true, GRAPHS_WIDE, CHART_HEIGHT)
    else -> GraphShape(false, WINDOW_WIDTH, CHART_HEIGHT)
}

private val GRAPHS_LARGE_FROM = 1000.dp
private val GRAPHS_LARGE_HIGH = 600.dp
private val GRAPHS_LARGE = 1100.dp
private val CHART_HEIGHT = 180.dp

/** On a phone on its side the first screen's title goes beside its buttons, which don't all fit under it. */
fun startBeside(width: Dp, height: Dp): Boolean = height < SHORT_HEIGHT && width >= START_BESIDE_WIDTH

private val START_BESIDE_WIDTH = 640.dp

/**
 * Where a chart's label starts, in pixels: [pad] to the right of its line at [x],
 * or to the left of it where [label] wide doesn't fit on the right of a chart [width] wide.
 */
fun chartLabelX(x: Float, label: Float, width: Float, pad: Float): Float =
    if (x + pad + label <= width) x + pad else (x - pad - label).coerceAtLeast(0f)

/** The squarest ordinary phone is past 1.9 and the square ones are under 1.2. */
private const val SQUARE_RATIO = 1.4f

/** A phone on its side: the tool rail needs its smaller buttons to fit. */
private val SHORT_HEIGHT = 480.dp

/** An upright phone too narrow for the full size toolbar with undo and redo on it. */
private val NARROW_WIDTH = 420.dp

/** A tablet, the same line as Android's sw600dp. */
private val LARGE_SHORT = 600.dp
