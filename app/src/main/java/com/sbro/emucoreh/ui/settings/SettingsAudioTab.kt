// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.settings

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.AudioDefaults
import com.sbro.emucoreh.core.EmulationPlatform
import kotlin.math.roundToInt

internal fun LazyListScope.audioTab(uiState: SettingsUiState, platform: EmulationPlatform, viewModel: SettingsViewModel) {
    if (platform.isSega) settingsPart("audio-core") { SegaCoreOptionRows(platform, category = "audio") }
    settingsPart("audio-control") { AudioControlSection(uiState, viewModel) }
    settingsPart("audio-output") { AudioOutputSection(uiState, viewModel) }
}

@Composable
private fun AudioControlSection(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    val defaults = SettingsDefaults
    SettingsSection(title = stringResource(R.string.settings_audio_control)) {
        ToggleItem(
            icon = Icons.AutoMirrored.Rounded.VolumeOff,
            title = stringResource(R.string.settings_audio_mute),
            subtitle = stringResource(R.string.settings_audio_mute_desc),
            checked = uiState.audioMuted,
            onCheckedChange = viewModel::setAudioMuted,
            helpText = stringResource(R.string.settings_help_audio_mute),
            onResetToDefault = { viewModel.setAudioMuted(defaults.audioMuted) }
        )
        SliderItem(
            icon = Icons.AutoMirrored.Rounded.VolumeUp,
            title = stringResource(R.string.settings_audio_volume),
            subtitle = "${uiState.audioVolume}%",
            value = uiState.audioVolume.toFloat(),
            range = AudioDefaults.VOLUME_MIN.toFloat()..AudioDefaults.VOLUME_MAX.toFloat(),
            steps = 0,
            onValueChange = { viewModel.setAudioVolume(it.roundToInt()) },
            valueLabel = { "${it.roundToInt()}%" },
            helpText = stringResource(R.string.settings_help_audio_volume),
            onResetToDefault = { viewModel.setAudioVolume(defaults.audioVolume) }
        )
    }
}

@Composable
private fun AudioOutputSection(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    val defaults = SettingsDefaults
    SettingsSection(title = stringResource(R.string.settings_audio_output)) {
        SliderItem(
            icon = Icons.Rounded.GraphicEq,
            title = stringResource(R.string.settings_audio_output_latency),
            subtitle = "${uiState.audioOutputLatencyMs} ms",
            value = uiState.audioOutputLatencyMs.toFloat(),
            range = AudioDefaults.OUTPUT_LATENCY_MS_MIN.toFloat()..
                AudioDefaults.OUTPUT_LATENCY_MS_MAX.toFloat(),
            steps = 0,
            onValueChange = { viewModel.setAudioOutputLatencyMs(it.roundToInt()) },
            valueLabel = { "${it.roundToInt()} ms" },
            helpText = stringResource(R.string.settings_help_audio_output_latency),
            onResetToDefault = {
                viewModel.setAudioOutputLatencyMs(defaults.audioOutputLatencyMs)
            }
        )
        ToggleItem(
            icon = Icons.Rounded.Speed,
            title = stringResource(R.string.settings_audio_minimal_latency),
            subtitle = stringResource(R.string.settings_audio_minimal_latency_desc),
            checked = uiState.audioMinimalOutputLatency,
            onCheckedChange = viewModel::setAudioMinimalOutputLatency,
            helpText = stringResource(R.string.settings_help_audio_minimal_latency),
            onResetToDefault = {
                viewModel.setAudioMinimalOutputLatency(defaults.audioMinimalOutputLatency)
            }
        )
    }
}
