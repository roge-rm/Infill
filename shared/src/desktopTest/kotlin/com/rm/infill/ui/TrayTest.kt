package com.rm.infill.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.rm.infill.ui.theme.InfillTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** How high a tray of tiles goes, drawn at the bottom of a screen 600 high and pressed. */
@OptIn(ExperimentalComposeUiApi::class)
class TrayTest {
    private class Tray(count: Int, share: Int?) {
        var high = 0
        var chosen: Int? = null
        private var time = 0L

        val scene = ImageComposeScene(WIDTH, 600) {
            InfillTheme(dark = true) {
                CompositionLocalProvider(LocalTrayRoom provides share?.dp) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                        val choices = List(count) { Choice(it, "A long name for $it", ChoiceIcon()) }
                        ChoiceTray(null, choices, -1, { chosen = it }, false, {}, Modifier.widthIn(max = WIDTH.dp).onSizeChanged { high = it.height })
                    }
                }
            }
        }

        fun frames() = repeat(4) {
            time += 16_000_000
            scene.render(time).close()
        }

        /** Presses the first tile of the bottom row in sight. */
        fun pressBottom(): Int? {
            val at = Offset(20f, 580f)
            chosen = null
            scene.sendPointerEvent(PointerEventType.Move, at)
            scene.sendPointerEvent(PointerEventType.Press, at)
            scene.sendPointerEvent(PointerEventType.Release, at)
            frames()
            return chosen
        }

        fun scroll() {
            repeat(20) { scene.sendPointerEvent(PointerEventType.Scroll, Offset(200f, 500f), scrollDelta = Offset(0f, 10f)) }
            repeat(10) { frames() }
        }
    }

    private fun tray(count: Int, share: Int?, test: Tray.() -> Unit) = Tray(count, share).run {
        try {
            frames()
            test()
        } finally {
            scene.close()
        }
    }

    @Test
    fun namesStayWithinTheirShare() = tray(6, 200) { assertTrue(high in 60..200, "$high") }

    @Test
    fun picturesPastTheShareAreAllInSight() = tray(40, 200) {
        assertTrue(high in 201..560, "$high")
        // The last row starts with a multiple of how many go across.
        assertEquals(40 - 40 % ACROSS, pressBottom()!! + if (40 % ACROSS == 0) ACROSS else 0)
    }

    @Test
    fun aTrayTallerThanTheScreenScrolls() = tray(120, 200) {
        assertEquals(600, high)
        val before = pressBottom()
        scroll()
        val after = pressBottom()
        assertTrue(after != null && after >= 120 - ACROSS && after > (before ?: 0), "$before $after")
    }

    private companion object {
        const val WIDTH = 400
        const val ACROSS = 7
    }
}
