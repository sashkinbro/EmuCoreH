// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.common.helppreview

import com.sbro.emucoreh.R

private val OFF_ON = R.string.help_preview_off to R.string.help_preview_on
private val LESS_MORE = R.string.help_preview_less to R.string.help_preview_more

private fun onScene(drawer: PreviewDrawer, labels: Pair<Int, Int>? = null) =
    CustomPreview(drawer, usesScene = true, labels = labels)

private fun onSceneSideBySide(drawer: PreviewDrawer, labels: Pair<Int, Int>? = null) =
    CustomPreview(drawer, usesScene = true, layout = PreviewLayout.SideBySide, labels = labels)

private fun diagram(drawer: PreviewDrawer, labels: Pair<Int, Int>? = null) =
    CustomPreview(drawer, usesScene = false, layout = PreviewLayout.SideBySide, labels = labels)

/** Help previews for: Renderer fixes and extra graphics options: hardware fixes, sprites, upscaling fixes, shaders, overlays, frame rate. */
internal val graphicsFixPreviews: List<Pair<Int, CustomPreview>> = listOf(
    // Renderer and presentation.
    R.string.settings_help_renderer to onScene(gfxRenderer, R.string.settings_renderer_software to R.string.settings_renderer_vulkan),
    R.string.settings_help_retroarch_shaders to onScene(gfxRetroArch, OFF_ON),
    R.string.emulation_shaders_help_enable to onScene(gfxShaderEnable, OFF_ON),
    R.string.settings_help_shader_preset to onScene(gfxShaderPreset),

    // Performance overlay.
    R.string.settings_help_show_fps to onScene(gfxShowFps, OFF_ON),
    R.string.settings_help_fps_overlay_mode to onSceneSideBySide(gfxFpsMode, R.string.settings_fps_overlay_mode_simple to R.string.settings_fps_overlay_mode_detailed),
    R.string.settings_help_fps_overlay_position to onSceneSideBySide(gfxFpsPosition, R.string.settings_fps_overlay_corner_bottom_left to R.string.settings_fps_overlay_corner_top_right),
    R.string.settings_help_fps_overlay_scale to onSceneSideBySide(gfxFpsScale, LESS_MORE),
    R.string.settings_help_fps_overlay_metrics to onSceneSideBySide(gfxFpsMetrics, LESS_MORE),
    R.string.emulation_shaders_help_scope to diagram(gfxShaderScope, R.string.emulation_shaders_source_global to R.string.emulation_shaders_source_game),
)
