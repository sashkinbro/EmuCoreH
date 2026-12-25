package com.sbro.emucoreh.core

import com.sbro.emucoreh.core.DisplayModeMatch.Mode
import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayModeMatchTest {
    private val tablet = listOf(Mode(1, 120.00001f), Mode(2, 144.00002f), Mode(3, 90f), Mode(4, 60.000004f), Mode(5, 30f))

    @Test fun takesTheFastestMultiple() {
        assertEquals(1, DisplayModeMatch.pick(60f, tablet))
        assertEquals(1, DisplayModeMatch.pick(59.92f, tablet))
        assertEquals(2, DisplayModeMatch.pick(72f, tablet))
    }

    @Test fun leavesTheChoiceWhereNothingFits() {
        assertEquals(0, DisplayModeMatch.pick(50f, tablet))
        assertEquals(0, DisplayModeMatch.pick(57.52f, tablet))
    }

    @Test fun palFitsA100HzPanel() {
        assertEquals(7, DisplayModeMatch.pick(49.7f, listOf(Mode(6, 60f), Mode(7, 100f))))
        assertEquals(7, DisplayModeMatch.pick(50f, listOf(Mode(6, 60f), Mode(7, 100f))))
    }

    @Test fun nothingToChooseOrNoGame() {
        assertEquals(0, DisplayModeMatch.pick(60f, listOf(Mode(1, 60f))))
        assertEquals(0, DisplayModeMatch.pick(0f, tablet))
        assertEquals(0, DisplayModeMatch.pick(Float.NaN, tablet))
    }
}
