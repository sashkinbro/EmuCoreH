package com.sbro.emucoreh.core

import org.junit.Assert.*
import org.junit.Test

class HoldButtonTest {
    @Test fun tapDoesNotBecomeAHoldAfterRelease() {
        val button = HoldButton()
        val token = button.press()!!
        assertTrue(button.release())
        assertFalse(button.activate(token))
        assertFalse(button.active)
    }

    @Test fun holdDoesNotGenerateATapOnRelease() {
        val button = HoldButton()
        assertTrue(button.activate(button.press()!!))
        assertTrue(button.active)
        assertFalse(button.release())
        assertFalse(button.active)
        assertFalse(button.release())
    }

    @Test fun repeatedKeyDownDoesNotRestartTheHold() {
        val button = HoldButton()
        val token = button.press()!!
        assertNull(button.press())
        assertTrue(button.activate(token))
    }

    @Test fun startIsAPlainButtonUnlessHoldingIsTurnedOn() {
        assertFalse(startUsesHold(pressed = true, holdEnabled = false, heldSources = 0, source = 0))
        assertFalse(startUsesHold(pressed = false, holdEnabled = false, heldSources = 0, source = 0))
        assertTrue(startUsesHold(pressed = true, holdEnabled = true, heldSources = 0, source = 0))
        assertTrue(startUsesHold(pressed = false, holdEnabled = true, heldSources = 1, source = 0))
    }

    @Test fun startIsReleasedTheWayItWasPressedWhenTheSettingChanges() {
        // Pressed as a plain button, then holding is turned on: the release is a plain one too.
        assertFalse(startUsesHold(pressed = false, holdEnabled = true, heldSources = 0, source = 1))
        // Pressed with holding on, then turned off: the hold still gets its release.
        assertTrue(startUsesHold(pressed = false, holdEnabled = false, heldSources = 0b10, source = 1))
        // Another input holds Start there; this one was a plain press.
        assertFalse(startUsesHold(pressed = false, holdEnabled = false, heldSources = 0b01, source = 1))
    }

    @Test fun resetCancelsPendingAndActiveHolds() {
        val button = HoldButton()
        val oldToken = button.press()!!
        button.reset()
        val newToken = button.press()!!
        assertFalse(button.activate(oldToken))
        assertTrue(button.activate(newToken))
        button.reset()
        assertFalse(button.active)
        assertFalse(button.release())
    }
}
