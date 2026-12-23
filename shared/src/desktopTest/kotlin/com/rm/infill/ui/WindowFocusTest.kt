package com.rm.infill.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
    private inner class Play(keyed: Boolean, buttons: List<String> = listOf("one", "two"), columns: Int = 1, private val docks: Boolean = false, private val firstAtEnd: Boolean = false) {
        private var open by mutableStateOf(false)
        private var over by mutableStateOf(false)
        private var clicked: String? = null
        private var gone by mutableStateOf<String?>(null)

        // Docked beside the map, or wide over it.
        private var docked by mutableStateOf(true)
        private var keysIn = false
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
                        val dock = if (docks) Dock(docked, true, { false }, { keysIn = it }) { clicked = "switch" } else null
                        if (open) CompositionLocalProvider(LocalDock provides dock) { WindowFrame("Window", { clicked = "close" }, help = "money", columns = columns) {
                            for (b in buttons) if (b != gone) {
                                Box(Modifier.padding(start = if (firstAtEnd && b == buttons[0]) 300.dp else 0.dp).size(40.dp).clickable { clicked = b })
                            }
                        } }
                        if (docks) Box(Modifier.size(40.dp).clickable { clicked = "bar" })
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

        /** Takes a button away, as a bond that can't be sold any more is. */
        fun take(button: String) {
            gone = button
            frames()
        }

        fun goWide() {
            docked = false
            frames()
        }

        fun keysInPanel() = keysIn

        fun focusBehind() {
            input.requestInputMode(InputMode.Keyboard)
            behind.requestFocus()
            frames()
        }

        fun touch() {
            input.requestInputMode(InputMode.Touch)
            frames()
        }

        fun key(k: Key, shift: Boolean = false) {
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

    private fun play(keyed: Boolean, buttons: List<String> = listOf("one", "two"), columns: Int = 1, docks: Boolean = false, firstAtEnd: Boolean = false, test: Play.() -> Unit) {
        WindowTab.appFocused = false
        val p = Play(keyed, buttons, columns, docks, firstAtEnd)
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

    // The scene is 800 wide, so four even buttons go two to a column.
    @Test
    fun tabGoesDownOneColumnThenTheNext() = play(keyed = true, buttons = listOf("one", "two", "three", "four"), columns = 2) {
        open()
        for (b in listOf("one", "two", "three", "four")) {
            assertEquals(b, at())
            tab()
        }
        assertEquals("help", at())
    }

    @Test
    fun arrowsMoveAcrossColumns() = play(keyed = true, buttons = listOf("one", "two", "three", "four"), columns = 2) {
        open()
        assertEquals("one", at())
        move(FocusDirection.Right)
        assertEquals("three", at())
        move(FocusDirection.Down)
        assertEquals("four", at())
        move(FocusDirection.Left)
        assertEquals("two", at())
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

    @Test
    fun aDockedWindowLeavesTheKeysAndTabGoesInAndOut() = play(keyed = true, docks = true) {
        focusBehind()
        open()
        assertEquals("behind", at())
        assertFalse(keysInPanel())
        for (b in listOf("help", "switch", "close", "one", "two")) {
            tab()
            assertEquals(b, at())
            assertTrue(keysInPanel())
        }
        tab()
        assertEquals("bar", at())
        assertFalse(keysInPanel())
        tab(shift = true)
        assertEquals("two", at())
        repeat(5) { tab(shift = true) }
        assertEquals("behind", at())
        assertFalse(keysInPanel())
    }

    // As the budget's "Sell a bond" does once the town can't sell another.
    @Test
    fun aButtonThatGoesLeavesTheKeysInItsWindow() {
        for (wide in listOf(false, true)) play(keyed = true, docks = true) {
            focusBehind()
            open()
            if (wide) goWide() else repeat(4) { tab() }
            assertEquals("one", at())
            take("one")
            assertTrue(keysInPanel() || wide)
            // One Enter too many presses nothing.
            assertEquals(null, at())
            // Tab and the arrows go on from there.
            if (wide) tab() else key(Key.DirectionDown)
            assertEquals("two", at())
            tab(shift = true)
            assertEquals("close", at())
        }
    }

    @Test
    fun openedWideADockedWindowHoldsTheKeys() = play(keyed = true, docks = true) {
        focusBehind()
        open()
        goWide()
        assertEquals("one", at())
        tab()
        tab()
        assertEquals("help", at())
        repeat(4) {
            tab()
            assertFalse(at() in listOf("behind", "bar", null))
        }
    }

    // As the budget's tax buttons are, at the far end of their row over a button that starts at the near end.
    @Test
    fun theKeysStartOnTheFirstButtonInReadingOrder() {
        for (keyed in listOf(true, false)) play(keyed, firstAtEnd = true) {
            if (!keyed) touch()
            open()
            if (!keyed) tab()
            assertEquals("one", at(), "keyed $keyed")
            tab()
            assertEquals("two", at())
        }
    }

    @Test
    fun aWindowWithNoButtonsStartsInItsTitle() = play(keyed = true, buttons = emptyList()) {
        open()
        assertEquals("help", at())
    }
}
