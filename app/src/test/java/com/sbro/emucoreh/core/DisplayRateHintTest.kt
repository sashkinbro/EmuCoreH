package com.sbro.emucoreh.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DisplayRateHintTest {
    private val second = 1_000_000_000L

    @Test fun announcesAStableRateOnce() {
        val hint = DisplayRateHint()
        assertNull(hint.update(59.94, 59.92, 1.0, 0))
        assertNull(hint.update(59.94, 60.0, 1.0, second / 2))
        assertEquals(59.94, hint.update(59.94, 59.92, 1.0, second)!!, 0.0)
        assertNull(hint.update(59.94, 60.0, 1.0, 5 * second))
    }

    @Test fun slowScenesKeepTheConsoleRate() {
        val hint = DisplayRateHint()
        for (frame in 0..60) hint.update(59.94, 59.94, 1.0, frame * second / 60)
        for (frame in 0..120) assertNull(hint.update(59.94, if (frame % 2 == 0) 29.97 else 19.98, 1.0, (2 + frame) * second))
    }

    @Test fun palAndAChosenSpeedAreAnnounced() {
        val hint = DisplayRateHint()
        hint.update(50.0, 50.0, 1.0, 0)
        assertEquals(50.0, hint.update(50.0, 50.0, 1.0, second)!!, 0.0)
        assertNull(hint.update(50.0, 50.0, 1.2, 2 * second))
        assertEquals(60.0, hint.update(50.0, 50.0, 1.2, 3 * second)!!, 1e-9)
    }

    @Test fun aWrongReportedRateGivesWayToTheMeasuredOne() {
        assertEquals(57.5, DisplayRateHint.contentRate(50.0, 57.5), 0.0)
        assertNull(DisplayRateHint().update(0.0, Double.NaN, 1.0, 0))
    }

    @Test fun shortChangesAreIgnored() {
        val hint = DisplayRateHint()
        hint.update(59.94, 59.94, 1.0, 0)
        hint.update(59.94, 59.94, 1.0, second)
        assertNull(hint.update(50.0, 50.0, 1.0, 2 * second))
        assertNull(hint.update(59.94, 59.94, 1.0, 2 * second + second / 2))
        assertNull(hint.update(59.94, 59.94, 1.0, 9 * second))
    }
}
