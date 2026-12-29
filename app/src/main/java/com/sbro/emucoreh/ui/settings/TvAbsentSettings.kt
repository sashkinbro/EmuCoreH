// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.settings

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.view.InputDevice
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.getSystemService
import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.LocalTvUiEnvironment

/** Asked of the devices themselves: the system image of a TV may claim a touchscreen that is not there. */
internal fun hasTouchscreen(): Boolean =
    InputDevice.getDeviceIds().any { InputDevice.getDevice(it)?.supportsSource(InputDevice.SOURCE_TOUCHSCREEN) == true }

/** Whether the options of the on-screen controls are of any use here. */
@Composable
internal fun touchSettingsShown(): Boolean {
    val tv = LocalTvUiEnvironment.current.enabled
    return remember(tv) { !tv || hasTouchscreen() }
}

/** Whether the options of the gyroscope are of any use here. */
@Composable
internal fun gyroSettingsShown(): Boolean {
    val tv = LocalTvUiEnvironment.current.enabled
    val context = LocalContext.current
    return remember(tv, context) { !tv || context.hasGyroscope() }
}

internal fun Context.hasGyroscope(): Boolean =
    getSystemService<SensorManager>()?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null

/** The names of the settings that are not shown here, for the search. */
@Composable
internal fun absentSettingTitles(): Set<Int> {
    val television = LocalTvUiEnvironment.current.launchedFromTv
    val touch = touchSettingsShown()
    val gyroscope = gyroSettingsShown()
    return remember(television, touch, gyroscope) { tvAbsentTitles(television, touch, gyroscope) }
}

/**
 * The settings that would do nothing in the TV interface: a [television] does not turn, and most have neither
 * a touchscreen nor a gyroscope. A phone or tablet with the TV interface turned on keeps them all.
 */
internal fun tvAbsentTitles(television: Boolean, touchscreen: Boolean, gyroscope: Boolean): Set<Int> = buildSet {
    if (television) addAll(SCREEN_TITLES)
    if (!touchscreen) addAll(TOUCH_TITLES)
    if (!gyroscope) addAll(GYRO_TITLES)
}

private val SCREEN_TITLES = setOf(
    R.string.settings_orientation_lock,
    R.string.settings_emulation_both_orientations,
    R.string.settings_respect_display_cutout
)

private val TOUCH_TITLES = setOf(
    R.string.settings_floating_quick_actions,
    R.string.settings_overlay_scale,
    R.string.settings_overlay_opacity,
    R.string.settings_edit_global_controls,
    R.string.settings_touchscreen_left_stick,
    R.string.settings_touchscreen_left_stick_sensitivity,
    R.string.game_menu_handle_gestures,
    R.string.game_menu_handle_side,
    R.string.game_menu_handle_size,
    R.string.game_menu_handle_opacity,
    R.string.touch_control_creator_settings_entry,
    R.string.settings_touchscreen_right_stick,
    R.string.settings_touchscreen_right_stick_sensitivity,
    R.string.settings_racing_mode,
    R.string.settings_left_stick_sensitivity,
    R.string.settings_right_stick_sensitivity,
    R.string.settings_gamepad_mode,
    R.string.settings_gamepad_hide_overlay,
    R.string.settings_touch_haptics,
    R.string.settings_touch_haptics_preset,
    R.string.settings_touch_haptics_strength,
    R.string.settings_touch_haptics_test
)

private val GYRO_TITLES = setOf(
    R.string.settings_gyro_mode,
    R.string.settings_gyro_mode_light_gun,
    R.string.settings_gyro_stick,
    R.string.settings_gyro_sensitivity,
    R.string.settings_gyro_smoothing,
    R.string.settings_gyro_invert_x,
    R.string.settings_gyro_invert_y
)
