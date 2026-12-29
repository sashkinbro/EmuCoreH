// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.settings

import android.widget.Toast
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.EchDcCoreOptions
import com.sbro.emucoreh.core.EmulationPlatform
import com.sbro.emucoreh.core.NativeApp
import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.data.AppPreferences.Companion.FPS_OVERLAY_MODE_DETAILED
import com.sbro.emucoreh.data.AppPreferences.Companion.FPS_OVERLAY_MODE_SIMPLE
import com.sbro.emucoreh.data.PerformanceOverlayMetrics
import com.sbro.emucoreh.ui.common.FadingLazyRow
import com.sbro.emucoreh.ui.common.NameAndChoices
import com.sbro.emucoreh.ui.common.TitleWithHelp
import com.sbro.emucoreh.ui.common.nameFocus
import com.sbro.emucoreh.ui.common.premiumFilterChipColors
import com.sbro.emucoreh.ui.common.tvFocusGroup
import com.sbro.emucoreh.ui.theme.neon.neonChipShape
import com.sbro.emucoreh.ui.theme.style.FilterChip
import kotlin.math.roundToInt

internal fun LazyListScope.emulationTab(uiState: SettingsUiState, platform: EmulationPlatform, viewModel: SettingsViewModel) {
    if (platform.isModel3) settingsPart("emulation-model3") {
        Model3SettingsInfo(showNativeVideo = false, showCabinetSetup = true)
    }
    settingsPart("emulation-stats") { PerformanceStatsSection(uiState, viewModel) }
    settingsPart("emulation-system") { SystemOptionsSection(platform) }
}

@Composable
private fun PerformanceStatsSection(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    val defaults = SettingsDefaults
    SettingsSection(title = stringResource(R.string.emulation_performance_stats)) {
        ToggleItem(
            icon = Icons.Rounded.Speed,
            title = stringResource(R.string.settings_show_fps),
            subtitle = stringResource(R.string.settings_show_fps_desc),
            checked = uiState.showFps,
            onCheckedChange = viewModel::setShowFps,
            helpText = stringResource(R.string.settings_help_show_fps),
            onResetToDefault = { viewModel.setShowFps(defaults.showFps) }
        )
        ChoiceSection(
            title = stringResource(R.string.settings_target_fps),
            options = com.sbro.emucoreh.core.FrameRateChoices.values.map { rate ->
                rate to if (rate == 0) stringResource(R.string.settings_aspect_ratio_auto) else "$rate Hz"
            },
            selectedValue = uiState.targetFps,
            onSelect = viewModel::setTargetFps,
            helpText = stringResource(R.string.settings_target_fps_desc),
            onResetToDefault = { viewModel.setTargetFps(defaults.targetFps) }
        )
        ChoiceSection(
            title = stringResource(R.string.settings_fps_overlay_mode),
            options = listOf(
                FPS_OVERLAY_MODE_SIMPLE to stringResource(R.string.settings_fps_overlay_mode_simple),
                FPS_OVERLAY_MODE_DETAILED to stringResource(R.string.settings_fps_overlay_mode_detailed)
            ),
            selectedValue = uiState.fpsOverlayMode,
            onSelect = viewModel::setFpsOverlayMode,
            helpText = stringResource(R.string.settings_help_fps_overlay_mode),
            onResetToDefault = { viewModel.setFpsOverlayMode(defaults.fpsOverlayMode) }
        )
        ChoiceSection(
            title = stringResource(R.string.settings_fps_overlay_position),
            options = fpsOverlayCornerOptions(),
            selectedValue = uiState.fpsOverlayCorner,
            onSelect = viewModel::setFpsOverlayCorner,
            helpText = stringResource(R.string.settings_help_fps_overlay_position),
            onResetToDefault = { viewModel.setFpsOverlayCorner(defaults.fpsOverlayCorner) }
        )
        SliderItem(
            icon = Icons.Rounded.FormatSize,
            title = stringResource(R.string.settings_fps_overlay_scale),
            subtitle = stringResource(R.string.settings_fps_overlay_scale_value, uiState.fpsOverlayScale),
            value = uiState.fpsOverlayScale.toFloat(),
            range = AppPreferences.MIN_FPS_OVERLAY_SCALE.toFloat()..AppPreferences.MAX_FPS_OVERLAY_SCALE.toFloat(),
            steps = 24,
            onValueChange = { viewModel.setFpsOverlayScale(it.roundToInt()) },
            valueLabel = { "${it.toInt()}%" },
            helpText = stringResource(R.string.settings_help_fps_overlay_scale),
            onResetToDefault = { viewModel.setFpsOverlayScale(defaults.fpsOverlayScale) }
        )
        if (uiState.fpsOverlayMode == FPS_OVERLAY_MODE_DETAILED) {
            BitmaskChoiceSection(
                title = stringResource(R.string.settings_fps_overlay_metrics),
                options = fpsOverlayMetricOptions(),
                selectedMask = uiState.fpsOverlayMetrics,
                onToggle = { metric ->
                    viewModel.setFpsOverlayMetrics(uiState.fpsOverlayMetrics xor metric)
                },
                helpText = stringResource(R.string.settings_help_fps_overlay_metrics),
                onResetToDefault = { viewModel.setFpsOverlayMetrics(defaults.fpsOverlayMetrics) }
            )
        }
    }
}

@Composable
private fun SystemOptionsSection(platform: EmulationPlatform) {
    if (settingsCoreOptionSectionVisible(platform, "system")) {
        SettingsSection(title = platformLabel(platform)) {
            SegaCoreOptionRows(platform, category = "system")
        }
    } else if (platform.coreId == 0)
    SettingsSection(title = stringResource(R.string.settings_core_cpu)) {
        var coreEmulationVersion by remember { mutableIntStateOf(0) }
        CoreOptionSettingsRows(
            options = remember { EchDcCoreOptions.systemOptions() },
            version = coreEmulationVersion,
            onValueChange = { key, value ->
                NativeApp.setCoreOption(key, value)
                coreEmulationVersion++
            }
        )
        CoreOptionSettingsRows(
            options = remember { EchDcCoreOptions.hacksOptions() },
            version = coreEmulationVersion,
            onValueChange = { key, value ->
                NativeApp.setCoreOption(key, value)
                coreEmulationVersion++
            }
        )
        CoreOptionSettingsRows(
            options = remember { EchDcCoreOptions.vmuOptions() },
            version = coreEmulationVersion,
            onValueChange = { key, value ->
                NativeApp.setCoreOption(key, value)
                coreEmulationVersion++
            }
        )
    }
}

internal fun LazyListScope.networkTab() {
    settingsPart("network") { NetworkSection() }
}

@Composable
private fun NetworkSection() {
    SettingsSection(title = stringResource(R.string.settings_network_tab)) {
        var coreNetworkVersion by remember { mutableIntStateOf(0) }
        CoreOptionSettingsRows(
            options = remember { EchDcCoreOptions.networkOptions() },
            version = coreNetworkVersion,
            onValueChange = { key, value ->
                NativeApp.setCoreOption(key, value)
                coreNetworkVersion++
            }
        )
    }
}

@Composable
private fun BitmaskChoiceSection(
    title: String,
    options: List<Pair<Int, String>>,
    selectedMask: Int,
    onToggle: (Int) -> Unit,
    helpText: String? = null,
    onResetToDefault: (() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val context = LocalContext.current
    val resetToast = stringResource(R.string.settings_reset_to_default_toast)
    NameAndChoices(8.dp, Modifier.settingsJumpAnchor(title, inset = 8.dp)) {
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .nameFocus(helpText)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = {},
                    onLongClick = onResetToDefault?.let {
                        {
                            it()
                            Toast.makeText(context, resetToast, Toast.LENGTH_SHORT).show()
                        }
                    }
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TitleWithHelp(
                text = title,
                helpText = helpText,
                onResetToDefault = onResetToDefault,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
        }
        FadingLazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .tvFocusGroup(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(options) { (metric, label) ->
                val optionInteractionSource = remember { MutableInteractionSource() }
                FilterChip(
                    shape = neonChipShape(),
                    selected = PerformanceOverlayMetrics.isEnabled(selectedMask, metric),
                    onClick = { onToggle(metric) },
                    interactionSource = optionInteractionSource,
                    colors = premiumFilterChipColors(),
                    label = { Text(text = label) }
                )
            }
        }
    }
}

@Composable
private fun fpsOverlayCornerOptions(): List<Pair<Int, String>> = listOf(
    AppPreferences.FPS_OVERLAY_CORNER_TOP_LEFT to stringResource(R.string.settings_fps_overlay_corner_top_left),
    AppPreferences.FPS_OVERLAY_CORNER_TOP_RIGHT to stringResource(R.string.settings_fps_overlay_corner_top_right),
    AppPreferences.FPS_OVERLAY_CORNER_BOTTOM_LEFT to stringResource(R.string.settings_fps_overlay_corner_bottom_left),
    AppPreferences.FPS_OVERLAY_CORNER_BOTTOM_RIGHT to stringResource(R.string.settings_fps_overlay_corner_bottom_right)
)

@Composable
private fun fpsOverlayMetricOptions(): List<Pair<Int, String>> = listOf(
    PerformanceOverlayMetrics.VERSION to stringResource(R.string.settings_fps_metric_version),
    PerformanceOverlayMetrics.FPS to stringResource(R.string.settings_fps_metric_fps),
    PerformanceOverlayMetrics.SPEED to stringResource(R.string.settings_fps_metric_speed),
    PerformanceOverlayMetrics.RENDERER to stringResource(R.string.settings_fps_metric_renderer),
    PerformanceOverlayMetrics.FRAME_TIME to stringResource(R.string.settings_fps_metric_frame_time),
    PerformanceOverlayMetrics.RESOLUTION to stringResource(R.string.settings_fps_metric_resolution),
    PerformanceOverlayMetrics.HOST_CPU to stringResource(R.string.settings_fps_metric_host_cpu),
    PerformanceOverlayMetrics.AUDIO to stringResource(R.string.settings_fps_metric_audio)
)
