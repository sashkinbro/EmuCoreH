package com.sbro.emucoreh.ui.emulation

import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.data.PerGameInterfaceSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class PerGameInterfaceApplyTest {
    private val global = PerGameInterfaceSettings(
        overlayShow = true,
        overlayScale = 110,
        overlayOpacity = 60,
        hideOverlayOnGamepad = false,
        keepScreenOn = true,
        leftStickSensitivity = 120,
        rightStickSensitivity = 90,
        invertLeftStick = false,
        invertRightStick = true,
        invertLeftStickHorizontal = false,
        invertRightStickHorizontal = true,
        fpsOverlayCorner = AppPreferences.FPS_OVERLAY_CORNER_TOP_LEFT,
        fpsOverlayScale = 90,
        fpsOverlayMetrics = 3,
        autoSaveEnabled = false,
        autoSaveIntervalMinutes = 2
    )

    @Test fun stateMapsEveryInterfaceSetting() {
        val state = EmulationUiState().withInterfaceSettings(global)
        assertEquals(global, state.toInterfaceSettings())
    }

    @Test fun gameOverridesApplyAndRestoreTheGlobalValuesAfterwards() {
        val game = requireNotNull(
            global.copy(overlayScale = 140, keepScreenOn = false, autoSaveEnabled = true, autoSaveIntervalMinutes = 9)
                .overridesComparedWith(global)
        )
        val before = EmulationUiState().withInterfaceSettings(global)

        val playing = before.withInterfaceSettings(game.resolveAgainst(global))
        assertEquals(140, playing.overlayScale)
        assertEquals(false, playing.keepScreenOn)
        assertEquals(true, playing.autoSaveEnabled)
        assertEquals(9, playing.autoSaveIntervalMinutes)
        // Values the game does not own keep following the app settings.
        assertEquals(global.overlayOpacity, playing.overlayOpacity)
        assertEquals(global.rightStickSensitivity, playing.rightStickSensitivity)

        // Leaving the game drops its overrides: the state returns to exactly the global values.
        val after = playing.withInterfaceSettings(global)
        assertEquals(before, after)
    }

    @Test fun globalChangesWhilePlayingDoNotBeatTheGameOverride() {
        val game = requireNotNull(global.copy(overlayOpacity = 20).overridesComparedWith(global))
        val newGlobal = global.copy(overlayOpacity = 95, fpsOverlayScale = 150)
        val resolved = game.resolveAgainst(newGlobal)
        assertEquals(20, resolved.overlayOpacity)
        assertEquals(150, resolved.fpsOverlayScale)
    }
}
