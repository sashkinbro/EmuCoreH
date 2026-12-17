package com.sbro.emucoreh.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerGameInterfaceSettingsTest {
    private val defaults = PerGameInterfaceSettings()

    @Test fun unchangedSettingsRemainInherited() {
        assertNull(defaults.overridesComparedWith(defaults))
    }

    @Test fun everyInterfaceSettingRoundTripsAsAnIndependentOverride() {
        val changes: Map<String, PerGameInterfaceSettings> = linkedMapOf(
            "overlayShow" to defaults.copy(overlayShow = false),
            "overlayScale" to defaults.copy(overlayScale = 125),
            "overlayOpacity" to defaults.copy(overlayOpacity = 25),
            "hideOverlayOnGamepad" to defaults.copy(hideOverlayOnGamepad = false),
            "keepScreenOn" to defaults.copy(keepScreenOn = false),
            "leftStickSensitivity" to defaults.copy(leftStickSensitivity = 150),
            "rightStickSensitivity" to defaults.copy(rightStickSensitivity = 125),
            "invertLeftStick" to defaults.copy(invertLeftStick = true),
            "invertRightStick" to defaults.copy(invertRightStick = true),
            "invertLeftStickHorizontal" to defaults.copy(invertLeftStickHorizontal = true),
            "invertRightStickHorizontal" to defaults.copy(invertRightStickHorizontal = true),
            "fpsOverlayCorner" to defaults.copy(fpsOverlayCorner = AppPreferences.FPS_OVERLAY_CORNER_BOTTOM_LEFT),
            "fpsOverlayScale" to defaults.copy(fpsOverlayScale = 175),
            "fpsOverlayMetrics" to defaults.copy(fpsOverlayMetrics = 0),
            "autoSaveEnabled" to defaults.copy(autoSaveEnabled = true),
            "autoSaveIntervalMinutes" to defaults.copy(autoSaveIntervalMinutes = 5)
        )
        assertEquals(PerGameInterfaceSettings.KEYS, changes.keys)
        for ((key, changed) in changes) {
            val override = requireNotNull(changed.overridesComparedWith(defaults))
            assertEquals(key, setOf(key), override.providedKeys)
            val reloaded = PerGameInterfaceSettings.decode(override.encode())
            assertEquals(key, changed, reloaded.resolveAgainst(defaults).copy(providedKeys = emptySet()))
            assertNull(key, reloaded.resolveAgainst(changed).overridesComparedWith(changed))
        }
    }

    @Test fun unownedSettingsTrackNewDefaults() {
        val game = requireNotNull(defaults.copy(overlayScale = 125).overridesComparedWith(defaults))
        val newDefaults = defaults.copy(overlayOpacity = 30, keepScreenOn = false)
        assertEquals(
            newDefaults.copy(overlayScale = 125, providedKeys = setOf("overlayScale")),
            game.resolveAgainst(newDefaults)
        )
        assertEquals(newDefaults, PerGameInterfaceSettings().resolveAgainst(newDefaults))
    }

    @Test fun encodedOverridesRoundTripIncludingOwnership() {
        val override = requireNotNull(
            defaults.copy(overlayScale = 125, autoSaveEnabled = true, autoSaveIntervalMinutes = 5)
                .overridesComparedWith(defaults)
        )
        val decoded = PerGameInterfaceSettings.decode(override.encode())
        assertEquals(override, decoded)
        assertEquals(setOf("overlayScale", "autoSaveEnabled", "autoSaveIntervalMinutes"), decoded.providedKeys)
    }

    @Test fun importedValuesAreClampedBeforeUse() {
        val invalid = defaults.copy(
            overlayScale = -1,
            overlayOpacity = 999,
            leftStickSensitivity = 0,
            rightStickSensitivity = 999,
            fpsOverlayCorner = 99,
            fpsOverlayScale = 999,
            fpsOverlayMetrics = PerformanceOverlayMetrics.FPS or Int.MIN_VALUE,
            autoSaveIntervalMinutes = -10,
            providedKeys = setOf("overlayScale", "compactControls", "leftStickAsDpad", "bogus")
        ).sanitized()
        assertEquals(PerGameInterfaceSettings.OVERLAY_SCALE_MIN, invalid.overlayScale)
        assertEquals(AppPreferences.OVERLAY_OPACITY_MAX, invalid.overlayOpacity)
        assertEquals(PerGameInterfaceSettings.STICK_SENSITIVITY_MIN, invalid.leftStickSensitivity)
        assertEquals(PerGameInterfaceSettings.STICK_SENSITIVITY_MAX, invalid.rightStickSensitivity)
        assertEquals(AppPreferences.FPS_OVERLAY_CORNER_TOP_RIGHT, invalid.fpsOverlayCorner)
        assertEquals(AppPreferences.MAX_FPS_OVERLAY_SCALE, invalid.fpsOverlayScale)
        assertEquals(PerformanceOverlayMetrics.FPS, invalid.fpsOverlayMetrics)
        assertEquals(PerGameInterfaceSettings.AUTO_SAVE_INTERVAL_MIN, invalid.autoSaveIntervalMinutes)
        // Keys this app does not support (e.g. from another app's export) are dropped.
        assertEquals(setOf("overlayScale"), invalid.providedKeys)
    }

    @Test fun decodeIgnoresUnknownFieldsAndClamps() {
        val decoded = PerGameInterfaceSettings.decode(
            """{"overlayScale":999,"compactControls":false,"leftStickAsDpad":true,"providedKeys":["overlayScale","compactControls"]}"""
        )
        assertEquals(PerGameInterfaceSettings.OVERLAY_SCALE_MAX, decoded.overlayScale)
        assertEquals(setOf("overlayScale"), decoded.providedKeys)
    }
}
