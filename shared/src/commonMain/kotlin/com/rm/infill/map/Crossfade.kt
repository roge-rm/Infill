package com.rm.infill.map

/**
 * What one level of the map shows, as a bake spec ([MapRenderer.specOf]), and
 * the spec it's fading from over [seconds] of real time. The old spec is drawn
 * under the new one, which rises from clear to solid.
 *
 * A switch that comes mid-fade goes on from what's showing: the new spec takes
 * the old one's place on top at the alpha it had reached, and a switch back to
 * the spec underneath turns the fade round. So nothing jumps more than the
 * difference between two specs in a row.
 */
internal class Crossfade(private val seconds: Double) {
    /** The spec on top, -1 until there is one. */
    var shown = -1
        private set

    /** The spec underneath while fading, else -1. */
    var from = -1
        private set

    private var start = 0.0

    /** How far the top spec has risen at [now], 0 to 1; 1 when there's no fade. */
    fun progress(now: Double): Float =
        if (from < 0) 1f else ((now - start) / seconds).toFloat().coerceIn(0f, 1f)

    /** Whether the fade is still running at [now]. Ends it once it has run its time. */
    fun fading(now: Double): Boolean {
        if (from >= 0 && now - start >= seconds) from = -1
        return from >= 0
    }

    /** Shows [spec], fading from what's showing if [fade], or straight away. */
    fun switchTo(spec: Int, now: Double, fade: Boolean) {
        if (spec == shown) return
        if (shown < 0 || !fade) {
            shown = spec
            from = -1
            return
        }
        if (fading(now)) {
            if (spec == from) {
                // Back to the one underneath: the same mix, now rising the other way.
                val t = progress(now)
                from = shown
                start = now - (1.0 - t) * seconds
            }
            // Otherwise the new one takes the top's place and its alpha.
        } else {
            from = shown
            start = now
        }
        shown = spec
    }
}
