package com.sbro.emucoreh.core

import android.view.KeyEvent
import android.view.MotionEvent
import com.sbro.emucoreh.data.GamepadBindingRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GamepadManagerTest {
    @Test
    fun gunBindingsWinOnlyForTheGunPort() {
        val bindings = linkedMapOf("cross" to 96, "gun_trigger" to 96, "gun_reload" to 104)
        GamepadManager.setLightGunPorts(setOf(1), aimSource = 1)
        try {
            assertEquals("cross", GamepadManager.resolveMappedActionIdForKeyCode(96, bindings, padIndex = 0))
            assertEquals("gun_trigger", GamepadManager.resolveMappedActionIdForKeyCode(96, bindings, padIndex = 1))
            assertEquals("l2", GamepadManager.resolveMappedActionIdForTriggerAxis("l2", bindings, padIndex = 0))
            assertEquals("gun_reload", GamepadManager.resolveMappedActionIdForTriggerAxis("l2", bindings, padIndex = 1))
        } finally {
            GamepadManager.setLightGunPorts(emptySet())
        }
    }

    @Test
    fun arcadeSwitchesAreActiveInArcadeButGunBindingsStillRequireGunPort() {
        GamepadManager.setArcadeModeActive(true)
        try {
            assertEquals("coin", GamepadManager.resolveMappedActionIdForKeyCode(96, mapOf("cross" to 96, "coin" to 96)))
            assertEquals("test", GamepadManager.resolveMappedActionIdForKeyCode(106, mapOf("test" to 106)))
            assertEquals("service", GamepadManager.resolveMappedActionIdForKeyCode(107, mapOf("service" to 107)))
            assertEquals("cross", GamepadManager.resolveMappedActionIdForKeyCode(96, mapOf("gun_trigger" to 96)))
        } finally {
            GamepadManager.setArcadeModeActive(false)
        }
    }

    @Test
    fun namedCabinetActionsRouteToIndependentCabinetKeys() {
        val actions = GamepadManager.mappableButtonActions().associateBy { it.id }
        assertEquals(139, actions.getValue("coin").padKey)
        assertEquals(140, actions.getValue("test").padKey)
        assertEquals(141, actions.getValue("service").padKey)
        assertEquals(109, actions.getValue("select").padKey)
    }

    @Test
    fun sharedCabinetBindingsRestoreOrdinarySelectAndStickClicksOutsideArcade() {
        val bindings = mapOf("select" to 109, "coin" to 109, "l3" to 106, "test" to 106,
            "r3" to 107, "service" to 107)
        assertEquals("select", GamepadManager.resolveMappedActionIdForKeyCode(109, bindings))
        assertEquals("l3", GamepadManager.resolveMappedActionIdForKeyCode(106, bindings))
        assertEquals("r3", GamepadManager.resolveMappedActionIdForKeyCode(107, bindings))
        GamepadManager.setArcadeModeActive(true)
        try {
            assertEquals("coin", GamepadManager.resolveMappedActionIdForKeyCode(109, bindings))
            assertEquals("test", GamepadManager.resolveMappedActionIdForKeyCode(106, bindings))
            assertEquals("service", GamepadManager.resolveMappedActionIdForKeyCode(107, bindings))
        } finally {
            GamepadManager.setArcadeModeActive(false)
        }
    }

    @Test
    fun cabinetDefaultsWinOnlyInArcadeContextAndKeepStartUnchanged() {
        assertEquals("select", GamepadManager.resolveMappedActionIdForKeyCode(109, emptyMap()))
        assertEquals("l3", GamepadManager.resolveMappedActionIdForKeyCode(106, emptyMap()))
        assertEquals("r3", GamepadManager.resolveMappedActionIdForKeyCode(107, emptyMap()))
        assertEquals("start", GamepadManager.resolveMappedActionIdForKeyCode(108, emptyMap()))
        org.junit.Assert.assertNull(GamepadManager.resolveMappedActionIdForKeyCode(108, mapOf("start" to 96)))
        GamepadManager.setArcadeModeActive(true)
        try {
            val actions = GamepadManager.mappableButtonActions().associateBy { it.id }
            assertEquals(139, actions.getValue(GamepadManager.resolveMappedActionIdForKeyCode(109, emptyMap())!!).padKey)
            assertEquals(140, actions.getValue(GamepadManager.resolveMappedActionIdForKeyCode(106, emptyMap())!!).padKey)
            assertEquals(141, actions.getValue(GamepadManager.resolveMappedActionIdForKeyCode(107, emptyMap())!!).padKey)
            assertEquals("start", GamepadManager.resolveMappedActionIdForKeyCode(108, emptyMap()))
            assertEquals("cross", GamepadManager.resolveMappedActionIdForKeyCode(106, mapOf("cross" to 106)))
            assertEquals("l3", GamepadManager.resolveMappedActionIdForKeyCode(106, mapOf("test" to 97)))
        } finally {
            GamepadManager.setArcadeModeActive(false)
        }
    }
    @Test
    fun inactiveArcadeBindingsDoNotReplaceConsoleButtons() {
        assertEquals("cross", GamepadManager.resolveMappedActionIdForKeyCode(96, mapOf("gun_trigger" to 96)))
        assertEquals("cross", GamepadManager.resolveMappedActionIdForKeyCode(96, mapOf("coin" to 96)))
        assertEquals("l2", GamepadManager.resolveMappedActionIdForTriggerAxis("l2", mapOf("gun_trigger" to 104)))
    }
    @Test
    fun explicitAssignmentMovesSelectedControllerToPlayerOne() {
        val assignments = GamepadManager.assignConnectedGamepadSlots(
            previousAssignments = emptyMap(),
            connectedDeviceIds = listOf(41, 72),
            singleGamepadReplacesTouch = true,
            deviceKeysByDeviceId = mapOf(41 to "xbox", 72 to "mangmi"),
            padDeviceKeys = mapOf(0 to "mangmi")
        )

        assertEquals(linkedMapOf(72 to 0, 41 to 1), assignments)
    }

    @Test
    fun explicitAssignmentOverridesExternalControllerPriority() {
        val assignments = GamepadManager.assignConnectedGamepadSlots(
            previousAssignments = emptyMap(),
            connectedDeviceIds = listOf(41, 72),
            singleGamepadReplacesTouch = true,
            preferExternalGamepadAsPlayerOne = true,
            externalDeviceIds = setOf(72),
            deviceKeysByDeviceId = mapOf(41 to "built-in", 72 to "external"),
            padDeviceKeys = mapOf(0 to "built-in")
        )

        assertEquals(linkedMapOf(41 to 0, 72 to 1), assignments)
    }

    @Test
    fun explicitPlayerTwoAssignmentKeepsOtherControllerOnPlayerOne() {
        val assignments = GamepadManager.assignConnectedGamepadSlots(
            previousAssignments = emptyMap(),
            connectedDeviceIds = listOf(41, 72),
            singleGamepadReplacesTouch = true,
            deviceKeysByDeviceId = mapOf(41 to "a", 72 to "b"),
            padDeviceKeys = mapOf(1 to "a")
        )

        assertEquals(linkedMapOf(72 to 0, 41 to 1), assignments)
    }

    @Test
    fun ignoredControllerIsExcludedFromSlots() {
        val assignments = GamepadManager.assignConnectedGamepadSlots(
            previousAssignments = emptyMap(),
            connectedDeviceIds = listOf(41, 72),
            singleGamepadReplacesTouch = true,
            deviceKeysByDeviceId = mapOf(41 to "xbox", 72 to "mangmi"),
            ignoredDeviceKeys = setOf("xbox")
        )

        assertEquals(linkedMapOf(72 to 0), assignments)
    }

    @Test
    fun explicitAssignmentOfDisconnectedControllerFallsBackToAutomatic() {
        val assignments = GamepadManager.assignConnectedGamepadSlots(
            previousAssignments = emptyMap(),
            connectedDeviceIds = listOf(41, 72),
            singleGamepadReplacesTouch = true,
            deviceKeysByDeviceId = mapOf(41 to "a", 72 to "b"),
            padDeviceKeys = mapOf(0 to "disconnected")
        )

        assertEquals(linkedMapOf(41 to 0, 72 to 1), assignments)
    }

    @Test
    fun ignoredExplicitControllerFallsBackToRemainingDevice() {
        val assignments = GamepadManager.assignConnectedGamepadSlots(
            previousAssignments = emptyMap(),
            connectedDeviceIds = listOf(41, 72),
            singleGamepadReplacesTouch = true,
            deviceKeysByDeviceId = mapOf(41 to "a", 72 to "b"),
            padDeviceKeys = mapOf(0 to "a"),
            ignoredDeviceKeys = setOf("a")
        )

        assertEquals(linkedMapOf(72 to 0), assignments)
    }

    @Test
    fun explicitPlayerOneAssignmentWinsInTouchPlusGamepadMode() {
        val assignments = GamepadManager.assignConnectedGamepadSlots(
            previousAssignments = emptyMap(),
            connectedDeviceIds = listOf(41),
            singleGamepadReplacesTouch = false,
            deviceKeysByDeviceId = mapOf(41 to "xbox"),
            padDeviceKeys = mapOf(0 to "xbox")
        )

        assertEquals(linkedMapOf(41 to 0), assignments)
    }
    @Test
    fun timeControlsCanBeRemappedWithoutLosingStartAndSelect() {
        val bindings = mapOf(GamepadManager.ACTION_FAST_FORWARD to 96)
        assertEquals(GamepadManager.ACTION_FAST_FORWARD, GamepadManager.resolveMappedActionIdForKeyCode(96, bindings))
        assertEquals("start", GamepadManager.resolveMappedActionIdForKeyCode(108, bindings))
        assertEquals("select", GamepadManager.resolveMappedActionIdForKeyCode(109, bindings))
        assertEquals("cross", GamepadManager.resolveMappedActionIdForKeyCode(96, emptyMap()))
    }

    @Test
    fun stickDirectionActionsAreMappableToPhysicalButtons() {
        val actions = GamepadManager.mappableButtonActions().associateBy { it.id }

        assertEquals(110, actions.getValue("left_stick_up").padKey)
        assertEquals(112, actions.getValue("left_stick_down").padKey)
        assertEquals(113, actions.getValue("left_stick_left").padKey)
        assertEquals(111, actions.getValue("left_stick_right").padKey)
        assertEquals(120, actions.getValue("right_stick_up").padKey)
        assertEquals(122, actions.getValue("right_stick_down").padKey)
        assertEquals(123, actions.getValue("right_stick_left").padKey)
        assertEquals(121, actions.getValue("right_stick_right").padKey)

        val bindings = GamepadBindingRules.assign(
            emptyMap(),
            "left_stick_up",
            KeyEvent.KEYCODE_DPAD_UP
        )
        assertEquals(
            "left_stick_up",
            GamepadManager.resolveMappedActionIdForKeyCode(KeyEvent.KEYCODE_DPAD_UP, bindings)
        )
    }

    @Test
    fun bindingAStickDirectionReplacesTheButtonOnItsOldAction() {
        val bindings = GamepadBindingRules.assign(
            mapOf("square" to KeyEvent.KEYCODE_BUTTON_X),
            "right_stick_right",
            KeyEvent.KEYCODE_BUTTON_X
        )

        assertNull(bindings["square"])
        assertEquals(
            "right_stick_right",
            GamepadManager.resolveMappedActionIdForKeyCode(KeyEvent.KEYCODE_BUTTON_X, bindings)
        )
    }

    @Test
    fun buttonsAndroidDoesNotKnowAreToldApartByTheirScanCode() {
        val scan = GamepadManager.physicalKeyCode(KeyEvent.KEYCODE_UNKNOWN, 0x2c4)
        assertEquals(-(0x10000 or 0x2c4), scan)
        assertEquals("Key #708", GamepadManager.keyCodeLabel(scan))
        assertEquals(KeyEvent.KEYCODE_BUTTON_A, GamepadManager.physicalKeyCode(KeyEvent.KEYCODE_BUTTON_A, 0x130))
        assertEquals(KeyEvent.KEYCODE_UNKNOWN, GamepadManager.physicalKeyCode(KeyEvent.KEYCODE_UNKNOWN, 0))
        val axis = GamepadManager.axisButtonCode(MotionEvent.AXIS_GENERIC_1)
        assertEquals(listOf(true, false, false), listOf(axis, KeyEvent.KEYCODE_BUTTON_16, scan).map(GamepadManager::isAxisButtonCode))
        val bindings = mapOf("cross" to scan, GamepadManager.ACTION_FAST_FORWARD to axis)
        assertEquals("cross", GamepadManager.resolveMappedActionIdForKeyCode(scan, bindings))
        assertEquals(GamepadManager.ACTION_FAST_FORWARD, GamepadManager.resolveMappedActionIdForKeyCode(axis, bindings))
    }

    @Test
    fun aKeyWithoutANameSentWithATriggerMeansTheTrigger() {
        assertNull(GamepadManager.capturedTrigger(0.3f, 0f, unnamedKeyPressed = false))
        assertEquals(true, GamepadManager.capturedTrigger(0.7f, 0f, unnamedKeyPressed = false))
        assertEquals(true, GamepadManager.capturedTrigger(0.01f, 0f, unnamedKeyPressed = true))
        assertEquals(false, GamepadManager.capturedTrigger(0f, 0.01f, unnamedKeyPressed = true))
        assertNull(GamepadManager.capturedTrigger(0f, 0f, unnamedKeyPressed = true))
        val scan = GamepadManager.physicalKeyCode(KeyEvent.KEYCODE_UNKNOWN, 316)
        val axis = GamepadManager.axisButtonCode(MotionEvent.AXIS_GENERIC_1)
        assertEquals(listOf(true, false, false, false), listOf(scan, axis, KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_UNKNOWN).map(GamepadManager::isScanButtonCode))
    }

    @Test
    fun anAxisIsAButtonOnlyIfItLeavesItsRest() {
        assertEquals(listOf(true, true, false, false), listOf(
            GamepadManager.axisButtonPressed(0f, 1f), GamepadManager.axisButtonPressed(-1f, 0.7f),
            GamepadManager.axisButtonPressed(0f, 0.6f), GamepadManager.axisButtonPressed(0.9f, 1f)
        ))
    }

    @Test
    fun systemKeysAreNeverBound() {
        for (key in listOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_VOLUME_UP)) {
            assertEquals(true, GamepadManager.isReservedSystemKey(key))
        }
        assertEquals(false, GamepadManager.isReservedSystemKey(KeyEvent.KEYCODE_BUTTON_MODE))
    }
}
