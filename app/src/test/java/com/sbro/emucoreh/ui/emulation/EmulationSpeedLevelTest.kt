package com.sbro.emucoreh.ui.emulation

import com.sbro.emucoreh.ui.emulation.EmulationSpeedLevel.Fast
import com.sbro.emucoreh.ui.emulation.EmulationSpeedLevel.Full
import com.sbro.emucoreh.ui.emulation.EmulationSpeedLevel.Low
import com.sbro.emucoreh.ui.emulation.EmulationSpeedLevel.Reduced
import com.sbro.emucoreh.ui.emulation.EmulationSpeedLevel.Turbo
import org.junit.Assert.assertEquals
import org.junit.Test

class EmulationSpeedLevelTest {
    private fun levels(vararg fps: Float, target: Float = 60f): List<EmulationSpeedLevel> {
        var level = Full
        return fps.map { rate ->
            level = emulationSpeedLevel(rate * 100f / target, "FPS:$rate | Speed:100.0% | Target:$target", level)
            level
        }
    }

    @Test fun lostFramesCountAtBothRates() {
        for (rate in listOf(50f, 60f)) {
            assertEquals(Full, levels(rate - 1f, target = rate).last())
            assertEquals(Full, levels(rate - 2.8f, target = rate).last())
            assertEquals(Reduced, levels(rate - 3.2f, target = rate).last())
            assertEquals(Reduced, levels(rate - 4.8f, target = rate).last())
            assertEquals(Low, levels(rate - 5.2f, target = rate).last())
            assertEquals(Full, levels(rate + 1f, target = rate).last())
            assertEquals(Fast, levels(rate + 4f, target = rate).last())
            assertEquals(Turbo, levels(rate * 2f, target = rate).last())
        }
    }

    @Test fun theLevelDoesNotFlickerAroundALimit() {
        assertEquals(listOf(Reduced, Reduced, Reduced, Full), levels(56.8f, 57.2f, 57.8f, 58.2f))
        assertEquals(listOf(Low, Low, Reduced, Reduced), levels(54.8f, 55.8f, 56.2f, 55.2f))
    }

    @Test fun aStoppedGameKeepsItsLevel() = assertEquals(Reduced, emulationSpeedLevel(0f, "", Reduced))
}
