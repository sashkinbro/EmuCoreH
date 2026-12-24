package com.sbro.emucoreh.core

import com.sbro.emucoreh.data.SegaTouchLayouts
import org.junit.Assert.*
import org.junit.Test

class Model3PlatformControlsTest {
    @Test fun `Model 3 uses isolated controls without becoming a Mega Drive platform`() {
        assertTrue(EmulationPlatform.MODEL_3.usesPlatformTouchLayouts)
        assertFalse(EmulationPlatform.MODEL_3.isSega)
        assertEquals(2, EmulationPlatform.MODEL_3.coreId)
    }

    @Test fun `Model 3 has all six actions coin start and cabinet buttons`() {
        val platform = EmulationPlatform.MODEL_3
        assertEquals(setOf("dpad_up", "dpad_down", "dpad_left", "dpad_right", "a", "b", "x", "y",
            "l1", "r1", "l2", "r2", "select", "start", "l3", "r3"), SegaTouchLayouts.controlIds(platform))
        assertEquals(109, SegaTouchLayouts.keyCode(platform, "select"))
        assertEquals(106, SegaTouchLayouts.keyCode(platform, "l3"))
        assertEquals(107, SegaTouchLayouts.keyCode(platform, "r3"))
        assertEquals("A", SegaTouchLayouts.label(platform, "a"))
        assertEquals("L", SegaTouchLayouts.label(platform, "l1"))
        for (action in listOf("l2", "r2", "l3", "r3")) assertTrue(action, SegaControlProfiles.supports(platform, action))
    }
}
