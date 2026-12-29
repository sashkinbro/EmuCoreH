// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SettingsSuggest
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.AndroidGyroscopeInput
import com.sbro.emucoreh.core.EchDcCoreOptions
import com.sbro.emucoreh.core.EmulationPlatform
import com.sbro.emucoreh.core.GamepadManager
import com.sbro.emucoreh.core.NativeApp
import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.data.SettingsSnapshot
import com.sbro.emucoreh.ui.common.FadingLazyRow
import com.sbro.emucoreh.ui.common.ProPromoCard
import com.sbro.emucoreh.ui.common.ProPromoVariant
import com.sbro.emucoreh.ui.common.gamepadActionLabel
import com.sbro.emucoreh.ui.common.gamepadFocusableCard
import com.sbro.emucoreh.ui.common.orderedForArcadeDisplay
import com.sbro.emucoreh.ui.common.premiumFilterChipColors
import com.sbro.emucoreh.ui.common.tvFocusGroup
import com.sbro.emucoreh.ui.theme.ScreenHorizontalPadding
import com.sbro.emucoreh.ui.theme.neon.neonChipShape
import com.sbro.emucoreh.ui.theme.neon.neonShape
import com.sbro.emucoreh.ui.theme.style.FilterChip
import com.sbro.emucoreh.ui.theme.style.Surface
import com.sbro.emucoreh.ui.theme.style.TextButton
import kotlin.math.roundToInt

internal fun LazyListScope.controlsTab(
    uiState: SettingsUiState,
    platform: EmulationPlatform,
    viewModel: SettingsViewModel,
    actions: SettingsActions,
    tabState: SettingsTabState
) {
    settingsPart("controls-pro") {
        ProPromoCard(
            variant = ProPromoVariant.CONTROLS,
            modifier = Modifier.padding(horizontal = ScreenHorizontalPadding),
            onLearnMore = actions.onOpenProTab
        )
    }
    settingsPart("controls-touch") { TouchControlsSection(uiState, platform, viewModel, actions, tabState) }
    settingsPart("controls-gamepad") { GamepadSection(uiState, platform, viewModel, actions) }
    settingsPart("controls-mapping") { GamepadMappingSection(uiState, platform, viewModel, actions, tabState) }
    settingsPart("controls-remap") { ControlsRemapSettingsSection(platform = platform) }
    settingsPart("controls-keyboard-mouse") { GlobalKeyboardMouseSettingsSection(platform = platform) }
    if (platform.coreId == 0) settingsPart("controls-core-input") { CoreInputSection() }
}

@Composable
private fun TouchControlsSection(uiState: SettingsUiState, platform: EmulationPlatform, viewModel: SettingsViewModel, actions: SettingsActions, tabState: SettingsTabState) {
    val context = LocalContext.current
    val defaults = SettingsDefaults
    val overlayDefaults = OverlayDefaults
    val touch = touchSettingsShown()
    val gyroscope = gyroSettingsShown()
    val touchscreenLeftStick by tabState.touchscreenLeftStick
    val touchscreenLeftStickSensitivity by tabState.touchscreenLeftStickSensitivity
    SettingsSection(title = stringResource(if (touch) R.string.settings_touch_controls else R.string.settings_general_tab)) {
        if (touch) ActionItem(
            icon = Icons.Rounded.Tune,
            title = stringResource(R.string.settings_edit_global_controls),
            subtitle = stringResource(R.string.settings_edit_global_controls_desc),
            actionIcon = Icons.Rounded.Gamepad,
            actionLabel = stringResource(R.string.settings_edit_controls_action),
            onClick = { actions.onOpenControlsLayoutEditor?.invoke(platform) },
            enabled = actions.onOpenControlsLayoutEditor != null
        )
        if (touch) SliderItem(
            icon = Icons.Rounded.TouchApp,
            title = stringResource(R.string.settings_overlay_scale),
            subtitle = "${uiState.overlayScale}%",
            value = uiState.overlayScale.toFloat(),
            range = 50f..150f,
            steps = 9,
            onValueChange = { viewModel.setOverlayScale(it.roundToInt()) },
            helpText = stringResource(R.string.settings_help_overlay_scale),
            onResetToDefault = { viewModel.setOverlayScale(overlayDefaults.overlayScale) }
        )
        if (touch) SliderItem(
            icon = Icons.Rounded.Visibility,
            title = stringResource(R.string.settings_overlay_opacity),
            subtitle = "${uiState.overlayOpacity}%",
            value = uiState.overlayOpacity.toFloat(),
            range = AppPreferences.OVERLAY_OPACITY_MIN.toFloat()..
                AppPreferences.OVERLAY_OPACITY_MAX.toFloat(),
            steps = AppPreferences.OVERLAY_OPACITY_MAX -
                AppPreferences.OVERLAY_OPACITY_MIN - 1,
            onValueChange = { viewModel.setOverlayOpacity(it.roundToInt()) },
            helpText = stringResource(R.string.settings_help_overlay_opacity),
            onResetToDefault = { viewModel.setOverlayOpacity(overlayDefaults.overlayOpacity) }
        )
        if ((!platform.isSega && !platform.isSaturn)) {
        if (touch) ToggleItem(
            icon = Icons.Rounded.TouchApp,
            title = stringResource(R.string.settings_touchscreen_left_stick),
            subtitle = stringResource(R.string.settings_touchscreen_left_stick_desc),
            checked = touchscreenLeftStick,
            onCheckedChange = viewModel::setTouchscreenLeftStick,
            helpText = stringResource(R.string.settings_help_touchscreen_left_stick),
            onResetToDefault = {
                viewModel.setTouchscreenLeftStick(
                    AppPreferences.DEFAULT_TOUCHSCREEN_LEFT_STICK
                )
            }
        )
        }
        if (platform.supportsAnalogControlSettings() && touchscreenLeftStick) {
            if (touch) SliderItem(
                icon = Icons.Rounded.TouchApp,
                title = stringResource(R.string.settings_touchscreen_left_stick_sensitivity),
                subtitle = "${touchscreenLeftStickSensitivity}%",
                value = touchscreenLeftStickSensitivity.toFloat(),
                range = AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MIN.toFloat()..
                    AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MAX.toFloat(),
                steps = AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MAX -
                    AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MIN - 1,
                onValueChange = {
                    viewModel.setTouchscreenLeftStickSensitivity(it.roundToInt())
                },
                helpText = stringResource(
                    R.string.settings_help_touchscreen_left_stick_sensitivity
                ),
                onResetToDefault = {
                    viewModel.setTouchscreenLeftStickSensitivity(
                        AppPreferences.DEFAULT_TOUCHSCREEN_LEFT_STICK_SENSITIVITY
                    )
                }
            )
        }
        if ((!platform.isSega && !platform.isSaturn)) {
        if (touch) ToggleItem(
            icon = Icons.Rounded.TouchApp,
            title = stringResource(R.string.settings_touchscreen_right_stick),
            subtitle = stringResource(R.string.settings_touchscreen_right_stick_desc),
            checked = uiState.touchscreenRightStick,
            onCheckedChange = viewModel::setTouchscreenRightStick,
            helpText = stringResource(R.string.settings_help_touchscreen_right_stick),
            onResetToDefault = {
                viewModel.setTouchscreenRightStick(
                    AppPreferences.DEFAULT_TOUCHSCREEN_RIGHT_STICK
                )
            }
        )
        }
        if (platform.supportsAnalogControlSettings() && uiState.touchscreenRightStick) {
            if (touch) SliderItem(
                icon = Icons.Rounded.TouchApp,
                title = stringResource(R.string.settings_touchscreen_right_stick_sensitivity),
                subtitle = "${uiState.touchscreenRightStickSensitivity}%",
                value = uiState.touchscreenRightStickSensitivity.toFloat(),
                range = AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MIN.toFloat()..
                    AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MAX.toFloat(),
                steps = AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MAX -
                    AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MIN - 1,
                onValueChange = {
                    viewModel.setTouchscreenRightStickSensitivity(it.roundToInt())
                },
                helpText = stringResource(
                    R.string.settings_help_touchscreen_right_stick_sensitivity
                ),
                onResetToDefault = {
                    viewModel.setTouchscreenRightStickSensitivity(
                        AppPreferences.DEFAULT_TOUCHSCREEN_RIGHT_STICK_SENSITIVITY
                    )
                }
            )
        }
        if (platform.coreId == 0) {
        if (touch) ToggleItem(
            icon = Icons.Rounded.TouchApp,
            title = stringResource(R.string.settings_racing_mode),
            subtitle = stringResource(R.string.settings_racing_mode_desc),
            checked = uiState.racingMode,
            onCheckedChange = viewModel::setRacingMode,
            helpText = stringResource(R.string.settings_help_racing_mode),
            onResetToDefault = { viewModel.setRacingMode(defaults.racingMode) }
        )
        }
        if (touch) StickyButtonsSelector(
            platform = platform,
            selected = uiState.stickyButtons,
            onSelectionChange = viewModel::setStickyButtons,
            helpText = stringResource(R.string.settings_help_sticky_buttons),
            onResetToDefault = { viewModel.setStickyButtons(defaults.stickyButtons) }
        )
        if (touch) ToggleItem(
            icon = Icons.Rounded.Vibration,
            title = stringResource(R.string.settings_touch_haptics),
            subtitle = stringResource(R.string.settings_touch_haptics_desc),
            checked = uiState.touchHaptics,
            onCheckedChange = viewModel::setTouchHaptics,
            helpText = stringResource(R.string.settings_help_touch_haptics),
            onResetToDefault = { viewModel.setTouchHaptics(defaults.touchHaptics) }
        )
        // Preset, strength and test only matter while touch haptics are on.
        if (touch && uiState.touchHaptics) {
            ChoiceSection(
                title = stringResource(R.string.settings_touch_haptics_preset),
                options = touchHapticsPresetOptions(),
                selectedValue = uiState.touchHapticsPreset,
                onSelect = viewModel::setTouchHapticsPreset,
                helpText = stringResource(R.string.settings_help_touch_haptics_preset),
                onResetToDefault = { viewModel.setTouchHapticsPreset(defaults.touchHapticsPreset) }
            )
            SettingsInlineNote(text = stringResource(R.string.settings_touch_haptics_preset_desc))
            SliderItem(
                icon = Icons.Rounded.Vibration,
                title = stringResource(R.string.settings_touch_haptics_strength),
                subtitle = "${uiState.touchHapticsStrength}%",
                valueLabel = { "${it.roundToInt()}%" },
                value = uiState.touchHapticsStrength.toFloat(),
                range = 10f..100f,
                steps = 8,
                onValueChange = { viewModel.setTouchHapticsStrength(it.roundToInt()) },
                helpText = stringResource(R.string.settings_help_touch_haptics_strength),
                onResetToDefault = { viewModel.setTouchHapticsStrength(defaults.touchHapticsStrength) }
            )
            ActionItem(
                icon = Icons.Rounded.Vibration,
                title = stringResource(R.string.settings_touch_haptics_test),
                subtitle = stringResource(R.string.settings_touch_haptics_test_desc),
                actionIcon = Icons.Rounded.PlayArrow,
                actionLabel = stringResource(R.string.settings_pad_vibration_test_action),
                onClick = {
                    viewModel.testTouchHaptics(
                        strengthPercent = uiState.touchHapticsStrength,
                        preset = uiState.touchHapticsPreset
                    )
                },
                helpText = stringResource(R.string.settings_help_touch_haptics_test)
            )
        }
        if (platform.coreId == 0) {
        if (gyroscope) ChoiceSection(
            title = stringResource(R.string.settings_gyro_mode),
            options = gyroModeOptions(uiState.gyroStickTarget),
            selectedValue = uiState.gyroMode,
            onSelect = viewModel::setGyroMode,
            helpText = stringResource(R.string.settings_help_gyro_mode),
            onResetToDefault = { viewModel.setGyroMode(defaults.gyroMode) }
        )
        }
        if (gyroscope && platform.coreId == 0 && uiState.gyroMode == AppPreferences.GYRO_MODE_AIM) {
            ChoiceSection(
                title = stringResource(R.string.settings_gyro_stick),
                helpText = stringResource(R.string.settings_help_gyro_stick),
                options = gyroStickTargetOptions(),
                selectedValue = uiState.gyroStickTarget,
                onSelect = viewModel::setGyroStickTarget,
                onResetToDefault = { viewModel.setGyroStickTarget(defaults.gyroStickTarget) }
            )
        }
        if (platform.coreId == 0) {
        ChoiceSection(
            title = stringResource(R.string.settings_arcade_device_player_1),
            helpText = stringResource(R.string.settings_help_arcade_device),
            options = arcadeDeviceOptions(),
            selectedValue = uiState.arcadeDevice1,
            onSelect = viewModel::setArcadeDevice1,
            onResetToDefault = { viewModel.setArcadeDevice1(defaults.arcadeDevice1) }
        )
        }
        if (platform.coreId == 0) {
        ChoiceSection(
            title = stringResource(R.string.settings_arcade_device_player_2),
            helpText = stringResource(R.string.settings_help_arcade_device),
            options = arcadeDeviceOptions(),
            selectedValue = uiState.arcadeDevice2,
            onSelect = viewModel::setArcadeDevice2,
            onResetToDefault = { viewModel.setArcadeDevice2(defaults.arcadeDevice2) }
        )
        }
        if (platform.coreId == 0) {
        ChoiceSection(
            title = stringResource(R.string.settings_light_gun_aim),
            helpText = stringResource(R.string.settings_help_light_gun_aim),
            options = lightGunAimSourceOptions(),
            selectedValue = uiState.lightGunAimSource,
            onSelect = viewModel::setLightGunAimSource,
            onResetToDefault = { viewModel.setLightGunAimSource(defaults.lightGunAimSource) }
        )
        }
        if (platform.coreId == 0) {
        ToggleItem(
            icon = Icons.Rounded.Gamepad,
            title = stringResource(R.string.settings_light_gun_cursor),
            subtitle = stringResource(R.string.settings_light_gun_cursor_desc),
            checked = uiState.lightGunCursorEnabled,
            onCheckedChange = viewModel::setLightGunCursorEnabled,
            helpText = stringResource(R.string.settings_help_light_gun_cursor),
            onResetToDefault = { viewModel.setLightGunCursorEnabled(defaults.lightGunCursorEnabled) }
        )
        }
        val gunUsesGyro = uiState.lightGunAimSource == AppPreferences.LIGHT_GUN_AIM_GYRO
        val sensorControlsVisible = gyroscope && (gunUsesGyro ||
            uiState.gyroMode == AppPreferences.GYRO_MODE_AIM ||
            uiState.gyroMode == AppPreferences.GYRO_MODE_STEERING)
        val sensorMode = if (uiState.gyroMode == AppPreferences.GYRO_MODE_OFF && gunUsesGyro) {
            AppPreferences.GYRO_MODE_LIGHT_GUN
        } else uiState.gyroMode
        if (platform.coreId == 0 && sensorControlsVisible &&
            !AndroidGyroscopeInput.isModeAvailable(context, sensorMode)
        ) {
            SettingsInlineNote(text = stringResource(R.string.settings_gyro_unavailable))
        }
        if (platform.coreId == 0 && sensorControlsVisible) {
            SliderItem(
                icon = Icons.Rounded.ScreenRotation,
                title = stringResource(R.string.settings_gyro_sensitivity),
                subtitle = "${uiState.gyroSensitivity}%",
                valueLabel = { "${it.roundToInt()}%" },
                value = uiState.gyroSensitivity.toFloat(),
                range = 25f..300f,
                steps = 10,
                onValueChange = { viewModel.setGyroSensitivity(it.roundToInt()) },
                helpText = stringResource(R.string.settings_help_gyro_sensitivity),
                onResetToDefault = { viewModel.setGyroSensitivity(defaults.gyroSensitivity) }
            )
            SliderItem(
                icon = Icons.Rounded.Tune,
                title = stringResource(R.string.settings_gyro_smoothing),
                subtitle = "${uiState.gyroSmoothing}%",
                valueLabel = { "${it.roundToInt()}%" },
                value = uiState.gyroSmoothing.toFloat(),
                range = 0f..90f,
                steps = 8,
                onValueChange = { viewModel.setGyroSmoothing(it.roundToInt()) },
                helpText = stringResource(R.string.settings_help_gyro_smoothing),
                onResetToDefault = { viewModel.setGyroSmoothing(defaults.gyroSmoothing) }
            )
            ToggleItem(
                icon = Icons.Rounded.SwapHoriz,
                title = stringResource(R.string.settings_gyro_invert_x),
                subtitle = stringResource(R.string.settings_gyro_invert_x_desc),
                checked = uiState.gyroInvertX,
                onCheckedChange = viewModel::setGyroInvertX,
                helpText = stringResource(R.string.settings_help_gyro_invert_x),
                onResetToDefault = { viewModel.setGyroInvertX(defaults.gyroInvertX) }
            )
            if (gunUsesGyro || uiState.gyroMode == AppPreferences.GYRO_MODE_AIM) {
                ToggleItem(
                    icon = Icons.Rounded.SwapVert,
                    title = stringResource(R.string.settings_gyro_invert_y),
                    subtitle = stringResource(R.string.settings_gyro_invert_y_desc),
                    checked = uiState.gyroInvertY,
                    onCheckedChange = viewModel::setGyroInvertY,
                    helpText = stringResource(R.string.settings_help_gyro_invert_y),
                    onResetToDefault = { viewModel.setGyroInvertY(defaults.gyroInvertY) }
                )
            }
        }
        if ((!platform.isSega && !platform.isSaturn)) {
        if (touch) SliderItem(
            icon = Icons.Rounded.Gamepad,
            title = stringResource(R.string.settings_left_stick_sensitivity),
            subtitle = "${uiState.leftStickSensitivity}%",
            value = uiState.leftStickSensitivity.toFloat(),
            range = 50f..200f,
            steps = 14,
            onValueChange = { viewModel.setLeftStickSensitivity(it.roundToInt()) },
            helpText = stringResource(R.string.settings_help_left_stick_sensitivity),
            onResetToDefault = { viewModel.setLeftStickSensitivity(overlayDefaults.leftStickSensitivity) }
        )
        }
        if ((!platform.isSega && !platform.isSaturn)) {
        if (touch) SliderItem(
            icon = Icons.Rounded.Gamepad,
            title = stringResource(R.string.settings_right_stick_sensitivity),
            subtitle = "${uiState.rightStickSensitivity}%",
            value = uiState.rightStickSensitivity.toFloat(),
            range = 50f..200f,
            steps = 14,
            onValueChange = { viewModel.setRightStickSensitivity(it.roundToInt()) },
            helpText = stringResource(R.string.settings_help_right_stick_sensitivity),
            onResetToDefault = { viewModel.setRightStickSensitivity(overlayDefaults.rightStickSensitivity) }
        )
        }
        ToggleItem(
            icon = Icons.Rounded.Gamepad,
            title = stringResource(R.string.settings_invert_left_stick),
            subtitle = stringResource(R.string.settings_invert_left_stick_desc),
            checked = uiState.invertLeftStick,
            onCheckedChange = viewModel::setInvertLeftStick,
            helpText = stringResource(R.string.settings_help_invert_left_stick),
            onResetToDefault = { viewModel.setInvertLeftStick(false) }
        )
        ToggleItem(
            icon = Icons.Rounded.Gamepad,
            title = stringResource(R.string.settings_invert_left_stick_horizontal),
            subtitle = stringResource(R.string.settings_invert_left_stick_horizontal_desc),
            checked = uiState.invertLeftStickHorizontal,
            onCheckedChange = viewModel::setInvertLeftStickHorizontal,
            helpText = stringResource(R.string.settings_help_invert_left_stick_horizontal),
            onResetToDefault = { viewModel.setInvertLeftStickHorizontal(false) }
        )
        if ((!platform.isSega && !platform.isSaturn)) {
        ToggleItem(
            icon = Icons.Rounded.Gamepad,
            title = stringResource(R.string.settings_invert_right_stick),
            subtitle = stringResource(R.string.settings_invert_right_stick_desc),
            checked = uiState.invertRightStick,
            onCheckedChange = viewModel::setInvertRightStick,
            helpText = stringResource(R.string.settings_help_invert_right_stick),
            onResetToDefault = { viewModel.setInvertRightStick(false) }
        )
        }
        if (platform.supportsAnalogControlSettings()) {
        ToggleItem(
            icon = Icons.Rounded.Gamepad,
            title = stringResource(R.string.settings_invert_right_stick_horizontal),
            subtitle = stringResource(R.string.settings_invert_right_stick_horizontal_desc),
            checked = uiState.invertRightStickHorizontal,
            onCheckedChange = viewModel::setInvertRightStickHorizontal,
            helpText = stringResource(R.string.settings_help_invert_right_stick_horizontal),
            onResetToDefault = { viewModel.setInvertRightStickHorizontal(false) }
        )
        }
    }
}

@Composable
private fun GamepadSection(uiState: SettingsUiState, platform: EmulationPlatform, viewModel: SettingsViewModel, actions: SettingsActions) {
    val defaults = SettingsDefaults
    val overlayDefaults = OverlayDefaults
    val touch = touchSettingsShown()
    val gamepadDeviceAssignments by GamepadManager.gamepadDeviceAssignmentsState.collectAsState()
    val ignoredGamepadDevices by GamepadManager.ignoredGamepadDevicesState.collectAsState()
    SettingsSection(title = stringResource(R.string.settings_gamepad_section)) {
        if (touch) ChoiceSection(
            title = stringResource(R.string.settings_gamepad_mode),
            options = listOf(
                1 to stringResource(R.string.settings_gamepad_mode_replace_touch),
                0 to stringResource(R.string.settings_gamepad_mode_touch_plus_gamepad)
            ),
            selectedValue = if (uiState.enableAutoGamepad) 1 else 0,
            onSelect = { viewModel.setEnableAutoGamepad(it == 1) },
            helpText = stringResource(R.string.settings_help_gamepad_mode),
            onResetToDefault = { viewModel.setEnableAutoGamepad(defaults.enableAutoGamepad) }
        )
        if (touch) SettingsInlineNote(text = stringResource(R.string.settings_gamepad_mode_desc))
        ToggleItem(
            icon = Icons.Rounded.SwapHoriz,
            title = stringResource(R.string.settings_gamepad_external_player_one),
            subtitle = stringResource(R.string.settings_gamepad_external_player_one_desc),
            checked = uiState.preferExternalGamepadPlayerOne,
            onCheckedChange = viewModel::setPreferExternalGamepadPlayerOne,
            helpText = stringResource(R.string.settings_help_gamepad_external_player_one),
            onResetToDefault = {
                viewModel.setPreferExternalGamepadPlayerOne(defaults.preferExternalGamepadPlayerOne)
            }
        )
        SettingsItem(
            icon = Icons.Rounded.Gamepad,
            label = stringResource(R.string.settings_gamepad_assignment_title),
            value = if (
                gamepadDeviceAssignments.isEmpty() &&
                ignoredGamepadDevices.isEmpty()
            ) {
                stringResource(R.string.settings_gamepad_assignment_auto)
            } else {
                stringResource(R.string.settings_gamepad_assignment_custom)
            },
            onClick = actions.onOpenGamepadAssignment,
            helpText = stringResource(R.string.settings_help_gamepad_assignment)
        )
        if (touch) ToggleItem(
            icon = Icons.Rounded.Visibility,
            title = stringResource(R.string.settings_gamepad_hide_overlay),
            subtitle = stringResource(R.string.settings_gamepad_hide_overlay_desc),
            checked = uiState.hideOverlayOnGamepad,
            onCheckedChange = viewModel::setHideOverlayOnGamepad,
            helpText = stringResource(R.string.settings_help_hide_overlay_on_gamepad),
            onResetToDefault = { viewModel.setHideOverlayOnGamepad(overlayDefaults.hideOverlayOnGamepad) }
        )
        if (platform.coreId == 0) {
        ToggleItem(
            icon = Icons.Rounded.Vibration,
            title = stringResource(R.string.settings_pad_vibration),
            subtitle = stringResource(R.string.settings_pad_vibration_desc),
            checked = uiState.padVibration,
            onCheckedChange = viewModel::setPadVibration,
            helpText = stringResource(R.string.settings_help_pad_vibration),
            onResetToDefault = { viewModel.setPadVibration(defaults.padVibration) }
        )
        }
        ToggleItem(
            icon = Icons.Rounded.Vibration,
            title = stringResource(R.string.settings_gamepad_button_haptics),
            subtitle = stringResource(R.string.settings_gamepad_button_haptics_desc),
            checked = uiState.gamepadButtonHaptics,
            onCheckedChange = viewModel::setGamepadButtonHaptics,
            helpText = stringResource(R.string.settings_help_gamepad_button_haptics),
            onResetToDefault = { viewModel.setGamepadButtonHaptics(defaults.gamepadButtonHaptics) }
        )
        if (platform.coreId == 0) {
        SliderItem(
            icon = Icons.Rounded.Vibration,
            title = stringResource(R.string.settings_pad_vibration_strength),
            subtitle = "${uiState.padVibrationStrength}%",
            valueLabel = { "${it.roundToInt()}%" },
            value = uiState.padVibrationStrength.toFloat(),
            range = 0f..150f,
            steps = 0,
            onValueChange = { viewModel.setPadVibrationStrength(it.roundToInt()) },
            helpText = stringResource(R.string.settings_help_pad_vibration_strength),
            onResetToDefault = { viewModel.setPadVibrationStrength(defaults.padVibrationStrength) }
        )
        }
        if (platform.coreId == 0) {
        ActionItem(
            icon = Icons.Rounded.Vibration,
            title = stringResource(R.string.settings_pad_vibration_test),
            subtitle = stringResource(R.string.settings_pad_vibration_test_desc),
            actionIcon = Icons.Rounded.PlayArrow,
            actionLabel = stringResource(R.string.settings_pad_vibration_test_action),
            onClick = { viewModel.testPadVibration(uiState.padVibrationStrength, 320L) },
            helpText = stringResource(R.string.settings_help_pad_vibration_test)
        )
        }
        if (platform.coreId == 0) {
        ToggleItem(
            icon = Icons.Rounded.Vibration,
            title = stringResource(R.string.settings_pad_vibration_fallback),
            subtitle = stringResource(R.string.settings_pad_vibration_fallback_desc),
            checked = uiState.padVibrationFallback,
            onCheckedChange = viewModel::setPadVibrationFallback,
            helpText = stringResource(R.string.settings_help_pad_vibration_fallback),
            onResetToDefault = { viewModel.setPadVibrationFallback(defaults.padVibrationFallback) }
        )
        }
        SliderItem(
            icon = Icons.Rounded.Tune,
            title = stringResource(R.string.settings_gamepad_stick_deadzone),
            subtitle = "${uiState.gamepadStickDeadzone}%",
            value = uiState.gamepadStickDeadzone.toFloat(),
            range = 0f..35f,
            steps = 6,
            onValueChange = { viewModel.setGamepadStickDeadzone(it.roundToInt()) },
            helpText = stringResource(R.string.settings_help_gamepad_stick_deadzone),
            onResetToDefault = { viewModel.setGamepadStickDeadzone(defaults.gamepadStickDeadzone) }
        )
        SliderItem(
            icon = Icons.Rounded.Gamepad,
            title = stringResource(R.string.settings_gamepad_left_stick_sensitivity),
            subtitle = "${uiState.gamepadLeftStickSensitivity}%",
            value = uiState.gamepadLeftStickSensitivity.toFloat(),
            range = 50f..200f,
            steps = 14,
            onValueChange = { viewModel.setGamepadLeftStickSensitivity(it.roundToInt()) },
            helpText = stringResource(R.string.settings_help_gamepad_left_stick_sensitivity),
            onResetToDefault = { viewModel.setGamepadLeftStickSensitivity(defaults.gamepadLeftStickSensitivity) }
        )
        if ((!platform.isSega && !platform.isSaturn)) {
        SliderItem(
            icon = Icons.Rounded.Gamepad,
            title = stringResource(R.string.settings_gamepad_right_stick_sensitivity),
            subtitle = "${uiState.gamepadRightStickSensitivity}%",
            value = uiState.gamepadRightStickSensitivity.toFloat(),
            range = 50f..200f,
            steps = 14,
            onValueChange = { viewModel.setGamepadRightStickSensitivity(it.roundToInt()) },
            helpText = stringResource(R.string.settings_help_gamepad_right_stick_sensitivity),
            onResetToDefault = { viewModel.setGamepadRightStickSensitivity(defaults.gamepadRightStickSensitivity) }
        )
        }
        // Stick tuning only matters on consoles whose pads have analog sticks.
        if (platform.supportsAnalogControlSettings()) {
            GamepadStickTuningRows(uiState = uiState, defaults = defaults, viewModel = viewModel)
        }
    }
}

@Composable
private fun GamepadMappingSection(uiState: SettingsUiState, platform: EmulationPlatform, viewModel: SettingsViewModel, actions: SettingsActions, tabState: SettingsTabState) {
    val gamepadActions = remember { GamepadManager.mappableButtonActions() }
    var selectedGamepadPadIndex by tabState.gamepadPadIndex
    var selectedGamepadProfile by tabState.gamepadProfile
    if (platform.usesPlatformTouchLayouts) SegaGlobalGamepadSettings(platform)
    else SettingsSection(title = stringResource(R.string.settings_gamepad_mapping_title)) {
        val arcadeProfileSelected = selectedGamepadProfile == 1
        val visibleGamepadActions = remember(arcadeProfileSelected, gamepadActions) {
            if (arcadeProfileSelected) gamepadActions.orderedForArcadeDisplay()
            else gamepadActions
        }
        val selectedBindings = (
            if (arcadeProfileSelected) uiState.gamepadArcadeBindingsByPad
            else uiState.gamepadBindingsByPad
            )[selectedGamepadPadIndex].orEmpty()
        val connectedControllerName = GamepadManager.connectedControllerName(selectedGamepadPadIndex)
        FadingLazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .tvFocusGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 4.dp)
        ) {
            items(listOf(0, 1)) { padIndex ->
                val interactionSource = remember { MutableInteractionSource() }
                FilterChip(
                    shape = neonChipShape(),
                    selected = selectedGamepadPadIndex == padIndex,
                    onClick = { selectedGamepadPadIndex = padIndex },
                    interactionSource = interactionSource,
                    colors = premiumFilterChipColors(),
                    label = { Text(gamepadPlayerLabel(padIndex)) }
                )
            }
        }
        FadingLazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .tvFocusGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 4.dp)
        ) {
            items(listOf(0, 1)) { profile ->
                val interactionSource = remember { MutableInteractionSource() }
                FilterChip(
                    shape = neonChipShape(),
                    selected = selectedGamepadProfile == profile,
                    onClick = { selectedGamepadProfile = profile },
                    interactionSource = interactionSource,
                    colors = premiumFilterChipColors(),
                    label = {
                        Text(
                            stringResource(
                                if (profile == 1) R.string.settings_gamepad_profile_arcade
                                else R.string.settings_gamepad_profile_dreamcast
                            )
                        )
                    }
                )
            }
        }
        SettingsInlineNote(stringResource(R.string.settings_gamepad_profile_desc))
        SettingsInlineNote(
            text = connectedControllerName?.let {
                stringResource(
                    R.string.settings_gamepad_mapping_player_connected,
                    gamepadPlayerLabel(selectedGamepadPadIndex),
                    it
                )
            } ?: stringResource(
                R.string.settings_gamepad_mapping_player_disconnected,
                gamepadPlayerLabel(selectedGamepadPadIndex)
            )
        )
        for (action in visibleGamepadActions) {
            val isCustomBinding = selectedBindings.containsKey(action.id)
            GamepadBindingRow(
                title = gamepadActionLabel(action.id, arcade = arcadeProfileSelected),
                value = GamepadManager.bindingLabel(selectedGamepadPadIndex, action.id, selectedBindings)
                    ?: stringResource(R.string.settings_not_set),
                autoLabel = if (isCustomBinding || action.defaultKeyCodes.isEmpty()) null else {
                    stringResource(R.string.settings_gamepad_mapping_auto_format)
                },
                onBindClick = { actions.onRequestGamepadBinding(selectedGamepadPadIndex, action.id) },
                onClearClick = if (isCustomBinding) {
                    {
                        viewModel.clearGamepadBinding(
                            selectedGamepadPadIndex,
                            action.id,
                            arcade = arcadeProfileSelected
                        )
                    }
                } else {
                    null
                }
            )
        }
        SettingsItem(
            icon = Icons.Rounded.SettingsSuggest,
            label = stringResource(R.string.settings_gamepad_mapping_reset_title),
            value = stringResource(R.string.settings_gamepad_mapping_reset_desc),
            onClick = {
                viewModel.resetGamepadBindingsForPad(
                    selectedGamepadPadIndex,
                    arcade = arcadeProfileSelected
                )
            }
        )
    }
}

@Composable
private fun CoreInputSection() {
    SettingsSection(title = stringResource(R.string.settings_core_input)) {
        var coreControlsVersion by remember { mutableIntStateOf(0) }
        CoreOptionSettingsRows(
            options = remember { EchDcCoreOptions.inputOptions() },
            version = coreControlsVersion,
            onValueChange = { key, value ->
                NativeApp.setCoreOption(key, value)
                coreControlsVersion++
            }
        )
        CoreOptionSettingsRows(
            options = remember { EchDcCoreOptions.expansionsOptions() },
            version = coreControlsVersion,
            onValueChange = { key, value ->
                NativeApp.setCoreOption(key, value)
                coreControlsVersion++
            }
        )
    }
}

@Composable
private fun GamepadBindingRow(
    title: String,
    value: String,
    autoLabel: String?,
    onBindClick: () -> Unit,
    onClearClick: (() -> Unit)?
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = neonShape(18.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = com.sbro.emucoreh.ui.common.LocalSettingItemInset.current)
            .gamepadFocusableCard(
                shape = shape,
                interactionSource = interactionSource,
                addFocusTarget = false
            ),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f),
        interactionSource = interactionSource,
        onClick = onBindClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(neonShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Gamepad,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    autoLabel?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            onClearClick?.let {
                TextButton(onClick = it) {
                    Text(stringResource(R.string.settings_gamepad_mapping_clear))
                }
            }
        }
    }
}

@Composable
private fun touchHapticsPresetOptions(): List<Pair<Int, String>> = listOf(
    AppPreferences.TOUCH_HAPTICS_PRESET_SOFT to stringResource(R.string.settings_touch_haptics_preset_soft),
    AppPreferences.TOUCH_HAPTICS_PRESET_BALANCED to stringResource(R.string.settings_touch_haptics_preset_balanced),
    AppPreferences.TOUCH_HAPTICS_PRESET_CRISP to stringResource(R.string.settings_touch_haptics_preset_crisp),
    AppPreferences.TOUCH_HAPTICS_PRESET_STRONG to stringResource(R.string.settings_touch_haptics_preset_strong)
)

@Composable
private fun gyroModeOptions(stickTarget: Int = AppPreferences.GYRO_STICK_RIGHT): List<Pair<Int, String>> = listOf(
    AppPreferences.GYRO_MODE_OFF to stringResource(R.string.settings_gyro_off),
    AppPreferences.GYRO_MODE_AIM to stringResource(
        if (stickTarget == AppPreferences.GYRO_STICK_LEFT) R.string.settings_gyro_aim_left else R.string.settings_gyro_aim
    ),
    AppPreferences.GYRO_MODE_STEERING to stringResource(R.string.settings_gyro_steering),
    AppPreferences.GYRO_MODE_LIGHT_GUN to stringResource(R.string.settings_gyro_mode_light_gun)
)

/** Negative dead zone, anti-dead zone and response curve for each gamepad stick. */
@Composable
private fun GamepadStickTuningRows(uiState: SettingsUiState, defaults: SettingsSnapshot, viewModel: SettingsViewModel) {
    SliderItem(
        icon = Icons.Rounded.Tune,
        title = stringResource(R.string.settings_gamepad_left_stick_negative_deadzone),
        subtitle = "${uiState.gamepadLeftStickNegativeDeadzone}%",
        value = uiState.gamepadLeftStickNegativeDeadzone.toFloat(),
        range = 0f..AppPreferences.GAMEPAD_STICK_NEGATIVE_DEADZONE_MAX.toFloat(),
        steps = AppPreferences.GAMEPAD_STICK_NEGATIVE_DEADZONE_MAX - 1,
        onValueChange = { viewModel.setGamepadLeftStickNegativeDeadzone(it.roundToInt()) },
        helpText = stringResource(R.string.settings_help_gamepad_stick_negative_deadzone),
        onResetToDefault = { viewModel.setGamepadLeftStickNegativeDeadzone(defaults.gamepadLeftStickNegativeDeadzone) }
    )
    SliderItem(
        icon = Icons.Rounded.Tune,
        title = stringResource(R.string.settings_gamepad_right_stick_negative_deadzone),
        subtitle = "${uiState.gamepadRightStickNegativeDeadzone}%",
        value = uiState.gamepadRightStickNegativeDeadzone.toFloat(),
        range = 0f..AppPreferences.GAMEPAD_STICK_NEGATIVE_DEADZONE_MAX.toFloat(),
        steps = AppPreferences.GAMEPAD_STICK_NEGATIVE_DEADZONE_MAX - 1,
        onValueChange = { viewModel.setGamepadRightStickNegativeDeadzone(it.roundToInt()) },
        helpText = stringResource(R.string.settings_help_gamepad_stick_negative_deadzone),
        onResetToDefault = { viewModel.setGamepadRightStickNegativeDeadzone(defaults.gamepadRightStickNegativeDeadzone) }
    )
    SliderItem(
        icon = Icons.Rounded.Tune,
        title = stringResource(R.string.settings_gamepad_left_stick_anti_deadzone),
        subtitle = "${uiState.gamepadLeftStickAntiDeadzone}%",
        value = uiState.gamepadLeftStickAntiDeadzone.toFloat(),
        range = 0f..AppPreferences.GAMEPAD_STICK_ANTI_DEADZONE_MAX.toFloat(),
        steps = AppPreferences.GAMEPAD_STICK_ANTI_DEADZONE_MAX - 1,
        onValueChange = { viewModel.setGamepadLeftStickAntiDeadzone(it.roundToInt()) },
        helpText = stringResource(R.string.settings_help_gamepad_stick_anti_deadzone),
        onResetToDefault = { viewModel.setGamepadLeftStickAntiDeadzone(defaults.gamepadLeftStickAntiDeadzone) }
    )
    SliderItem(
        icon = Icons.Rounded.Tune,
        title = stringResource(R.string.settings_gamepad_right_stick_anti_deadzone),
        subtitle = "${uiState.gamepadRightStickAntiDeadzone}%",
        value = uiState.gamepadRightStickAntiDeadzone.toFloat(),
        range = 0f..AppPreferences.GAMEPAD_STICK_ANTI_DEADZONE_MAX.toFloat(),
        steps = AppPreferences.GAMEPAD_STICK_ANTI_DEADZONE_MAX - 1,
        onValueChange = { viewModel.setGamepadRightStickAntiDeadzone(it.roundToInt()) },
        helpText = stringResource(R.string.settings_help_gamepad_stick_anti_deadzone),
        onResetToDefault = { viewModel.setGamepadRightStickAntiDeadzone(defaults.gamepadRightStickAntiDeadzone) }
    )
    SliderItem(
        icon = Icons.Rounded.Gamepad,
        title = stringResource(R.string.settings_gamepad_left_stick_curve),
        subtitle = "${uiState.gamepadLeftStickCurve}%",
        value = uiState.gamepadLeftStickCurve.toFloat(),
        range = AppPreferences.GAMEPAD_STICK_CURVE_MIN.toFloat()..AppPreferences.GAMEPAD_STICK_CURVE_MAX.toFloat(),
        steps = AppPreferences.GAMEPAD_STICK_CURVE_MAX - AppPreferences.GAMEPAD_STICK_CURVE_MIN - 1,
        onValueChange = { viewModel.setGamepadLeftStickCurve(it.roundToInt()) },
        helpText = stringResource(R.string.settings_help_gamepad_stick_curve),
        onResetToDefault = { viewModel.setGamepadLeftStickCurve(defaults.gamepadLeftStickCurve) }
    )
    SliderItem(
        icon = Icons.Rounded.Gamepad,
        title = stringResource(R.string.settings_gamepad_right_stick_curve),
        subtitle = "${uiState.gamepadRightStickCurve}%",
        value = uiState.gamepadRightStickCurve.toFloat(),
        range = AppPreferences.GAMEPAD_STICK_CURVE_MIN.toFloat()..AppPreferences.GAMEPAD_STICK_CURVE_MAX.toFloat(),
        steps = AppPreferences.GAMEPAD_STICK_CURVE_MAX - AppPreferences.GAMEPAD_STICK_CURVE_MIN - 1,
        onValueChange = { viewModel.setGamepadRightStickCurve(it.roundToInt()) },
        helpText = stringResource(R.string.settings_help_gamepad_stick_curve),
        onResetToDefault = { viewModel.setGamepadRightStickCurve(defaults.gamepadRightStickCurve) }
    )
}
