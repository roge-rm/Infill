package com.rm.infill.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The windows that can sit docked beside the map on a large screen. */
enum class SidePanel { Budget, Graphs, People, Opinion, Demand }

/**
 * Which of the dockable windows are open, and the tile being inspected. Where
 * windows dock there's one of them at a time, Inspect counted. On smaller
 * screens they open over one another and over Inspect.
 */
@Stable
class SidePanels {
    /** The windows open, the last one opened at the end. */
    var open by mutableStateOf(emptySet<SidePanel>())
        private set
    var inspected by mutableStateOf<Pair<Int, Int>?>(null)

    /** The one that takes the keys as it opens, as they were in the panel it took the place of. */
    private var withKeys: SidePanel? = null

    /** Whether the panel that's opened takes the keys, asked once. */
    fun takeKeys(): Boolean = (withKeys != null && withKeys in open).also { withKeys = null }

    fun show(p: SidePanel, docks: Boolean, keys: Boolean = false) {
        withKeys = p.takeIf { keys }
        if (docks) {
            inspected = null
            open = setOf(p)
        } else {
            open = open - p + p
        }
    }

    fun close(p: SidePanel) {
        open = open - p
    }

    fun closeAll() {
        open = emptySet()
    }

    fun inspect(x: Int, y: Int, docks: Boolean) {
        if (docks) open = emptySet()
        inspected = x to y
    }

    /** Down to the last one opened, when the screen grows to where they dock. */
    fun settle() {
        if (open.size > 1) open = setOf(open.last())
        if (open.isNotEmpty()) inspected = null
    }
}

/**
 * How a dockable window sits on a large screen: [docked] beside the map, on
 * the starting side if [atStart], or wide over it, with a button in its title
 * to switch. [onKeys] hears when the keys go into it or leave while docked.
 */
@Stable
class Dock(val docked: Boolean, val atStart: Boolean, val takeKeys: () -> Boolean, val onKeys: (Boolean) -> Unit, val onSwitch: () -> Unit)

/** Null where windows don't dock. */
val LocalDock = compositionLocalOf<Dock?> { null }
