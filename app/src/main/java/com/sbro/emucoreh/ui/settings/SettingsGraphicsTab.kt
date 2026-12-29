// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.settings

import android.view.Display
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.EchDcCoreOptions
import com.sbro.emucoreh.core.EmulationPlatform
import com.sbro.emucoreh.core.EmulatorBridge
import com.sbro.emucoreh.core.NativeApp
import com.sbro.emucoreh.core.RendererDefaults
import com.sbro.emucoreh.core.buildUpscaleOptions
import com.sbro.emucoreh.core.normalizeUpscaleForPlatform
import com.sbro.emucoreh.core.supportsInternalResolution
import com.sbro.emucoreh.core.upscaleKeyToMultiplier
import com.sbro.emucoreh.core.upscaleMultiplierKey
import com.sbro.emucoreh.data.DisplayCrop
import com.sbro.emucoreh.ui.emulation.SecondaryDisplaySettingsRows

internal fun LazyListScope.graphicsTab(
    uiState: SettingsUiState,
    platform: EmulationPlatform,
    gpuDriverSupported: Boolean,
    viewModel: SettingsViewModel,
    actions: SettingsActions
) {
    if (settingsCoreOptionSectionVisible(platform, "video")) settingsPart("graphics-core") {
        SettingsSection(title = platformLabel(platform)) {
            SegaCoreOptionRows(platform, category = "video")
        }
    }
    settingsPart("graphics") { GraphicsSection(uiState, platform, gpuDriverSupported, viewModel, actions) }
}

@Composable
private fun GraphicsSection(
    uiState: SettingsUiState,
    platform: EmulationPlatform,
    gpuDriverSupported: Boolean,
    viewModel: SettingsViewModel,
    actions: SettingsActions
) {
    val defaults = SettingsDefaults
    SettingsSection(title = stringResource(R.string.settings_graphics_tab)) {
        if (platform.coreId == 0 || platform.isSega) {
        val rendererOptions = if (platform.isSega) {
            // ECH-MD always emulates on the CPU, but its
            // frames are presented through one of our GPU
            // output backends.
            listOf(
                12 to stringResource(R.string.settings_renderer_opengl),
                14 to stringResource(R.string.settings_renderer_vulkan)
            )
        } else {
            listOf(
                12 to stringResource(R.string.settings_renderer_opengl),
                14 to stringResource(R.string.settings_renderer_vulkan),
                13 to stringResource(R.string.settings_renderer_software)
            )
        }
        ChoiceSection(
            title = stringResource(R.string.settings_renderer),
            options = rendererOptions,
            selectedValue = RendererDefaults.normalizeAndroidRenderer(uiState.renderer)
                .let { if (platform.isSega && it == RendererDefaults.SOFTWARE) RendererDefaults.OPENGL else it },
            onSelect = viewModel::setRenderer,
            helpText = stringResource(R.string.settings_help_renderer),
            onResetToDefault = { viewModel.setRenderer(defaults.renderer) }
        )
        }
        if (platform.coreId == 0 &&
            gpuDriverSupported) {
            SettingsItem(
                icon = Icons.Rounded.Tune,
                label = stringResource(R.string.settings_gpu_driver_manager_title),
                value = uiState.installedGpuDrivers.firstOrNull { it.mainLibraryPath == uiState.customDriverPath }?.name
                    ?: stringResource(R.string.settings_gpu_driver_system),
                onClick = { actions.onOpenGpuDriverManager?.invoke() },
                helpText = stringResource(R.string.settings_help_gpu_driver),
                enabled = actions.onOpenGpuDriverManager != null,
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                )
            )
        }
        ChoiceSection(
            title = stringResource(R.string.settings_aspect_ratio),
            options = listOf(
                1 to stringResource(R.string.settings_aspect_ratio_auto),
                2 to stringResource(R.string.settings_aspect_ratio_43),
                3 to stringResource(R.string.settings_aspect_ratio_169),
                4 to stringResource(R.string.settings_aspect_ratio_107),
                0 to stringResource(R.string.emulation_aspect_stretch)
            ),
            selectedValue = uiState.aspectRatio,
            onSelect = viewModel::setAspectRatio,
            helpText = stringResource(R.string.settings_help_aspect_ratio),
            onResetToDefault = { viewModel.setAspectRatio(defaults.aspectRatio) }
        )
        // Internal resolution is the app-level "Image Quality"
        // setting. Exposing the raw core option here (1x, 2x, ...)
        // duplicated the setting under a different name than the
        // in-game menu / game manager, and persisted a global
        // core-option override that shadowed per-game values.
        if (platform.supportsInternalResolution) {
        ChoiceSection(
            title = stringResource(R.string.settings_upscale),
            options = buildUpscaleOptions(
                stringResource(R.string.settings_upscale_native),
                EmulatorBridge.getMaxUpscaleMultiplier(uiState.renderer, platform)
            ),
            selectedValue = upscaleMultiplierKey(normalizeUpscaleForPlatform(uiState.upscaleMultiplier, platform)),
            onSelect = { key ->
                viewModel.setUpscaleMultiplier(upscaleKeyToMultiplier(key))
            },
            helpText = stringResource(R.string.settings_help_upscale),
            onResetToDefault = {
                viewModel.setUpscaleMultiplier(normalizeUpscaleForPlatform(defaults.upscaleMultiplier, platform))
            }
        )
        }
        ChoiceSection(
            title = stringResource(R.string.settings_display_crop),
            options = DisplayCrop.PRESET_PIXELS.map { it to stringResource(R.string.settings_display_crop_pixels, it) },
            selectedValue = uiState.displayCrop.presetPixels,
            onSelect = { viewModel.setDisplayCrop(DisplayCrop.uniform(it)) },
            helpText = stringResource(R.string.settings_display_crop_desc),
            onResetToDefault = { viewModel.setDisplayCrop(defaults.displayCrop) }
        )
        var coreGraphicsVersion by remember { mutableIntStateOf(0) }
        ToggleItem(
            icon = Icons.Rounded.AutoFixHigh,
            title = stringResource(R.string.settings_retroarch_shaders),
            subtitle = stringResource(R.string.settings_retroarch_shaders_desc),
            checked = uiState.shaderChainEnabled,
            onCheckedChange = viewModel::setShaderChainEnabled,
            helpText = stringResource(R.string.settings_help_retroarch_shaders),
            onResetToDefault = { viewModel.setShaderChainEnabled(false) }
        )
        ShaderPresetSelector(
            title = stringResource(R.string.settings_shader_preset),
            presets = uiState.shaderPresets,
            selectedPath = uiState.shaderChainPreset,
            onSelect = viewModel::setShaderChainPreset,
            onRemove = viewModel::removeShaderPresets,
            helpText = stringResource(R.string.settings_help_shader_preset)
        )
        ShaderPackDownloadItem(
            installed = uiState.isShaderPackInstalled,
            busy = uiState.isShaderPackBusy,
            progress = uiState.shaderPackProgress,
            onClick = viewModel::downloadOfficialShaderPack
        )
        SettingsItem(
            icon = Icons.Rounded.FolderOpen,
            label = stringResource(R.string.settings_shader_pack_import),
            value = stringResource(R.string.settings_shader_pack_import_desc),
            onClick = actions.launchShaderPackPicker
        )
        CoreOptionSettingsRows(
            options = remember(platform) { if (platform.coreId != 0) emptyList() else EchDcCoreOptions.videoOptions() },
            version = coreGraphicsVersion,
            onValueChange = { key, value ->
                NativeApp.setCoreOption(key, value)
                coreGraphicsVersion++
            }
        )
        CoreOptionSettingsRows(
            options = remember(platform) { if (platform.coreId != 0) emptyList() else EchDcCoreOptions.performanceOptions() },
            version = coreGraphicsVersion,
            onValueChange = { key, value ->
                NativeApp.setCoreOption(key, value)
                coreGraphicsVersion++
            }
        )
    }
}

internal fun LazyListScope.dualScreenTab(secondaryDisplay: Display?) {
    if (secondaryDisplay != null) settingsPart("dual-screen") {
        SettingsSection(title = stringResource(R.string.settings_dual_screen_tab)) {
            SecondaryDisplaySettingsRows(secondaryDisplay, Modifier.padding(horizontal = 16.dp))
        }
    }
}
