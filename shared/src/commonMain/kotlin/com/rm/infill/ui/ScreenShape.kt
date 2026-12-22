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
