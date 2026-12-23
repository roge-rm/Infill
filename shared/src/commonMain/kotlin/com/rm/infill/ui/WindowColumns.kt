package com.rm.infill.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A block that takes the whole width of a window's columns, with what's before and after it split on their own. */
fun Modifier.spanColumns(): Modifier = then(Spanning)

private object Spanning : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = Spanning
}

/** The width in pixels a window has been given, read as its columns are measured. */
internal class GivenWidth {
    var px = 0
}

/**
 * A window's content in columns: each thing [content] emits is a block, and
 * blocks go down one column and then the next, [gap] apart, none split. The
 * window is only as wide as the columns it has blocks for, at most [most].
 */
@Composable
internal fun WindowColumns(most: Int, gap: Dp, minHeight: Dp, given: GivenWidth, content: @Composable () -> Unit) {
    val policy = remember(most, gap, minHeight, given) { ColumnsPolicy(most, gap, minHeight, given) }
    Layout(content, measurePolicy = policy)
}

/** How far a kept split can be from the most level one. */
private val SPLIT_SLACK = 48.dp

private class ColumnsPolicy(private val most: Int, private val gap: Dp, private val minHeight: Dp, private val given: GivenWidth) : MeasurePolicy {
    // The last split of each run of blocks.
    private val kept = ArrayList<IntArray>()

    private fun Density.count(blocks: List<IntrinsicMeasurable>): Int {
        var run = 0
        var longest = 1
        for (b in blocks) {
            run = if (b.parentData === Spanning) 0 else run + 1
            longest = maxOf(longest, run)
        }
        return minOf(windowColumns(given.px.toDp()), most, longest)
    }

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int {
        return widthOf(count(measurables))
    }

    // One column is as wide as a window without columns, less its padding.
    private fun Density.widthOf(n: Int): Int =
        if (n == 1) (WINDOW_WIDTH - 32.dp).roundToPx() else n * COLUMN_WIDTH.roundToPx() + (n - 1) * COLUMN_GAP.roundToPx()

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val n = count(measurables)
        // Asked how high it would be, it can be given no width.
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else widthOf(n)
        val between = COLUMN_GAP.roundToPx()
        val column = if (n == 1) width else minOf((width - (n - 1) * between) / n, COLUMN_WIDTH.roundToPx())
        val space = gap.roundToPx()
        val placeables = measurables.map {
            val w = if (it.parentData === Spanning) width else column
            it.measure(Constraints(minWidth = 0, maxWidth = w))
        }
        val x = IntArray(placeables.size)
        val y = IntArray(placeables.size)
        var top = 0
        var i = 0
        var run = 0
        while (i < placeables.size) {
            if (measurables[i].parentData === Spanning) {
                y[i] = top
                top += placeables[i].height + space
                i++
                continue
            }
            var end = i
            while (end < placeables.size && measurables[end].parentData !== Spanning) end++
            val heights = (i until end).map { placeables[it].height }
            var starts = splitColumns(heights, n, space)
            if (run < kept.size) {
                starts = keepSplit(heights, kept[run], starts, space, SPLIT_SLACK.roundToPx())
                kept[run] = starts
            } else {
                kept += starts
            }
            run++
            var bottom = top
            for (c in starts.indices) {
                var at = top
                val to = if (c + 1 < starts.size) starts[c + 1] else heights.size
                for (k in starts[c] until to) {
                    x[i + k] = c * (column + between)
                    y[i + k] = at
                    at += heights[k] + space
                }
                bottom = maxOf(bottom, at)
            }
            top = bottom
            i = end
        }
        val height = maxOf(top - space, minHeight.roundToPx(), 0)
        // Placed in the order given, which is the order Tab takes them.
        return layout(width, constraints.constrainHeight(height)) {
            for (k in placeables.indices) placeables[k].place(x[k], y[k])
        }
    }
}
