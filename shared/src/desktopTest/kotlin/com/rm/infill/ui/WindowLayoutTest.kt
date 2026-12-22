package com.rm.infill.ui

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WindowLayoutTest {
    @Test
    fun menuTakesTwoColumnsWhenOneDoesNotFit() {
        assertEquals(MenuShape(2, tight = true), menuShape(860.dp, 390.dp, 11))
        assertEquals(MenuShape(2, tight = false), menuShape(620.dp, 540.dp, 11))
        assertEquals(MenuShape(1, tight = false), menuShape(400.dp, 860.dp, 11))
        assertEquals(MenuShape(1, tight = false), menuShape(1280.dp, 800.dp, 11))
        assertEquals(MenuShape(1, tight = false), menuShape(1920.dp, 1080.dp, 11))
    }

    @Test
    fun graphGoesBesideItsButtonsInAShortWideWindow() {
        assertTrue(graphBeside(860.dp, 390.dp))
        assertTrue(graphBeside(620.dp, 540.dp))
        assertFalse(graphBeside(400.dp, 860.dp))
        assertFalse(graphBeside(1280.dp, 800.dp))
        assertFalse(graphBeside(1920.dp, 1080.dp))
    }

    @Test
    fun firstScreenPutsItsTitleBesideTheButtonsOnAPhoneOnItsSide() {
        assertTrue(startBeside(860.dp, 390.dp))
        assertFalse(startBeside(620.dp, 540.dp))
        assertFalse(startBeside(400.dp, 860.dp))
    }

    @Test
    fun chartLabelGoesLeftWhereThereIsNoRoomOnTheRight() {
        assertEquals(103f, chartLabelX(x = 100f, label = 40f, width = 300f, pad = 3f))
        assertEquals(247f, chartLabelX(x = 290f, label = 40f, width = 300f, pad = 3f))
        assertEquals(0f, chartLabelX(x = 20f, label = 40f, width = 50f, pad = 3f))
    }
}
