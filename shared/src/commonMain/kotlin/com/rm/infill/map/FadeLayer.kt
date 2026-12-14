package com.rm.infill.map

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * A layer over the whole screen for crossfading two pictures with see-through
 * parts: the old one drawn into it at 1 - t and the new one added at t with
 * [androidx.compose.ui.graphics.BlendMode.Plus], so what both have stays as
 * strong as either, and the layer laid over the screen at the alpha both are
 * drawn at. Kept from frame to frame so a fade allocates nothing.
 */
internal class FadeLayer {
    private val paint = Paint()
    private var bounds = Rect.Zero

    fun begin(scope: DrawScope, alpha: Float) {
        if (bounds.width != scope.size.width || bounds.height != scope.size.height) bounds = Rect(0f, 0f, scope.size.width, scope.size.height)
        paint.alpha = alpha
        scope.drawContext.canvas.saveLayer(bounds, paint)
    }

    fun end(scope: DrawScope) = scope.drawContext.canvas.restore()
}
