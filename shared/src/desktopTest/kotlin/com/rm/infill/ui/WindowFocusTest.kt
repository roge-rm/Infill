package com.rm.infill.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.scene.ComposeScene
import androidx.compose.ui.unit.dp
import com.rm.infill.ui.theme.InfillTheme
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The keys in a window, drawn off screen over a button behind it. What has the keys is found by pressing Enter. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class WindowFocusTest {
    private inner class Play(keyed: Boolean, buttons: List<String> = listOf("one", "two")) {
        private var open by mutableStateOf(false)
        private var over by mutableStateOf(false)
        private var clicked: String? = null
        private val behind = FocusRequester()
        private lateinit var focus: FocusManager
        private lateinit var input: InputModeManager
        private var time = 0L

        // Work waits its turn, as on a real screen's thread, so effects run once the frame's laid out.
        private val queue = ArrayDeque<Runnable>()
        private val turns = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                queue += block
            }
        }

        private val scene = ImageComposeScene(800, 600, coroutineContext = turns) {
            focus = LocalFocusManager.current
            input = LocalInputModeManager.current
            InfillTheme(dark = true) {
                CompositionLocalProvider(LocalHelp provides { clicked = "help" }, LocalKeyboardPlay provides keyed) {
                    // The app's own handling of Tab, as in App.kt.
                    Box(
                        Modifier.fillMaxSize()
                            .onFocusChanged { WindowTab.appFocused = it.hasFocus }
                            .onPreviewKeyEvent { it.key == Key.Tab && it.type == KeyEventType.KeyDown && WindowTab.press() },
                    ) {
                        Box(Modifier.size(40.dp).focusRequester(behind).clickable { clicked = "behind" })
                        if (open) WindowFrame("Window", { clicked = "close" }, help = "money") {
                            for (b in buttons) Box(Modifier.size(40.dp).clickable { clicked = b })
                        }
                        if (over) WindowFrame("Over", { clicked = "over close" }) {
                            Box(Modifier.size(40.dp).clickable { clicked = "over" })
                        }
                    }
                }
            }
        }

        fun frames() = repeat(4) {
            time += 16_000_000
            scene.render(time).close()
            while (queue.isNotEmpty()) queue.removeFirst().run()
        }

        fun open() {
            open = true
            frames()
        }

        fun openOver() {
            over = true
            frames()
        }

        // The scene keeps these to itself: what the platform calls as its window loses and gets the keys.
        private fun inside(name: String): Any =
            ImageComposeScene::class.java.getDeclaredField(name).apply { isAccessible = true }.get(scene)

        private val sceneFocus = (inside("scene") as ComposeScene).focusManager

        private fun windowFocused(on: Boolean) {
            inside("_windowInfo").let { info ->
                info.javaClass.getMethod("setWindowFocused", Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(info, on)
            }
        }

        /** To another app and back. Where [takes] is set the platform gives the keys to the first thing that can have them on the way back. */
        fun switchAway(takes: Boolean) {
            sceneFocus.releaseFocus()
            windowFocused(false)
            frames()
            assertFalse(WindowTab.appFocused)
            windowFocused(true)
            if (takes) sceneFocus.takeFocus(FocusDirection.Next)
            frames()
        }

        fun focusBehind() {
            input.requestInputMode(InputMode.Keyboard)
            behind.requestFocus()
            frames()
        }

        fun touch() {
            input.requestInputMode(InputMode.Touch)
            frames()
        }

        private fun key(k: Key, shift: Boolean = false) {
            scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown, isShiftPressed = shift))
            scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp, isShiftPressed = shift))
            frames()
        }

        fun tab(shift: Boolean = false) = key(Key.Tab, shift)

        fun move(way: FocusDirection) {
            focus.moveFocus(way)
            frames()
        }

        /** The button with the keys, or null if none has them. */
        fun at(): String? {
            clicked = null
            key(Key.Enter)
            return clicked
        }

        fun close() {
            scene.close()
            WindowTab.appFocused = false
        }
    }

    private fun play(keyed: Boolean, buttons: List<String> = listOf("one", "two"), test: Play.() -> Unit) {
        WindowTab.appFocused = false
        val p = Play(keyed, buttons)
        try {
            p.frames()
            p.test()
        } finally {
            p.close()
        }
    }

    @Test
    fun tabGoesRoundTheWindowBothWays() = play(keyed = true) {
        open()
        assertEquals("one", at())
        tab()
        assertEquals("two", at())
        tab()
        assertEquals("help", at())
        tab(shift = true)
        assertEquals("two", at())
        tab()
        tab()
        assertEquals("close", at())
        tab(shift = true)
        tab(shift = true)
        assertEquals("two", at())
    }

    @Test
    fun firstTabGoesIntoAWindowOpenedByMouse() = play(keyed = false) {
        touch()
        open()
        // The keys wait in the window, on no button.
        assertTrue(WindowTab.appFocused)
        assertEquals(null, at())
        tab()
        assertEquals("one", at())
        // And they don't go back to where they waited.
        tab(shift = true)
        tab(shift = true)
        assertEquals("help", at())
        tab(shift = true)
        assertEquals("two", at())
    }

    @Test
    fun firstTabLeavesTheButtonBehind() = play(keyed = false) {
        focusBehind()
        open()
        assertEquals("behind", at())
        tab()
        assertEquals("one", at())
        tab(shift = true)
        tab(shift = true)
        tab(shift = true)
        assertEquals("two", at())
    }

    @Test
    fun firstTabGoesToTheTitleWithNothingElseToPress() = play(keyed = false, buttons = emptyList()) {
        touch()
        open()
        assertTrue(WindowTab.appFocused)
        tab()
        assertEquals("help", at())
        tab()
        assertEquals("close", at())
        tab()
        assertEquals("help", at())
    }

    @Test
    fun firstTabGoesIntoTheWindowAfterAnotherApp() {
        for (takes in listOf(false, true)) for (shift in listOf(false, true)) play(keyed = false) {
            touch()
            open()
            switchAway(takes)
            // Twice over, and still no button in the window has the keys.
            switchAway(takes)
            assertEquals(if (takes) "behind" else null, at(), "takes $takes")
            tab(shift)
            assertEquals("one", at(), "takes $takes, shift $shift")
            repeat(4) {
                move(FocusDirection.Up)
                val now = at()
                assertFalse(now == null || now == "behind", "up $it: $now")
            }
            switchAway(takes)
            tab()
            assertEquals("one", at(), "from a button, takes $takes")
            tab()
            assertEquals("two", at())
            tab(shift = true)
            tab(shift = true)
            assertEquals("close", at())
        }
    }

    @Test
    fun firstTabGoesIntoTheTopWindowAfterAnotherApp() {
        for (takes in listOf(false, true)) play(keyed = false) {
            touch()
            open()
            openOver()
            switchAway(takes)
            assertEquals(if (takes) "behind" else null, at(), "takes $takes")
            tab()
            assertEquals("over", at(), "takes $takes")
        }
    }

    @Test
    fun goingUpAlwaysLandsOnAButton() {
        for (keyed in listOf(true, false)) play(keyed) {
            if (!keyed) touch()
            open()
            if (!keyed) tab()
            assertEquals("one", at())
            repeat(4) {
                move(FocusDirection.Up)
                val now = at()
                assertFalse(now == null || now == "behind", "up $it, keyed $keyed: $now")
            }
        }
    }
}
