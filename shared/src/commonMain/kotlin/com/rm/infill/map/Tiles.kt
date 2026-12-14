package com.rm.infill.map

/**
 * A few map tiles, each once, kept between frames so filling it again
 * doesn't allocate: the crossings road traffic waits short of, say. Looked
 * through in order, as it only ever holds a handful.
 */
internal class Tiles {
    private var items = IntArray(16)
    var size = 0
        private set

    fun clear() {
        size = 0
    }

    fun add(tile: Int) {
        if (tile in this) return
        if (size == items.size) items = items.copyOf(size * 2)
        items[size++] = tile
    }

    operator fun get(k: Int) = items[k]

    operator fun contains(tile: Int): Boolean {
        for (k in 0 until size) if (items[k] == tile) return true
        return false
    }

    fun isEmpty() = size == 0
    fun isNotEmpty() = size > 0
}
