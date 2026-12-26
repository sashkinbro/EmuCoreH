// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.emulation

import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.data.OverlayLayoutSnapshot
import com.sbro.emucoreh.data.PerGameInterfaceSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

internal fun EmulationUiState.toInterfaceSettings(): PerGameInterfaceSettings = PerGameInterfaceSettings(
    overlayShow = controlsVisible,
    overlayScale = overlayScale,
    overlayOpacity = overlayOpacity,
    hideOverlayOnGamepad = hideOverlayOnGamepad,
    keepScreenOn = keepScreenOn,
    leftStickSensitivity = leftStickSensitivity,
    rightStickSensitivity = rightStickSensitivity,
    invertLeftStick = invertLeftStick,
    invertRightStick = invertRightStick,
    invertLeftStickHorizontal = invertLeftStickHorizontal,
    invertRightStickHorizontal = invertRightStickHorizontal,
    fpsOverlayCorner = fpsOverlayCorner,
    fpsOverlayScale = fpsOverlayScale,
    fpsOverlayMetrics = fpsOverlayMetrics,
    autoSaveEnabled = autoSaveEnabled,
    autoSaveIntervalMinutes = autoSaveIntervalMinutes,
)

internal fun EmulationUiState.withInterfaceSettings(settings: PerGameInterfaceSettings): EmulationUiState = copy(
    controlsVisible = settings.overlayShow,
    overlayScale = settings.overlayScale,
    overlayOpacity = settings.overlayOpacity,
    hideOverlayOnGamepad = settings.hideOverlayOnGamepad,
    keepScreenOn = settings.keepScreenOn,
    leftStickSensitivity = settings.leftStickSensitivity,
    rightStickSensitivity = settings.rightStickSensitivity,
    invertLeftStick = settings.invertLeftStick,
    invertRightStick = settings.invertRightStick,
    invertLeftStickHorizontal = settings.invertLeftStickHorizontal,
    invertRightStickHorizontal = settings.invertRightStickHorizontal,
    fpsOverlayCorner = settings.fpsOverlayCorner,
    fpsOverlayScale = settings.fpsOverlayScale,
    fpsOverlayMetrics = settings.fpsOverlayMetrics,
    autoSaveEnabled = settings.autoSaveEnabled,
    autoSaveIntervalMinutes = settings.autoSaveIntervalMinutes,
)

/** Copies the overlay-layout part of the global interface settings from [snapshot]. */
internal fun PerGameInterfaceSettings.withOverlayLayoutSnapshot(snapshot: OverlayLayoutSnapshot): PerGameInterfaceSettings = copy(
    overlayScale = snapshot.overlayScale,
    overlayOpacity = snapshot.overlayOpacity,
    hideOverlayOnGamepad = snapshot.hideOverlayOnGamepad,
    leftStickSensitivity = snapshot.leftStickSensitivity,
    rightStickSensitivity = snapshot.rightStickSensitivity,
    invertLeftStick = snapshot.invertLeftStick,
    invertRightStick = snapshot.invertRightStick,
    invertLeftStickHorizontal = snapshot.invertLeftStickHorizontal,
    invertRightStickHorizontal = snapshot.invertRightStickHorizontal,
)

/** The app-wide values of every per-game interface setting, as the running game reads them. */
internal val AppPreferences.globalInterfaceSettings: Flow<PerGameInterfaceSettings>
    get() {
        val overlay = combine(overlayShow, overlayLayoutSnapshot, keepScreenOn) { show, snapshot, keepOn ->
            PerGameInterfaceSettings(overlayShow = show, keepScreenOn = keepOn).withOverlayLayoutSnapshot(snapshot)
        }
        val fps = combine(fpsOverlayCorner, fpsOverlayScale, fpsOverlayMetrics) { corner, scale, metrics ->
            Triple(corner, scale, metrics)
        }
        val autoSave = combine(autoSaveEnabled, autoSaveIntervalMinutes) { enabled, minutes -> enabled to minutes }
        return combine(overlay, fps, autoSave) { base, (corner, scale, metrics), (enabled, minutes) ->
            base.copy(
                fpsOverlayCorner = corner,
                fpsOverlayScale = scale,
                fpsOverlayMetrics = metrics,
                autoSaveEnabled = enabled,
                autoSaveIntervalMinutes = minutes
            ).sanitized()
        }.distinctUntilChanged()
    }

internal suspend fun AppPreferences.readInterfaceSettings(): PerGameInterfaceSettings = globalInterfaceSettings.first()
