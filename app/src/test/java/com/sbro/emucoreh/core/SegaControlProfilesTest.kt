package com.sbro.emucoreh.core

import org.junit.Assert.*
import org.junit.Test

class SegaControlProfilesTest {
    @Test fun model3AnalogDirectionsCanBeBoundWithoutAddingDefaultsOrFlycastActions() {
        val directions = listOf("left_stick_up", "left_stick_down", "left_stick_left", "left_stick_right",
            "right_stick_up", "right_stick_down", "right_stick_left", "right_stick_right")
        for (action in directions) {
            assertTrue("Model3 supports $action", SegaControlProfiles.supports(EmulationPlatform.MODEL_3, action))
            assertNull(defaultButton(EmulationPlatform.MODEL_3, action))
            for (platform in EmulationPlatform.entries.filter { it.isSega }) {
                assertFalse(SegaControlProfiles.supports(platform, action))
            }
        }
        for (action in listOf("gun_trigger", "gun_reload", "pressure", "left_input_toggle")) {
            assertFalse(SegaControlProfiles.supports(EmulationPlatform.MODEL_3, action))
        }
    }

    @Test fun genesisHasSixButtonsAndModeButNoAnalogOrArcadeControls() {
        for (action in listOf("cross", "circle", "square", "triangle", "l1", "r1", "select", "start")) {
            assertNotNull(action, defaultButton(EmulationPlatform.GENESIS, action))
        }
        assertFalse(SegaControlProfiles.supports(EmulationPlatform.GENESIS, "l2"))
        assertFalse(SegaControlProfiles.supports(EmulationPlatform.GENESIS, "coin"))
        assertFalse(SegaControlProfiles.supports(EmulationPlatform.GENESIS, "right_stick_up"))
    }
    @Test fun handheldAndEightBitPadsOnlyHaveTheirPhysicalButtons() {
        for (platform in listOf(EmulationPlatform.MASTER_SYSTEM, EmulationPlatform.GAME_GEAR, EmulationPlatform.SG_1000)) {
            for (action in listOf("cross", "circle")) assertNotNull(action, defaultButton(platform, action))
            for (action in listOf("square", "select")) assertNull(action, defaultButton(platform, action))
        }
        assertTrue(SegaControlProfiles.supports(EmulationPlatform.MASTER_SYSTEM, "start"))
        assertTrue(SegaControlProfiles.supports(EmulationPlatform.GAME_GEAR, "start"))
        assertFalse(SegaControlProfiles.supports(EmulationPlatform.SG_1000, "start"))
    }
    @Test fun customBindingsTakeTheButtonFromItsDefault() {
        GamepadManager.setPlatform(EmulationPlatform.GENESIS)
        try {
            fun action(key: Int, bindings: Map<String, Int>) = GamepadManager.resolveMappedActionIdForKeyCode(key, bindings)
            val custom = mapOf("cross" to 103)
            assertEquals("cross", action(103, custom))
            assertNull(action(96, custom))
            assertEquals("circle", action(97, custom))
            assertEquals("r1", action(103, emptyMap()))
            // Not on this pad, so neither the key nor the trigger does anything.
            assertNull(action(104, emptyMap()))
            assertNull(GamepadManager.resolveMappedActionIdForTriggerAxis("l2", emptyMap()))
        } finally {
            GamepadManager.setPlatform(EmulationPlatform.DREAMCAST)
        }
    }
    @Test fun directionsNeedMoreThanHalfAPushAndAllowDiagonals() {
        val keys = listOf(19, 20, 21, 22)
        fun directions(x: Float, y: Float) = keys.filter { pointsTo(it, x, y) }
        assertEquals(listOf(19, 21), directions(-1f, -1f))
        assertEquals(emptyList<Int>(), directions(0f, 0f))
        assertEquals(emptyList<Int>(), directions(0.5f, -0.5f))
        assertEquals(listOf(20, 22), directions(0.51f, 0.51f))
    }

    /** The button that does [action] on [platform] until the player changes it. */
    private fun defaultButton(platform: EmulationPlatform, action: String): Int? =
        GamepadManager.mappableButtonActions(includeTriggerActions = true).first { it.id == action }
            .defaultKeyCodes.firstOrNull().takeIf { SegaControlProfiles.supports(platform, action) }
}
