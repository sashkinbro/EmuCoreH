// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.sbro.emucoreh.core.EmulationPlatform
import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.data.UiSoundKind

/** What the tabs ask the screen around them for. The places that don't exist everywhere can be null. */
@Stable
internal class SettingsActions(
    val launchGamePicker: () -> Unit,
    val launchBiosPicker: () -> Unit,
    val openEmulatorDataLocationDialog: () -> Unit,
    val openLanguageSheet: () -> Unit,
    val launchHomeBackgroundPicker: () -> Unit,
    val launchSideArtworkPicker: () -> Unit,
    val launchCustomFontPicker: () -> Unit,
    val launchCustomSoundPicker: (UiSoundKind) -> Unit,
    val launchShaderPackPicker: () -> Unit,
    val onClearCoverCache: () -> Unit,
    val onResetCustomCovers: () -> Unit,
    val launchSettingsBackupExport: () -> Unit,
    val launchSettingsBackupImport: () -> Unit,
    val launchCloudBackup: () -> Unit,
    val onRequestGamepadBinding: (padIndex: Int, actionId: String) -> Unit,
    val onOpenGamepadAssignment: () -> Unit,
    val onOpenNaomiGuide: () -> Unit,
    val onOpenProTab: () -> Unit,
    val onOpenControlsLayoutEditor: ((EmulationPlatform) -> Unit)?,
    val onOpenGpuDriverManager: (() -> Unit)?,
    val onOpenFileManager: (() -> Unit)?,
    val onOpenThemeManager: (() -> Unit)?,
    val onOpenTouchControlCreator: (() -> Unit)?
)

/** What the parts of the tabs share and must not lose when they are scrolled away. */
@Stable
internal class SettingsTabState(
    val gamepadPadIndex: MutableIntState,
    // Which gamepad mapping the editor shows; the screen listens for the pressed button with it.
    val gamepadProfile: MutableIntState,
    val touchscreenLeftStick: State<Boolean>,
    val touchscreenLeftStickSensitivity: State<Int>
)

@Composable
internal fun rememberSettingsTabState(gamepadProfile: MutableIntState): SettingsTabState {
    val context = LocalContext.current
    val preferences = remember(context) { AppPreferences(context) }
    val gamepadPadIndex = rememberSaveable { mutableIntStateOf(0) }
    val touchscreenLeftStick = preferences.touchscreenLeftStick.collectAsState(
        initial = AppPreferences.DEFAULT_TOUCHSCREEN_LEFT_STICK
    )
    val touchscreenLeftStickSensitivity = preferences.touchscreenLeftStickSensitivity.collectAsState(
        initial = AppPreferences.DEFAULT_TOUCHSCREEN_LEFT_STICK_SENSITIVITY
    )
    return remember(touchscreenLeftStick, touchscreenLeftStickSensitivity) {
        SettingsTabState(gamepadPadIndex, gamepadProfile, touchscreenLeftStick, touchscreenLeftStickSensitivity)
    }
}
