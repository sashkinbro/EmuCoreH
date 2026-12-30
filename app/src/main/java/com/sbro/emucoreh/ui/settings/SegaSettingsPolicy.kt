// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.settings

import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.EmulationPlatform
import com.sbro.emucoreh.core.supportsInternalResolution
import com.sbro.emucoreh.data.GameMenuTabId

/** Only unsupported system tabs are hidden; shared tab content uses individual option gates. */
internal fun segaSettingsTabAvailable(tab: String): Boolean = tab !in setOf("Network", "Arcade")

internal fun EmulationPlatform.supportsAnalogControlSettings(): Boolean = coreId == 0 || isModel3

internal fun settingsCoreOptionSectionVisible(platform: EmulationPlatform, category: String): Boolean =
    com.sbro.emucoreh.core.ConsoleCoreOptions.options(platform, category).isNotEmpty()

internal fun gameMenuCustomizationTabAvailable(platform: EmulationPlatform, tab: GameMenuTabId): Boolean =
    when (tab) {
        GameMenuTabId.CHEATS -> platform.coreId == 0 || platform.isSega
        GameMenuTabId.ACHIEVEMENTS -> platform.supportsAchievements
        else -> true
    }

/** Search must expose the same core capabilities as the settings rows it opens. */
internal fun settingsSearchEntryAvailable(platform: EmulationPlatform, tab: String, title: Int): Boolean {
    if (title in saturnSearchSettings) return platform.isSaturn
    if (title == R.string.model3_cpu_jit) return platform.isModel3
    if (platform.coreId == 0) return true
    if (title == R.string.settings_upscale) return segaSettingsTabAvailable(tab) && platform.supportsInternalResolution
    if (!segaSettingsTabAvailable(tab) || title in echDcOnlySearchSettings) return false
    if (title == R.string.settings_renderer && platform.isSaturn) return false
    if (title == R.string.settings_renderer && platform.isModel3) return false
    if (title == R.string.controls_hold_start && platform.isModel3) return false
    return platform.supportsAnalogControlSettings() || title !in analogSearchSettings
}

private val saturnSearchSettings = setOf(
    R.string.saturn_addon_cart,
    R.string.saturn_cd_image_cache,
    R.string.saturn_midsync
)

private val analogSearchSettings = setOf(
    R.string.settings_touchscreen_left_stick, R.string.settings_touchscreen_left_stick_sensitivity,
    R.string.settings_touchscreen_right_stick, R.string.settings_touchscreen_right_stick_sensitivity,
    R.string.settings_left_stick_sensitivity, R.string.settings_right_stick_sensitivity,
    R.string.settings_invert_right_stick, R.string.settings_invert_right_stick_horizontal,
    R.string.settings_gamepad_right_stick_sensitivity,
    R.string.settings_mouse_aim_mode, R.string.settings_mouse_sensitivity
)

private val echDcOnlySearchSettings = setOf(
    R.string.settings_gpu_driver_manager_title,
    R.string.settings_racing_mode,
    R.string.settings_gyro_mode, R.string.settings_gyro_mode_light_gun, R.string.settings_gyro_stick,
    R.string.settings_arcade_device_player_1, R.string.settings_arcade_device_player_2,
    R.string.settings_light_gun_aim, R.string.settings_light_gun_cursor,
    R.string.settings_gyro_sensitivity, R.string.settings_gyro_smoothing,
    R.string.settings_gyro_invert_x, R.string.settings_gyro_invert_y,
    R.string.settings_pad_vibration, R.string.settings_pad_vibration_strength,
    R.string.settings_pad_vibration_test, R.string.settings_pad_vibration_fallback
)
