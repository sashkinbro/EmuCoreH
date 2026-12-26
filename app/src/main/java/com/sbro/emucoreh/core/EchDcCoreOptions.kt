// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
//
// Generated from core/shell/libretro/libretro_core_options.h (ECH-DC
// libretro core). Regenerate with: python tools/gen_ech_dc_options.py
//
// Every user-visible string is a string resource (see res/values*/
// ech_dc_options.xml); this model only carries stable keys, persisted
// values and @StringRes references.
package com.sbro.emucoreh.core

import androidx.annotation.StringRes
import com.sbro.emucoreh.R

@Suppress("MagicNumber")
object EchDcCoreOptions {
    data class Choice(val value: String, @StringRes val labelRes: Int)

    data class Option(
        val key: String,
        @StringRes val labelRes: Int,
        @StringRes val descriptionRes: Int,
        val category: String,
        val choices: List<Choice>,
        val defaultValue: String,
    ) {
        /** True for plain on/off options whose only values are enabled/disabled. */
        val isBooleanToggle: Boolean
            get() = choices.map { it.value.lowercase() }.toSet() == setOf("enabled", "disabled")

        private val enabledValue: String?
            get() = choices.firstOrNull { it.value.equals("enabled", ignoreCase = true) }?.value

        private val disabledValue: String?
            get() = choices.firstOrNull { it.value.equals("disabled", ignoreCase = true) }?.value

        /** Reads a persisted value with the enabled/disabled and true/false conventions. */
        fun isEnabled(current: String?): Boolean = current != null &&
            (current.equals(enabledValue, ignoreCase = true) || current.equals("true", ignoreCase = true))

        /** Value to persist for a toggle interaction. */
        fun valueForEnabled(enabled: Boolean): String = if (enabled) {
            enabledValue ?: "true"
        } else {
            disabledValue ?: "false"
        }
    }

    private val optionList: List<Option> = listOf(
        // system
        Option(
            key = "ech_dc_region",
            labelRes = R.string.ech_dc_opt_region_label,
            descriptionRes = R.string.ech_dc_opt_region_info,
            category = "system",
            choices = listOf(
                Choice("Japan", R.string.ech_dc_opt_region_choice_japan),
                Choice("USA", R.string.ech_dc_opt_region_choice_usa),
                Choice("Europe", R.string.ech_dc_opt_region_choice_europe),
                Choice("Default", R.string.ech_dc_choice_default),
            ),
            defaultValue = "USA",
        ),
        // system
        Option(
            key = "ech_dc_language",
            labelRes = R.string.ech_dc_opt_language_label,
            descriptionRes = R.string.ech_dc_opt_language_info,
            category = "system",
            choices = listOf(
                Choice("Japanese", R.string.ech_dc_opt_language_choice_japanese),
                Choice("English", R.string.ech_dc_opt_language_choice_english),
                Choice("German", R.string.ech_dc_opt_language_choice_german),
                Choice("French", R.string.ech_dc_opt_language_choice_french),
                Choice("Spanish", R.string.ech_dc_opt_language_choice_spanish),
                Choice("Italian", R.string.ech_dc_opt_language_choice_italian),
                Choice("Default", R.string.ech_dc_choice_default),
            ),
            defaultValue = "English",
        ),
        // system
        Option(
            key = "ech_dc_hle_bios",
            labelRes = R.string.ech_dc_opt_hle_bios_label,
            descriptionRes = R.string.ech_dc_opt_hle_bios_info,
            category = "system",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // system
        Option(
            key = "ech_dc_enable_dsp",
            labelRes = R.string.ech_dc_opt_enable_dsp_label,
            descriptionRes = R.string.ech_dc_opt_enable_dsp_info,
            category = "system",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "enabled",
        ),
        // system
        Option(
            key = "ech_dc_allow_service_buttons",
            labelRes = R.string.ech_dc_opt_allow_service_buttons_label,
            descriptionRes = R.string.ech_dc_opt_allow_service_buttons_info,
            category = "system",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // system
        Option(
            key = "ech_dc_force_freeplay",
            labelRes = R.string.ech_dc_opt_force_freeplay_label,
            descriptionRes = R.string.ech_dc_opt_force_freeplay_info,
            category = "system",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "enabled",
        ),
        // system
        Option(
            key = "ech_dc_coin_limit",
            labelRes = R.string.ech_dc_opt_coin_limit_label,
            descriptionRes = R.string.ech_dc_opt_coin_limit_info,
            category = "system",
            choices = listOf(
                Choice("0", R.string.ech_dc_choice_disabled),
                Choice("1", R.string.ech_dc_opt_coin_limit_choice_v1),
                Choice("2", R.string.ech_dc_opt_coin_limit_choice_v2),
                Choice("3", R.string.ech_dc_opt_coin_limit_choice_v3),
                Choice("4", R.string.ech_dc_opt_coin_limit_choice_v4),
                Choice("5", R.string.ech_dc_opt_coin_limit_choice_v5),
                Choice("6", R.string.ech_dc_opt_coin_limit_choice_v6),
                Choice("7", R.string.ech_dc_opt_coin_limit_choice_v7),
                Choice("8", R.string.ech_dc_opt_coin_limit_choice_v8),
                Choice("9", R.string.ech_dc_opt_coin_limit_choice_v9),
                Choice("10", R.string.ech_dc_opt_coin_limit_choice_v10),
                Choice("11", R.string.ech_dc_opt_coin_limit_choice_v11),
                Choice("12", R.string.ech_dc_opt_coin_limit_choice_v12),
                Choice("13", R.string.ech_dc_opt_coin_limit_choice_v13),
                Choice("14", R.string.ech_dc_opt_coin_limit_choice_v14),
                Choice("15", R.string.ech_dc_opt_coin_limit_choice_v15),
                Choice("16", R.string.ech_dc_opt_coin_limit_choice_v16),
                Choice("17", R.string.ech_dc_opt_coin_limit_choice_v17),
                Choice("18", R.string.ech_dc_opt_coin_limit_choice_v18),
                Choice("19", R.string.ech_dc_opt_coin_limit_choice_v19),
                Choice("20", R.string.ech_dc_opt_coin_limit_choice_v20),
            ),
            defaultValue = "0",
        ),
        // system
        Option(
            key = "ech_dc_emulate_bba",
            labelRes = R.string.ech_dc_opt_emulate_bba_label,
            descriptionRes = R.string.ech_dc_opt_emulate_bba_info,
            category = "system",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // system
        Option(
            key = "ech_dc_upnp",
            labelRes = R.string.ech_dc_opt_upnp_label,
            descriptionRes = R.string.ech_dc_opt_upnp_info,
            category = "system",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "enabled",
        ),
        // system
        Option(
            key = "ech_dc_dcnet",
            labelRes = R.string.ech_dc_opt_dcnet_label,
            descriptionRes = R.string.ech_dc_opt_dcnet_info,
            category = "system",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "enabled",
        ),
        // video
        Option(
            key = "ech_dc_internal_resolution",
            labelRes = R.string.ech_dc_opt_internal_resolution_label,
            descriptionRes = R.string.ech_dc_opt_internal_resolution_info,
            category = "video",
            choices = listOf(
                Choice("320x240", R.string.ech_dc_opt_internal_resolution_choice_v320x240),
                Choice("640x480", R.string.ech_dc_opt_internal_resolution_choice_v640x480),
                Choice("800x600", R.string.ech_dc_opt_internal_resolution_choice_v800x600),
                Choice("960x720", R.string.ech_dc_opt_internal_resolution_choice_v960x720),
                Choice("1024x768", R.string.ech_dc_opt_internal_resolution_choice_v1024x768),
                Choice("1280x960", R.string.ech_dc_opt_internal_resolution_choice_v1280x960),
                Choice("1440x1080", R.string.ech_dc_opt_internal_resolution_choice_v1440x1080),
                Choice("1600x1200", R.string.ech_dc_opt_internal_resolution_choice_v1600x1200),
                Choice("1920x1440", R.string.ech_dc_opt_internal_resolution_choice_v1920x1440),
                Choice("2560x1920", R.string.ech_dc_opt_internal_resolution_choice_v2560x1920),
                Choice("2880x2160", R.string.ech_dc_opt_internal_resolution_choice_v2880x2160),
                Choice("3200x2400", R.string.ech_dc_opt_internal_resolution_choice_v3200x2400),
                Choice("3840x2880", R.string.ech_dc_opt_internal_resolution_choice_v3840x2880),
                Choice("4480x3360", R.string.ech_dc_opt_internal_resolution_choice_v4480x3360),
                Choice("5120x3840", R.string.ech_dc_opt_internal_resolution_choice_v5120x3840),
                Choice("5760x4320", R.string.ech_dc_opt_internal_resolution_choice_v5760x4320),
                Choice("6400x4800", R.string.ech_dc_opt_internal_resolution_choice_v6400x4800),
                Choice("7040x5280", R.string.ech_dc_opt_internal_resolution_choice_v7040x5280),
                Choice("7680x5760", R.string.ech_dc_opt_internal_resolution_choice_v7680x5760),
                Choice("8320x6240", R.string.ech_dc_opt_internal_resolution_choice_v8320x6240),
                Choice("8960x6720", R.string.ech_dc_opt_internal_resolution_choice_v8960x6720),
                Choice("9600x7200", R.string.ech_dc_opt_internal_resolution_choice_v9600x7200),
                Choice("10240x7680", R.string.ech_dc_opt_internal_resolution_choice_v10240x7680),
                Choice("10880x8160", R.string.ech_dc_opt_internal_resolution_choice_v10880x8160),
                Choice("11520x8640", R.string.ech_dc_opt_internal_resolution_choice_v11520x8640),
                Choice("12160x9120", R.string.ech_dc_opt_internal_resolution_choice_v12160x9120),
                Choice("12800x9600", R.string.ech_dc_opt_internal_resolution_choice_v12800x9600),
            ),
            defaultValue = "640x480",
        ),
        // video
        // Android devices are all-digital: VGA (480p) gives the sharpest
        // picture. The core still falls back to composite for the titles whose
        // IP.BIN declares no VGA support.
        Option(
            key = "ech_dc_cable_type",
            labelRes = R.string.ech_dc_opt_cable_type_label,
            descriptionRes = R.string.ech_dc_opt_cable_type_info,
            category = "video",
            choices = listOf(
                Choice("VGA", R.string.ech_dc_opt_cable_type_choice_vga),
                Choice("TV (RGB)", R.string.ech_dc_opt_cable_type_choice_tv_rgb),
                Choice("TV (Composite)", R.string.ech_dc_opt_cable_type_choice_tv_composite),
            ),
            defaultValue = "VGA",
        ),
        // video
        Option(
            key = "ech_dc_broadcast",
            labelRes = R.string.ech_dc_opt_broadcast_label,
            descriptionRes = R.string.ech_dc_opt_broadcast_info,
            category = "video",
            choices = listOf(
                Choice("NTSC", R.string.ech_dc_opt_broadcast_choice_ntsc),
                Choice("PAL", R.string.ech_dc_opt_broadcast_choice_pal),
                Choice("PAL_N", R.string.ech_dc_opt_broadcast_choice_pal_n),
                Choice("PAL_M", R.string.ech_dc_opt_broadcast_choice_pal_m),
                Choice("Default", R.string.ech_dc_choice_default),
            ),
            defaultValue = "NTSC",
        ),
        // video
        Option(
            key = "ech_dc_screen_rotation",
            labelRes = R.string.ech_dc_opt_screen_rotation_label,
            descriptionRes = R.string.ech_dc_opt_screen_rotation_info,
            category = "video",
            choices = listOf(
                Choice("horizontal", R.string.ech_dc_choice_horizontal),
                Choice("vertical", R.string.ech_dc_choice_vertical),
            ),
            defaultValue = "horizontal",
        ),
        // video
        Option(
            key = "ech_dc_alpha_sorting",
            labelRes = R.string.ech_dc_opt_alpha_sorting_label,
            descriptionRes = R.string.ech_dc_opt_alpha_sorting_info,
            category = "video",
            choices = listOf(
                Choice("per-strip (fast, least accurate)", R.string.ech_dc_opt_alpha_sorting_choice_per_strip_fast_least_accurate),
                Choice("per-triangle (normal)", R.string.ech_dc_opt_alpha_sorting_choice_per_triangle_normal),
                Choice("per-pixel (accurate)", R.string.ech_dc_opt_alpha_sorting_choice_per_pixel_accurate),
            ),
            defaultValue = "per-triangle (normal)",
        ),
        // video
        Option(
            key = "ech_dc_oit_abuffer_size",
            labelRes = R.string.ech_dc_opt_oit_abuffer_size_label,
            descriptionRes = R.string.ech_dc_opt_oit_abuffer_size_info,
            category = "video",
            choices = listOf(
                Choice("512MB", R.string.ech_dc_opt_oit_abuffer_size_choice_v512mb),
                Choice("1GB", R.string.ech_dc_opt_oit_abuffer_size_choice_v1gb),
                Choice("2GB", R.string.ech_dc_opt_oit_abuffer_size_choice_v2gb),
                Choice("4GB", R.string.ech_dc_opt_oit_abuffer_size_choice_v4gb),
            ),
            defaultValue = "512MB",
        ),
        // video
        Option(
            key = "ech_dc_oit_layers",
            labelRes = R.string.ech_dc_opt_oit_layers_label,
            descriptionRes = R.string.ech_dc_opt_oit_layers_info,
            category = "video",
            choices = listOf(
                Choice("8", R.string.ech_dc_opt_oit_layers_choice_v8),
                Choice("16", R.string.ech_dc_opt_oit_layers_choice_v16),
                Choice("32", R.string.ech_dc_opt_oit_layers_choice_v32),
                Choice("64", R.string.ech_dc_opt_oit_layers_choice_v64),
                Choice("96", R.string.ech_dc_opt_oit_layers_choice_v96),
                Choice("128", R.string.ech_dc_opt_oit_layers_choice_v128),
            ),
            defaultValue = "32",
        ),
        // video
        Option(
            key = "ech_dc_emulate_framebuffer",
            labelRes = R.string.ech_dc_opt_emulate_framebuffer_label,
            descriptionRes = R.string.ech_dc_opt_emulate_framebuffer_info,
            category = "video",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // video
        Option(
            key = "ech_dc_enable_rttb",
            labelRes = R.string.ech_dc_opt_enable_rttb_label,
            descriptionRes = R.string.ech_dc_opt_enable_rttb_info,
            category = "video",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // video
        Option(
            key = "ech_dc_mipmapping",
            labelRes = R.string.ech_dc_opt_mipmapping_label,
            descriptionRes = R.string.ech_dc_opt_mipmapping_info,
            category = "video",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "enabled",
        ),
        // video
        Option(
            key = "ech_dc_fog",
            labelRes = R.string.ech_dc_opt_fog_label,
            descriptionRes = R.string.ech_dc_opt_fog_info,
            category = "video",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "enabled",
        ),
        // video
        Option(
            key = "ech_dc_volume_modifier_enable",
            labelRes = R.string.ech_dc_opt_volume_modifier_enable_label,
            descriptionRes = R.string.ech_dc_opt_volume_modifier_enable_info,
            category = "video",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "enabled",
        ),
        // video
        Option(
            key = "ech_dc_anisotropic_filtering",
            labelRes = R.string.ech_dc_opt_anisotropic_filtering_label,
            descriptionRes = R.string.ech_dc_opt_anisotropic_filtering_info,
            category = "video",
            choices = listOf(
                Choice("off", R.string.ech_dc_choice_disabled),
                Choice("2", R.string.ech_dc_opt_anisotropic_filtering_choice_v2),
                Choice("4", R.string.ech_dc_opt_anisotropic_filtering_choice_v4),
                Choice("8", R.string.ech_dc_opt_anisotropic_filtering_choice_v8),
                Choice("16", R.string.ech_dc_opt_anisotropic_filtering_choice_v16),
            ),
            defaultValue = "4",
        ),
        // video
        Option(
            key = "ech_dc_texture_filtering",
            labelRes = R.string.ech_dc_opt_texture_filtering_label,
            descriptionRes = R.string.ech_dc_opt_texture_filtering_info,
            category = "video",
            choices = listOf(
                Choice("0", R.string.ech_dc_choice_default),
                Choice("1", R.string.ech_dc_opt_texture_filtering_choice_v1),
                Choice("2", R.string.ech_dc_opt_texture_filtering_choice_v2),
            ),
            defaultValue = "0",
        ),
        // video
        Option(
            key = "ech_dc_detect_vsync_swap_interval",
            labelRes = R.string.ech_dc_opt_detect_vsync_swap_interval_label,
            descriptionRes = R.string.ech_dc_opt_detect_vsync_swap_interval_info,
            category = "video",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // video
        Option(
            key = "ech_dc_pvr2_filtering",
            labelRes = R.string.ech_dc_opt_pvr2_filtering_label,
            descriptionRes = R.string.ech_dc_opt_pvr2_filtering_info,
            category = "video",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // video
        Option(
            key = "ech_dc_texupscale",
            labelRes = R.string.ech_dc_opt_texupscale_label,
            descriptionRes = R.string.ech_dc_opt_texupscale_info,
            category = "video",
            choices = listOf(
                Choice("1", R.string.ech_dc_choice_disabled),
                Choice("2", R.string.ech_dc_opt_texupscale_choice_v2),
                Choice("4", R.string.ech_dc_opt_texupscale_choice_v4),
                Choice("6", R.string.ech_dc_opt_texupscale_choice_v6),
            ),
            defaultValue = "1",
        ),
        // video
        Option(
            key = "ech_dc_texupscale_max_filtered_texture_size",
            labelRes = R.string.ech_dc_opt_texupscale_max_filtered_texture_size_label,
            descriptionRes = R.string.ech_dc_opt_texupscale_max_filtered_texture_size_info,
            category = "video",
            choices = listOf(
                Choice("256", R.string.ech_dc_opt_texupscale_max_filtered_texture_size_choice_v256),
                Choice("512", R.string.ech_dc_opt_texupscale_max_filtered_texture_size_choice_v512),
                Choice("1024", R.string.ech_dc_opt_texupscale_max_filtered_texture_size_choice_v1024),
            ),
            defaultValue = "256",
        ),
        // video
        Option(
            key = "ech_dc_native_depth_interpolation",
            labelRes = R.string.ech_dc_opt_native_depth_interpolation_label,
            descriptionRes = R.string.ech_dc_opt_native_depth_interpolation_info,
            category = "video",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // video
        Option(
            key = "ech_dc_fix_upscale_bleeding_edge",
            labelRes = R.string.ech_dc_opt_fix_upscale_bleeding_edge_label,
            descriptionRes = R.string.ech_dc_opt_fix_upscale_bleeding_edge_info,
            category = "video",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "enabled",
        ),
        // Threaded rendering stays out of the settings and is always on (core
        // default "enabled"). This core build runs it in lockstep: exactly one
        // single-threaded-equivalent emulation run per retro_run while the GPU
        // work of the previous run overlaps, so the vblank pacing and the audio
        // push-back keep every game (30 fps scenes included) at real time.
        // performance
        Option(
            key = "ech_dc_auto_skip_frame",
            labelRes = R.string.ech_dc_opt_auto_skip_frame_label,
            descriptionRes = R.string.ech_dc_opt_auto_skip_frame_info,
            category = "performance",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("some", R.string.ech_dc_choice_normal),
                Choice("more", R.string.ech_dc_choice_maximum),
            ),
            defaultValue = "disabled",
        ),
        // performance
        Option(
            key = "ech_dc_frame_skipping",
            labelRes = R.string.ech_dc_opt_frame_skipping_label,
            descriptionRes = R.string.ech_dc_opt_frame_skipping_info,
            category = "performance",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("1", R.string.ech_dc_opt_frame_skipping_choice_v1),
                Choice("2", R.string.ech_dc_opt_frame_skipping_choice_v2),
                Choice("3", R.string.ech_dc_opt_frame_skipping_choice_v3),
                Choice("4", R.string.ech_dc_opt_frame_skipping_choice_v4),
                Choice("5", R.string.ech_dc_opt_frame_skipping_choice_v5),
                Choice("6", R.string.ech_dc_opt_frame_skipping_choice_v6),
            ),
            defaultValue = "disabled",
        ),
        // hacks
        Option(
            key = "ech_dc_widescreen_cheats",
            labelRes = R.string.ech_dc_opt_widescreen_cheats_label,
            descriptionRes = R.string.ech_dc_opt_widescreen_cheats_info,
            category = "hacks",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // hacks
        Option(
            key = "ech_dc_widescreen_hack",
            labelRes = R.string.ech_dc_opt_widescreen_hack_label,
            descriptionRes = R.string.ech_dc_opt_widescreen_hack_info,
            category = "hacks",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // hacks
        Option(
            key = "ech_dc_gdrom_fast_loading",
            labelRes = R.string.ech_dc_opt_gdrom_fast_loading_label,
            descriptionRes = R.string.ech_dc_opt_gdrom_fast_loading_info,
            category = "hacks",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // hacks
        Option(
            key = "ech_dc_dc_32mb_mod",
            labelRes = R.string.ech_dc_opt_dc_32mb_mod_label,
            descriptionRes = R.string.ech_dc_opt_dc_32mb_mod_info,
            category = "hacks",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // hacks
        Option(
            key = "ech_dc_sh4clock",
            labelRes = R.string.ech_dc_opt_sh4clock_label,
            descriptionRes = R.string.ech_dc_opt_sh4clock_info,
            category = "hacks",
            choices = listOf(
                Choice("100", R.string.ech_dc_opt_sh4clock_choice_v100),
                Choice("110", R.string.ech_dc_opt_sh4clock_choice_v110),
                Choice("120", R.string.ech_dc_opt_sh4clock_choice_v120),
                Choice("130", R.string.ech_dc_opt_sh4clock_choice_v130),
                Choice("140", R.string.ech_dc_opt_sh4clock_choice_v140),
                Choice("150", R.string.ech_dc_opt_sh4clock_choice_v150),
                Choice("160", R.string.ech_dc_opt_sh4clock_choice_v160),
                Choice("170", R.string.ech_dc_opt_sh4clock_choice_v170),
                Choice("180", R.string.ech_dc_opt_sh4clock_choice_v180),
                Choice("190", R.string.ech_dc_opt_sh4clock_choice_v190),
                Choice("200", R.string.ech_dc_opt_sh4clock_choice_v200),
                Choice("210", R.string.ech_dc_opt_sh4clock_choice_v210),
                Choice("220", R.string.ech_dc_opt_sh4clock_choice_v220),
                Choice("230", R.string.ech_dc_opt_sh4clock_choice_v230),
                Choice("240", R.string.ech_dc_opt_sh4clock_choice_v240),
                Choice("250", R.string.ech_dc_opt_sh4clock_choice_v250),
                Choice("260", R.string.ech_dc_opt_sh4clock_choice_v260),
                Choice("270", R.string.ech_dc_opt_sh4clock_choice_v270),
                Choice("280", R.string.ech_dc_opt_sh4clock_choice_v280),
                Choice("290", R.string.ech_dc_opt_sh4clock_choice_v290),
                Choice("300", R.string.ech_dc_opt_sh4clock_choice_v300),
                Choice("310", R.string.ech_dc_opt_sh4clock_choice_v310),
                Choice("320", R.string.ech_dc_opt_sh4clock_choice_v320),
                Choice("330", R.string.ech_dc_opt_sh4clock_choice_v330),
                Choice("340", R.string.ech_dc_opt_sh4clock_choice_v340),
                Choice("350", R.string.ech_dc_opt_sh4clock_choice_v350),
                Choice("360", R.string.ech_dc_opt_sh4clock_choice_v360),
                Choice("370", R.string.ech_dc_opt_sh4clock_choice_v370),
                Choice("380", R.string.ech_dc_opt_sh4clock_choice_v380),
                Choice("390", R.string.ech_dc_opt_sh4clock_choice_v390),
                Choice("400", R.string.ech_dc_opt_sh4clock_choice_v400),
                Choice("410", R.string.ech_dc_opt_sh4clock_choice_v410),
                Choice("420", R.string.ech_dc_opt_sh4clock_choice_v420),
                Choice("430", R.string.ech_dc_opt_sh4clock_choice_v430),
                Choice("440", R.string.ech_dc_opt_sh4clock_choice_v440),
                Choice("450", R.string.ech_dc_opt_sh4clock_choice_v450),
                Choice("460", R.string.ech_dc_opt_sh4clock_choice_v460),
                Choice("470", R.string.ech_dc_opt_sh4clock_choice_v470),
                Choice("480", R.string.ech_dc_opt_sh4clock_choice_v480),
                Choice("490", R.string.ech_dc_opt_sh4clock_choice_v490),
                Choice("500", R.string.ech_dc_opt_sh4clock_choice_v500),
            ),
            defaultValue = "200",
        ),
        // hacks
        Option(
            key = "ech_dc_custom_textures",
            labelRes = R.string.ech_dc_opt_custom_textures_label,
            descriptionRes = R.string.ech_dc_opt_custom_textures_info,
            category = "hacks",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // hacks
        Option(
            key = "ech_dc_preload_custom_textures",
            labelRes = R.string.ech_dc_opt_preload_custom_textures_label,
            descriptionRes = R.string.ech_dc_opt_preload_custom_textures_info,
            category = "hacks",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // hacks
        Option(
            key = "ech_dc_dump_textures",
            labelRes = R.string.ech_dc_opt_dump_textures_label,
            descriptionRes = R.string.ech_dc_opt_dump_textures_info,
            category = "hacks",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // hacks
        Option(
            key = "ech_dc_dump_replaced_textures",
            labelRes = R.string.ech_dc_opt_dump_replaced_textures_label,
            descriptionRes = R.string.ech_dc_opt_dump_replaced_textures_info,
            category = "hacks",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // input
        Option(
            key = "ech_dc_analog_stick_deadzone",
            labelRes = R.string.ech_dc_opt_analog_stick_deadzone_label,
            descriptionRes = R.string.ech_dc_opt_analog_stick_deadzone_info,
            category = "input",
            choices = listOf(
                Choice("0%", R.string.ech_dc_opt_analog_stick_deadzone_choice_v0),
                Choice("5%", R.string.ech_dc_opt_analog_stick_deadzone_choice_v5),
                Choice("10%", R.string.ech_dc_opt_analog_stick_deadzone_choice_v10),
                Choice("15%", R.string.ech_dc_opt_analog_stick_deadzone_choice_v15),
                Choice("20%", R.string.ech_dc_opt_analog_stick_deadzone_choice_v20),
                Choice("25%", R.string.ech_dc_opt_analog_stick_deadzone_choice_v25),
                Choice("30%", R.string.ech_dc_opt_analog_stick_deadzone_choice_v30),
            ),
            defaultValue = "15%",
        ),
        // input
        Option(
            key = "ech_dc_trigger_deadzone",
            labelRes = R.string.ech_dc_opt_trigger_deadzone_label,
            descriptionRes = R.string.ech_dc_opt_trigger_deadzone_info,
            category = "input",
            choices = listOf(
                Choice("0%", R.string.ech_dc_opt_trigger_deadzone_choice_v0),
                Choice("5%", R.string.ech_dc_opt_trigger_deadzone_choice_v5),
                Choice("10%", R.string.ech_dc_opt_trigger_deadzone_choice_v10),
                Choice("15%", R.string.ech_dc_opt_trigger_deadzone_choice_v15),
                Choice("20%", R.string.ech_dc_opt_trigger_deadzone_choice_v20),
                Choice("25%", R.string.ech_dc_opt_trigger_deadzone_choice_v25),
                Choice("30%", R.string.ech_dc_opt_trigger_deadzone_choice_v30),
            ),
            defaultValue = "0%",
        ),
        // input
        Option(
            key = "ech_dc_digital_triggers",
            labelRes = R.string.ech_dc_opt_digital_triggers_label,
            descriptionRes = R.string.ech_dc_opt_digital_triggers_info,
            category = "input",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // input
        Option(
            key = "ech_dc_network_output",
            labelRes = R.string.ech_dc_opt_network_output_label,
            descriptionRes = R.string.ech_dc_opt_network_output_info,
            category = "input",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // input
        Option(
            key = "ech_dc_show_lightgun_settings",
            labelRes = R.string.ech_dc_opt_show_lightgun_settings_label,
            descriptionRes = R.string.ech_dc_opt_show_lightgun_settings_info,
            category = "input",
            choices = listOf(
                Choice("enabled", R.string.ech_dc_choice_enabled),
                Choice("disabled", R.string.ech_dc_choice_disabled),
            ),
            defaultValue = "disabled",
        ),
        // input
        Option(
            key = "ech_dc_lightgun_crosshair_size_scaling",
            labelRes = R.string.ech_dc_opt_lightgun_crosshair_size_scaling_label,
            descriptionRes = R.string.ech_dc_opt_lightgun_crosshair_size_scaling_info,
            category = "input",
            choices = listOf(
                Choice("50%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v50),
                Choice("60%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v60),
                Choice("70%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v70),
                Choice("80%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v80),
                Choice("90%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v90),
                Choice("100%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v100),
                Choice("110%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v110),
                Choice("120%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v120),
                Choice("130%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v130),
                Choice("140%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v140),
                Choice("150%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v150),
                Choice("160%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v160),
                Choice("170%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v170),
                Choice("180%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v180),
                Choice("190%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v190),
                Choice("200%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v200),
                Choice("210%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v210),
                Choice("220%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v220),
                Choice("230%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v230),
                Choice("240%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v240),
                Choice("250%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v250),
                Choice("260%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v260),
                Choice("270%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v270),
                Choice("280%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v280),
                Choice("290%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v290),
                Choice("300%", R.string.ech_dc_opt_lightgun_crosshair_size_scaling_choice_v300),
            ),
            defaultValue = "100%",
        ),
        // input
        Option(
            key = "ech_dc_lightgun1_crosshair",
            labelRes = R.string.ech_dc_opt_lightgun1_crosshair_label,
            descriptionRes = R.string.ech_dc_opt_lightgun1_crosshair_info,
            category = "input",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("White", R.string.ech_dc_choice_color_white),
                Choice("Red", R.string.ech_dc_choice_color_red),
                Choice("Green", R.string.ech_dc_choice_color_green),
                Choice("Blue", R.string.ech_dc_choice_color_blue),
            ),
            defaultValue = "White",
        ),
        // input
        Option(
            key = "ech_dc_lightgun2_crosshair",
            labelRes = R.string.ech_dc_opt_lightgun2_crosshair_label,
            descriptionRes = R.string.ech_dc_opt_lightgun2_crosshair_info,
            category = "input",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("White", R.string.ech_dc_choice_color_white),
                Choice("Red", R.string.ech_dc_choice_color_red),
                Choice("Green", R.string.ech_dc_choice_color_green),
                Choice("Blue", R.string.ech_dc_choice_color_blue),
            ),
            // The red P2 cursor sat on screen in every gun game even without a
            // second player; a crosshair is opt-in per port, like ECH-DC.
            defaultValue = "disabled",
        ),
        // input
        Option(
            key = "ech_dc_lightgun3_crosshair",
            labelRes = R.string.ech_dc_opt_lightgun3_crosshair_label,
            descriptionRes = R.string.ech_dc_opt_lightgun3_crosshair_info,
            category = "input",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("White", R.string.ech_dc_choice_color_white),
                Choice("Red", R.string.ech_dc_choice_color_red),
                Choice("Green", R.string.ech_dc_choice_color_green),
                Choice("Blue", R.string.ech_dc_choice_color_blue),
            ),
            defaultValue = "disabled",
        ),
        // input
        Option(
            key = "ech_dc_lightgun4_crosshair",
            labelRes = R.string.ech_dc_opt_lightgun4_crosshair_label,
            descriptionRes = R.string.ech_dc_opt_lightgun4_crosshair_info,
            category = "input",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("White", R.string.ech_dc_choice_color_white),
                Choice("Red", R.string.ech_dc_choice_color_red),
                Choice("Green", R.string.ech_dc_choice_color_green),
                Choice("Blue", R.string.ech_dc_choice_color_blue),
            ),
            defaultValue = "disabled",
        ),
        // expansions
        Option(
            key = "ech_dc_device_port1_slot1",
            labelRes = R.string.ech_dc_opt_device_port1_slot1_label,
            descriptionRes = R.string.ech_dc_opt_device_port1_slot1_info,
            category = "expansions",
            choices = listOf(
                Choice("VMU", R.string.ech_dc_opt_device_port1_slot1_choice_vmu),
                Choice("Purupuru", R.string.ech_dc_opt_device_port1_slot1_choice_purupuru),
                Choice("DreamPotato", R.string.ech_dc_opt_device_port1_slot1_choice_dreampotato),
                Choice("None", R.string.ech_dc_choice_none),
            ),
            defaultValue = "VMU",
        ),
        // expansions
        Option(
            key = "ech_dc_device_port1_slot2",
            labelRes = R.string.ech_dc_opt_device_port1_slot2_label,
            descriptionRes = R.string.ech_dc_opt_device_port1_slot2_info,
            category = "expansions",
            choices = listOf(
                Choice("VMU", R.string.ech_dc_opt_device_port1_slot2_choice_vmu),
                Choice("Purupuru", R.string.ech_dc_opt_device_port1_slot2_choice_purupuru),
                Choice("None", R.string.ech_dc_choice_none),
            ),
            defaultValue = "Purupuru",
        ),
        // expansions
        Option(
            key = "ech_dc_device_port2_slot1",
            labelRes = R.string.ech_dc_opt_device_port2_slot1_label,
            descriptionRes = R.string.ech_dc_opt_device_port2_slot1_info,
            category = "expansions",
            choices = listOf(
                Choice("VMU", R.string.ech_dc_opt_device_port2_slot1_choice_vmu),
                Choice("Purupuru", R.string.ech_dc_opt_device_port2_slot1_choice_purupuru),
                Choice("DreamPotato", R.string.ech_dc_opt_device_port2_slot1_choice_dreampotato),
                Choice("None", R.string.ech_dc_choice_none),
            ),
            defaultValue = "VMU",
        ),
        // expansions
        Option(
            key = "ech_dc_device_port2_slot2",
            labelRes = R.string.ech_dc_opt_device_port2_slot2_label,
            descriptionRes = R.string.ech_dc_opt_device_port2_slot2_info,
            category = "expansions",
            choices = listOf(
                Choice("VMU", R.string.ech_dc_opt_device_port2_slot2_choice_vmu),
                Choice("Purupuru", R.string.ech_dc_opt_device_port2_slot2_choice_purupuru),
                Choice("None", R.string.ech_dc_choice_none),
            ),
            defaultValue = "Purupuru",
        ),
        // expansions
        Option(
            key = "ech_dc_device_port3_slot1",
            labelRes = R.string.ech_dc_opt_device_port3_slot1_label,
            descriptionRes = R.string.ech_dc_opt_device_port3_slot1_info,
            category = "expansions",
            choices = listOf(
                Choice("VMU", R.string.ech_dc_opt_device_port3_slot1_choice_vmu),
                Choice("Purupuru", R.string.ech_dc_opt_device_port3_slot1_choice_purupuru),
                Choice("DreamPotato", R.string.ech_dc_opt_device_port3_slot1_choice_dreampotato),
                Choice("None", R.string.ech_dc_choice_none),
            ),
            defaultValue = "VMU",
        ),
        // expansions
        Option(
            key = "ech_dc_device_port3_slot2",
            labelRes = R.string.ech_dc_opt_device_port3_slot2_label,
            descriptionRes = R.string.ech_dc_opt_device_port3_slot2_info,
            category = "expansions",
            choices = listOf(
                Choice("VMU", R.string.ech_dc_opt_device_port3_slot2_choice_vmu),
                Choice("Purupuru", R.string.ech_dc_opt_device_port3_slot2_choice_purupuru),
                Choice("None", R.string.ech_dc_choice_none),
            ),
            defaultValue = "Purupuru",
        ),
        // expansions
        Option(
            key = "ech_dc_device_port4_slot1",
            labelRes = R.string.ech_dc_opt_device_port4_slot1_label,
            descriptionRes = R.string.ech_dc_opt_device_port4_slot1_info,
            category = "expansions",
            choices = listOf(
                Choice("VMU", R.string.ech_dc_opt_device_port4_slot1_choice_vmu),
                Choice("Purupuru", R.string.ech_dc_opt_device_port4_slot1_choice_purupuru),
                Choice("DreamPotato", R.string.ech_dc_opt_device_port4_slot1_choice_dreampotato),
                Choice("None", R.string.ech_dc_choice_none),
            ),
            defaultValue = "VMU",
        ),
        // expansions
        Option(
            key = "ech_dc_device_port4_slot2",
            labelRes = R.string.ech_dc_opt_device_port4_slot2_label,
            descriptionRes = R.string.ech_dc_opt_device_port4_slot2_info,
            category = "expansions",
            choices = listOf(
                Choice("VMU", R.string.ech_dc_opt_device_port4_slot2_choice_vmu),
                Choice("Purupuru", R.string.ech_dc_opt_device_port4_slot2_choice_purupuru),
                Choice("None", R.string.ech_dc_choice_none),
            ),
            defaultValue = "Purupuru",
        ),
        // vmu
        Option(
            key = "ech_dc_per_content_vmus",
            labelRes = R.string.ech_dc_opt_per_content_vmus_label,
            descriptionRes = R.string.ech_dc_opt_per_content_vmus_info,
            category = "vmu",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("VMU A1", R.string.ech_dc_opt_per_content_vmus_choice_vmu_a1),
                Choice("All VMUs", R.string.ech_dc_opt_per_content_vmus_choice_all_vmus),
            ),
            defaultValue = "disabled",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu_sound",
            labelRes = R.string.ech_dc_opt_vmu_sound_label,
            descriptionRes = R.string.ech_dc_opt_vmu_sound_info,
            category = "vmu",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // vmu
        Option(
            key = "ech_dc_linked_vmu_storage",
            labelRes = R.string.ech_dc_opt_linked_vmu_storage_label,
            descriptionRes = R.string.ech_dc_opt_linked_vmu_storage_info,
            category = "vmu",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // vmu
        Option(
            key = "ech_dc_show_vmu_screen_settings",
            labelRes = R.string.ech_dc_opt_show_vmu_screen_settings_label,
            descriptionRes = R.string.ech_dc_opt_show_vmu_screen_settings_info,
            category = "vmu",
            choices = listOf(
                Choice("enabled", R.string.ech_dc_choice_enabled),
                Choice("disabled", R.string.ech_dc_choice_disabled),
            ),
            defaultValue = "disabled",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu1_screen_display",
            labelRes = R.string.ech_dc_opt_vmu1_screen_display_label,
            descriptionRes = R.string.ech_dc_opt_vmu1_screen_display_info,
            category = "vmu",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu1_screen_position",
            labelRes = R.string.ech_dc_opt_vmu1_screen_position_label,
            descriptionRes = R.string.ech_dc_opt_vmu1_screen_position_info,
            category = "vmu",
            choices = listOf(
                Choice("Upper Left", R.string.ech_dc_choice_upper_left),
                Choice("Upper Right", R.string.ech_dc_choice_upper_right),
                Choice("Lower Left", R.string.ech_dc_choice_lower_left),
                Choice("Lower Right", R.string.ech_dc_choice_lower_right),
            ),
            defaultValue = "Upper Left",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu1_screen_size_mult",
            labelRes = R.string.ech_dc_opt_vmu1_screen_size_mult_label,
            descriptionRes = R.string.ech_dc_opt_vmu1_screen_size_mult_info,
            category = "vmu",
            choices = listOf(
                Choice("1x", R.string.ech_dc_opt_vmu1_screen_size_mult_choice_v1x),
                Choice("2x", R.string.ech_dc_opt_vmu1_screen_size_mult_choice_v2x),
                Choice("3x", R.string.ech_dc_opt_vmu1_screen_size_mult_choice_v3x),
                Choice("4x", R.string.ech_dc_opt_vmu1_screen_size_mult_choice_v4x),
                Choice("5x", R.string.ech_dc_opt_vmu1_screen_size_mult_choice_v5x),
            ),
            defaultValue = "1x",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu1_pixel_on_color",
            labelRes = R.string.ech_dc_opt_vmu1_pixel_on_color_label,
            descriptionRes = R.string.ech_dc_opt_vmu1_pixel_on_color_info,
            category = "vmu",
            choices = listOf(
                Choice("DEFAULT_ON 00", R.string.ech_dc_choice_color_default_on),
                Choice("DEFAULT_OFF 01", R.string.ech_dc_choice_color_default_off),
                Choice("BLACK 02", R.string.ech_dc_choice_color_black),
                Choice("BLUE 03", R.string.ech_dc_choice_color_blue),
                Choice("LIGHT_BLUE 04", R.string.ech_dc_choice_color_light_blue),
                Choice("GREEN 05", R.string.ech_dc_choice_color_green),
                Choice("CYAN 06", R.string.ech_dc_choice_color_cyan),
                Choice("CYAN_BLUE 07", R.string.ech_dc_choice_color_cyan_blue),
                Choice("LIGHT_GREEN 08", R.string.ech_dc_choice_color_light_green),
                Choice("CYAN_GREEN 09", R.string.ech_dc_choice_color_cyan_green),
                Choice("LIGHT_CYAN 10", R.string.ech_dc_choice_color_light_cyan),
                Choice("RED 11", R.string.ech_dc_choice_color_red),
                Choice("PURPLE 12", R.string.ech_dc_choice_color_purple),
                Choice("LIGHT_PURPLE 13", R.string.ech_dc_choice_color_light_purple),
                Choice("YELLOW 14", R.string.ech_dc_choice_color_yellow),
                Choice("GRAY 15", R.string.ech_dc_choice_color_gray),
                Choice("LIGHT_PURPLE_2 16", R.string.ech_dc_choice_color_light_purple_2),
                Choice("LIGHT_GREEN_2 17", R.string.ech_dc_choice_color_light_green_2),
                Choice("LIGHT_GREEN_3 18", R.string.ech_dc_choice_color_light_green_3),
                Choice("LIGHT_CYAN_2 19", R.string.ech_dc_choice_color_light_cyan_2),
                Choice("LIGHT_RED_2 20", R.string.ech_dc_choice_color_light_red_2),
                Choice("MAGENTA 21", R.string.ech_dc_choice_color_magenta),
                Choice("LIGHT_PURPLE_3 22", R.string.ech_dc_choice_color_light_purple_3),
                Choice("LIGHT_ORANGE 23", R.string.ech_dc_choice_color_light_orange),
                Choice("ORANGE 24", R.string.ech_dc_choice_color_orange),
                Choice("LIGHT_PURPLE_4 25", R.string.ech_dc_choice_color_light_purple_4),
                Choice("LIGHT_YELLOW 26", R.string.ech_dc_choice_color_light_yellow),
                Choice("LIGHT_YELLOW_2 27", R.string.ech_dc_choice_color_light_yellow_2),
                Choice("WHITE 28", R.string.ech_dc_choice_color_white),
            ),
            defaultValue = "DEFAULT_ON 00",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu1_pixel_off_color",
            labelRes = R.string.ech_dc_opt_vmu1_pixel_off_color_label,
            descriptionRes = R.string.ech_dc_opt_vmu1_pixel_off_color_info,
            category = "vmu",
            choices = listOf(
                Choice("DEFAULT_OFF 01", R.string.ech_dc_choice_color_default_off),
                Choice("DEFAULT_ON 00", R.string.ech_dc_choice_color_default_on),
                Choice("BLACK 02", R.string.ech_dc_choice_color_black),
                Choice("BLUE 03", R.string.ech_dc_choice_color_blue),
                Choice("LIGHT_BLUE 04", R.string.ech_dc_choice_color_light_blue),
                Choice("GREEN 05", R.string.ech_dc_choice_color_green),
                Choice("CYAN 06", R.string.ech_dc_choice_color_cyan),
                Choice("CYAN_BLUE 07", R.string.ech_dc_choice_color_cyan_blue),
                Choice("LIGHT_GREEN 08", R.string.ech_dc_choice_color_light_green),
                Choice("CYAN_GREEN 09", R.string.ech_dc_choice_color_cyan_green),
                Choice("LIGHT_CYAN 10", R.string.ech_dc_choice_color_light_cyan),
                Choice("RED 11", R.string.ech_dc_choice_color_red),
                Choice("PURPLE 12", R.string.ech_dc_choice_color_purple),
                Choice("LIGHT_PURPLE 13", R.string.ech_dc_choice_color_light_purple),
                Choice("YELLOW 14", R.string.ech_dc_choice_color_yellow),
                Choice("GRAY 15", R.string.ech_dc_choice_color_gray),
                Choice("LIGHT_PURPLE_2 16", R.string.ech_dc_choice_color_light_purple_2),
                Choice("LIGHT_GREEN_2 17", R.string.ech_dc_choice_color_light_green_2),
                Choice("LIGHT_GREEN_3 18", R.string.ech_dc_choice_color_light_green_3),
                Choice("LIGHT_CYAN_2 19", R.string.ech_dc_choice_color_light_cyan_2),
                Choice("LIGHT_RED_2 20", R.string.ech_dc_choice_color_light_red_2),
                Choice("MAGENTA 21", R.string.ech_dc_choice_color_magenta),
                Choice("LIGHT_PURPLE_3 22", R.string.ech_dc_choice_color_light_purple_3),
                Choice("LIGHT_ORANGE 23", R.string.ech_dc_choice_color_light_orange),
                Choice("ORANGE 24", R.string.ech_dc_choice_color_orange),
                Choice("LIGHT_PURPLE_4 25", R.string.ech_dc_choice_color_light_purple_4),
                Choice("LIGHT_YELLOW 26", R.string.ech_dc_choice_color_light_yellow),
                Choice("LIGHT_YELLOW_2 27", R.string.ech_dc_choice_color_light_yellow_2),
                Choice("WHITE 28", R.string.ech_dc_choice_color_white),
            ),
            defaultValue = "DEFAULT_OFF 01",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu1_screen_opacity",
            labelRes = R.string.ech_dc_opt_vmu1_screen_opacity_label,
            descriptionRes = R.string.ech_dc_opt_vmu1_screen_opacity_info,
            category = "vmu",
            choices = listOf(
                Choice("10%", R.string.ech_dc_opt_vmu1_screen_opacity_choice_v10),
                Choice("20%", R.string.ech_dc_opt_vmu1_screen_opacity_choice_v20),
                Choice("30%", R.string.ech_dc_opt_vmu1_screen_opacity_choice_v30),
                Choice("40%", R.string.ech_dc_opt_vmu1_screen_opacity_choice_v40),
                Choice("50%", R.string.ech_dc_opt_vmu1_screen_opacity_choice_v50),
                Choice("60%", R.string.ech_dc_opt_vmu1_screen_opacity_choice_v60),
                Choice("70%", R.string.ech_dc_opt_vmu1_screen_opacity_choice_v70),
                Choice("80%", R.string.ech_dc_opt_vmu1_screen_opacity_choice_v80),
                Choice("90%", R.string.ech_dc_opt_vmu1_screen_opacity_choice_v90),
                Choice("100%", R.string.ech_dc_opt_vmu1_screen_opacity_choice_v100),
            ),
            defaultValue = "100%",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu2_screen_display",
            labelRes = R.string.ech_dc_opt_vmu2_screen_display_label,
            descriptionRes = R.string.ech_dc_opt_vmu2_screen_display_info,
            category = "vmu",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu2_screen_position",
            labelRes = R.string.ech_dc_opt_vmu2_screen_position_label,
            descriptionRes = R.string.ech_dc_opt_vmu2_screen_position_info,
            category = "vmu",
            choices = listOf(
                Choice("Upper Left", R.string.ech_dc_choice_upper_left),
                Choice("Upper Right", R.string.ech_dc_choice_upper_right),
                Choice("Lower Left", R.string.ech_dc_choice_lower_left),
                Choice("Lower Right", R.string.ech_dc_choice_lower_right),
            ),
            defaultValue = "Upper Right",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu2_screen_size_mult",
            labelRes = R.string.ech_dc_opt_vmu2_screen_size_mult_label,
            descriptionRes = R.string.ech_dc_opt_vmu2_screen_size_mult_info,
            category = "vmu",
            choices = listOf(
                Choice("1x", R.string.ech_dc_opt_vmu2_screen_size_mult_choice_v1x),
                Choice("2x", R.string.ech_dc_opt_vmu2_screen_size_mult_choice_v2x),
                Choice("3x", R.string.ech_dc_opt_vmu2_screen_size_mult_choice_v3x),
                Choice("4x", R.string.ech_dc_opt_vmu2_screen_size_mult_choice_v4x),
                Choice("5x", R.string.ech_dc_opt_vmu2_screen_size_mult_choice_v5x),
            ),
            defaultValue = "1x",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu2_pixel_on_color",
            labelRes = R.string.ech_dc_opt_vmu2_pixel_on_color_label,
            descriptionRes = R.string.ech_dc_opt_vmu2_pixel_on_color_info,
            category = "vmu",
            choices = listOf(
                Choice("DEFAULT_ON 00", R.string.ech_dc_choice_color_default_on),
                Choice("DEFAULT_OFF 01", R.string.ech_dc_choice_color_default_off),
                Choice("BLACK 02", R.string.ech_dc_choice_color_black),
                Choice("BLUE 03", R.string.ech_dc_choice_color_blue),
                Choice("LIGHT_BLUE 04", R.string.ech_dc_choice_color_light_blue),
                Choice("GREEN 05", R.string.ech_dc_choice_color_green),
                Choice("CYAN 06", R.string.ech_dc_choice_color_cyan),
                Choice("CYAN_BLUE 07", R.string.ech_dc_choice_color_cyan_blue),
                Choice("LIGHT_GREEN 08", R.string.ech_dc_choice_color_light_green),
                Choice("CYAN_GREEN 09", R.string.ech_dc_choice_color_cyan_green),
                Choice("LIGHT_CYAN 10", R.string.ech_dc_choice_color_light_cyan),
                Choice("RED 11", R.string.ech_dc_choice_color_red),
                Choice("PURPLE 12", R.string.ech_dc_choice_color_purple),
                Choice("LIGHT_PURPLE 13", R.string.ech_dc_choice_color_light_purple),
                Choice("YELLOW 14", R.string.ech_dc_choice_color_yellow),
                Choice("GRAY 15", R.string.ech_dc_choice_color_gray),
                Choice("LIGHT_PURPLE_2 16", R.string.ech_dc_choice_color_light_purple_2),
                Choice("LIGHT_GREEN_2 17", R.string.ech_dc_choice_color_light_green_2),
                Choice("LIGHT_GREEN_3 18", R.string.ech_dc_choice_color_light_green_3),
                Choice("LIGHT_CYAN_2 19", R.string.ech_dc_choice_color_light_cyan_2),
                Choice("LIGHT_RED_2 20", R.string.ech_dc_choice_color_light_red_2),
                Choice("MAGENTA 21", R.string.ech_dc_choice_color_magenta),
                Choice("LIGHT_PURPLE_3 22", R.string.ech_dc_choice_color_light_purple_3),
                Choice("LIGHT_ORANGE 23", R.string.ech_dc_choice_color_light_orange),
                Choice("ORANGE 24", R.string.ech_dc_choice_color_orange),
                Choice("LIGHT_PURPLE_4 25", R.string.ech_dc_choice_color_light_purple_4),
                Choice("LIGHT_YELLOW 26", R.string.ech_dc_choice_color_light_yellow),
                Choice("LIGHT_YELLOW_2 27", R.string.ech_dc_choice_color_light_yellow_2),
                Choice("WHITE 28", R.string.ech_dc_choice_color_white),
            ),
            defaultValue = "DEFAULT_ON 00",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu2_pixel_off_color",
            labelRes = R.string.ech_dc_opt_vmu2_pixel_off_color_label,
            descriptionRes = R.string.ech_dc_opt_vmu2_pixel_off_color_info,
            category = "vmu",
            choices = listOf(
                Choice("DEFAULT_OFF 01", R.string.ech_dc_choice_color_default_off),
                Choice("DEFAULT_ON 00", R.string.ech_dc_choice_color_default_on),
                Choice("BLACK 02", R.string.ech_dc_choice_color_black),
                Choice("BLUE 03", R.string.ech_dc_choice_color_blue),
                Choice("LIGHT_BLUE 04", R.string.ech_dc_choice_color_light_blue),
                Choice("GREEN 05", R.string.ech_dc_choice_color_green),
                Choice("CYAN 06", R.string.ech_dc_choice_color_cyan),
                Choice("CYAN_BLUE 07", R.string.ech_dc_choice_color_cyan_blue),
                Choice("LIGHT_GREEN 08", R.string.ech_dc_choice_color_light_green),
                Choice("CYAN_GREEN 09", R.string.ech_dc_choice_color_cyan_green),
                Choice("LIGHT_CYAN 10", R.string.ech_dc_choice_color_light_cyan),
                Choice("RED 11", R.string.ech_dc_choice_color_red),
                Choice("PURPLE 12", R.string.ech_dc_choice_color_purple),
                Choice("LIGHT_PURPLE 13", R.string.ech_dc_choice_color_light_purple),
                Choice("YELLOW 14", R.string.ech_dc_choice_color_yellow),
                Choice("GRAY 15", R.string.ech_dc_choice_color_gray),
                Choice("LIGHT_PURPLE_2 16", R.string.ech_dc_choice_color_light_purple_2),
                Choice("LIGHT_GREEN_2 17", R.string.ech_dc_choice_color_light_green_2),
                Choice("LIGHT_GREEN_3 18", R.string.ech_dc_choice_color_light_green_3),
                Choice("LIGHT_CYAN_2 19", R.string.ech_dc_choice_color_light_cyan_2),
                Choice("LIGHT_RED_2 20", R.string.ech_dc_choice_color_light_red_2),
                Choice("MAGENTA 21", R.string.ech_dc_choice_color_magenta),
                Choice("LIGHT_PURPLE_3 22", R.string.ech_dc_choice_color_light_purple_3),
                Choice("LIGHT_ORANGE 23", R.string.ech_dc_choice_color_light_orange),
                Choice("ORANGE 24", R.string.ech_dc_choice_color_orange),
                Choice("LIGHT_PURPLE_4 25", R.string.ech_dc_choice_color_light_purple_4),
                Choice("LIGHT_YELLOW 26", R.string.ech_dc_choice_color_light_yellow),
                Choice("LIGHT_YELLOW_2 27", R.string.ech_dc_choice_color_light_yellow_2),
                Choice("WHITE 28", R.string.ech_dc_choice_color_white),
            ),
            defaultValue = "DEFAULT_OFF 01",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu2_screen_opacity",
            labelRes = R.string.ech_dc_opt_vmu2_screen_opacity_label,
            descriptionRes = R.string.ech_dc_opt_vmu2_screen_opacity_info,
            category = "vmu",
            choices = listOf(
                Choice("10%", R.string.ech_dc_opt_vmu2_screen_opacity_choice_v10),
                Choice("20%", R.string.ech_dc_opt_vmu2_screen_opacity_choice_v20),
                Choice("30%", R.string.ech_dc_opt_vmu2_screen_opacity_choice_v30),
                Choice("40%", R.string.ech_dc_opt_vmu2_screen_opacity_choice_v40),
                Choice("50%", R.string.ech_dc_opt_vmu2_screen_opacity_choice_v50),
                Choice("60%", R.string.ech_dc_opt_vmu2_screen_opacity_choice_v60),
                Choice("70%", R.string.ech_dc_opt_vmu2_screen_opacity_choice_v70),
                Choice("80%", R.string.ech_dc_opt_vmu2_screen_opacity_choice_v80),
                Choice("90%", R.string.ech_dc_opt_vmu2_screen_opacity_choice_v90),
                Choice("100%", R.string.ech_dc_opt_vmu2_screen_opacity_choice_v100),
            ),
            defaultValue = "100%",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu3_screen_display",
            labelRes = R.string.ech_dc_opt_vmu3_screen_display_label,
            descriptionRes = R.string.ech_dc_opt_vmu3_screen_display_info,
            category = "vmu",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu3_screen_position",
            labelRes = R.string.ech_dc_opt_vmu3_screen_position_label,
            descriptionRes = R.string.ech_dc_opt_vmu3_screen_position_info,
            category = "vmu",
            choices = listOf(
                Choice("Upper Left", R.string.ech_dc_choice_upper_left),
                Choice("Upper Right", R.string.ech_dc_choice_upper_right),
                Choice("Lower Left", R.string.ech_dc_choice_lower_left),
                Choice("Lower Right", R.string.ech_dc_choice_lower_right),
            ),
            defaultValue = "Lower Left",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu3_screen_size_mult",
            labelRes = R.string.ech_dc_opt_vmu3_screen_size_mult_label,
            descriptionRes = R.string.ech_dc_opt_vmu3_screen_size_mult_info,
            category = "vmu",
            choices = listOf(
                Choice("1x", R.string.ech_dc_opt_vmu3_screen_size_mult_choice_v1x),
                Choice("2x", R.string.ech_dc_opt_vmu3_screen_size_mult_choice_v2x),
                Choice("3x", R.string.ech_dc_opt_vmu3_screen_size_mult_choice_v3x),
                Choice("4x", R.string.ech_dc_opt_vmu3_screen_size_mult_choice_v4x),
                Choice("5x", R.string.ech_dc_opt_vmu3_screen_size_mult_choice_v5x),
            ),
            defaultValue = "1x",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu3_pixel_on_color",
            labelRes = R.string.ech_dc_opt_vmu3_pixel_on_color_label,
            descriptionRes = R.string.ech_dc_opt_vmu3_pixel_on_color_info,
            category = "vmu",
            choices = listOf(
                Choice("DEFAULT_ON 00", R.string.ech_dc_choice_color_default_on),
                Choice("DEFAULT_OFF 01", R.string.ech_dc_choice_color_default_off),
                Choice("BLACK 02", R.string.ech_dc_choice_color_black),
                Choice("BLUE 03", R.string.ech_dc_choice_color_blue),
                Choice("LIGHT_BLUE 04", R.string.ech_dc_choice_color_light_blue),
                Choice("GREEN 05", R.string.ech_dc_choice_color_green),
                Choice("CYAN 06", R.string.ech_dc_choice_color_cyan),
                Choice("CYAN_BLUE 07", R.string.ech_dc_choice_color_cyan_blue),
                Choice("LIGHT_GREEN 08", R.string.ech_dc_choice_color_light_green),
                Choice("CYAN_GREEN 09", R.string.ech_dc_choice_color_cyan_green),
                Choice("LIGHT_CYAN 10", R.string.ech_dc_choice_color_light_cyan),
                Choice("RED 11", R.string.ech_dc_choice_color_red),
                Choice("PURPLE 12", R.string.ech_dc_choice_color_purple),
                Choice("LIGHT_PURPLE 13", R.string.ech_dc_choice_color_light_purple),
                Choice("YELLOW 14", R.string.ech_dc_choice_color_yellow),
                Choice("GRAY 15", R.string.ech_dc_choice_color_gray),
                Choice("LIGHT_PURPLE_2 16", R.string.ech_dc_choice_color_light_purple_2),
                Choice("LIGHT_GREEN_2 17", R.string.ech_dc_choice_color_light_green_2),
                Choice("LIGHT_GREEN_3 18", R.string.ech_dc_choice_color_light_green_3),
                Choice("LIGHT_CYAN_2 19", R.string.ech_dc_choice_color_light_cyan_2),
                Choice("LIGHT_RED_2 20", R.string.ech_dc_choice_color_light_red_2),
                Choice("MAGENTA 21", R.string.ech_dc_choice_color_magenta),
                Choice("LIGHT_PURPLE_3 22", R.string.ech_dc_choice_color_light_purple_3),
                Choice("LIGHT_ORANGE 23", R.string.ech_dc_choice_color_light_orange),
                Choice("ORANGE 24", R.string.ech_dc_choice_color_orange),
                Choice("LIGHT_PURPLE_4 25", R.string.ech_dc_choice_color_light_purple_4),
                Choice("LIGHT_YELLOW 26", R.string.ech_dc_choice_color_light_yellow),
                Choice("LIGHT_YELLOW_2 27", R.string.ech_dc_choice_color_light_yellow_2),
                Choice("WHITE 28", R.string.ech_dc_choice_color_white),
            ),
            defaultValue = "DEFAULT_ON 00",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu3_pixel_off_color",
            labelRes = R.string.ech_dc_opt_vmu3_pixel_off_color_label,
            descriptionRes = R.string.ech_dc_opt_vmu3_pixel_off_color_info,
            category = "vmu",
            choices = listOf(
                Choice("DEFAULT_OFF 01", R.string.ech_dc_choice_color_default_off),
                Choice("DEFAULT_ON 00", R.string.ech_dc_choice_color_default_on),
                Choice("BLACK 02", R.string.ech_dc_choice_color_black),
                Choice("BLUE 03", R.string.ech_dc_choice_color_blue),
                Choice("LIGHT_BLUE 04", R.string.ech_dc_choice_color_light_blue),
                Choice("GREEN 05", R.string.ech_dc_choice_color_green),
                Choice("CYAN 06", R.string.ech_dc_choice_color_cyan),
                Choice("CYAN_BLUE 07", R.string.ech_dc_choice_color_cyan_blue),
                Choice("LIGHT_GREEN 08", R.string.ech_dc_choice_color_light_green),
                Choice("CYAN_GREEN 09", R.string.ech_dc_choice_color_cyan_green),
                Choice("LIGHT_CYAN 10", R.string.ech_dc_choice_color_light_cyan),
                Choice("RED 11", R.string.ech_dc_choice_color_red),
                Choice("PURPLE 12", R.string.ech_dc_choice_color_purple),
                Choice("LIGHT_PURPLE 13", R.string.ech_dc_choice_color_light_purple),
                Choice("YELLOW 14", R.string.ech_dc_choice_color_yellow),
                Choice("GRAY 15", R.string.ech_dc_choice_color_gray),
                Choice("LIGHT_PURPLE_2 16", R.string.ech_dc_choice_color_light_purple_2),
                Choice("LIGHT_GREEN_2 17", R.string.ech_dc_choice_color_light_green_2),
                Choice("LIGHT_GREEN_3 18", R.string.ech_dc_choice_color_light_green_3),
                Choice("LIGHT_CYAN_2 19", R.string.ech_dc_choice_color_light_cyan_2),
                Choice("LIGHT_RED_2 20", R.string.ech_dc_choice_color_light_red_2),
                Choice("MAGENTA 21", R.string.ech_dc_choice_color_magenta),
                Choice("LIGHT_PURPLE_3 22", R.string.ech_dc_choice_color_light_purple_3),
                Choice("LIGHT_ORANGE 23", R.string.ech_dc_choice_color_light_orange),
                Choice("ORANGE 24", R.string.ech_dc_choice_color_orange),
                Choice("LIGHT_PURPLE_4 25", R.string.ech_dc_choice_color_light_purple_4),
                Choice("LIGHT_YELLOW 26", R.string.ech_dc_choice_color_light_yellow),
                Choice("LIGHT_YELLOW_2 27", R.string.ech_dc_choice_color_light_yellow_2),
                Choice("WHITE 28", R.string.ech_dc_choice_color_white),
            ),
            defaultValue = "DEFAULT_OFF 01",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu3_screen_opacity",
            labelRes = R.string.ech_dc_opt_vmu3_screen_opacity_label,
            descriptionRes = R.string.ech_dc_opt_vmu3_screen_opacity_info,
            category = "vmu",
            choices = listOf(
                Choice("10%", R.string.ech_dc_opt_vmu3_screen_opacity_choice_v10),
                Choice("20%", R.string.ech_dc_opt_vmu3_screen_opacity_choice_v20),
                Choice("30%", R.string.ech_dc_opt_vmu3_screen_opacity_choice_v30),
                Choice("40%", R.string.ech_dc_opt_vmu3_screen_opacity_choice_v40),
                Choice("50%", R.string.ech_dc_opt_vmu3_screen_opacity_choice_v50),
                Choice("60%", R.string.ech_dc_opt_vmu3_screen_opacity_choice_v60),
                Choice("70%", R.string.ech_dc_opt_vmu3_screen_opacity_choice_v70),
                Choice("80%", R.string.ech_dc_opt_vmu3_screen_opacity_choice_v80),
                Choice("90%", R.string.ech_dc_opt_vmu3_screen_opacity_choice_v90),
                Choice("100%", R.string.ech_dc_opt_vmu3_screen_opacity_choice_v100),
            ),
            defaultValue = "100%",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu4_screen_display",
            labelRes = R.string.ech_dc_opt_vmu4_screen_display_label,
            descriptionRes = R.string.ech_dc_opt_vmu4_screen_display_info,
            category = "vmu",
            choices = listOf(
                Choice("disabled", R.string.ech_dc_choice_disabled),
                Choice("enabled", R.string.ech_dc_choice_enabled),
            ),
            defaultValue = "disabled",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu4_screen_position",
            labelRes = R.string.ech_dc_opt_vmu4_screen_position_label,
            descriptionRes = R.string.ech_dc_opt_vmu4_screen_position_info,
            category = "vmu",
            choices = listOf(
                Choice("Upper Left", R.string.ech_dc_choice_upper_left),
                Choice("Upper Right", R.string.ech_dc_choice_upper_right),
                Choice("Lower Left", R.string.ech_dc_choice_lower_left),
                Choice("Lower Right", R.string.ech_dc_choice_lower_right),
            ),
            defaultValue = "Lower Right",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu4_screen_size_mult",
            labelRes = R.string.ech_dc_opt_vmu4_screen_size_mult_label,
            descriptionRes = R.string.ech_dc_opt_vmu4_screen_size_mult_info,
            category = "vmu",
            choices = listOf(
                Choice("1x", R.string.ech_dc_opt_vmu4_screen_size_mult_choice_v1x),
                Choice("2x", R.string.ech_dc_opt_vmu4_screen_size_mult_choice_v2x),
                Choice("3x", R.string.ech_dc_opt_vmu4_screen_size_mult_choice_v3x),
                Choice("4x", R.string.ech_dc_opt_vmu4_screen_size_mult_choice_v4x),
                Choice("5x", R.string.ech_dc_opt_vmu4_screen_size_mult_choice_v5x),
            ),
            defaultValue = "1x",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu4_pixel_on_color",
            labelRes = R.string.ech_dc_opt_vmu4_pixel_on_color_label,
            descriptionRes = R.string.ech_dc_opt_vmu4_pixel_on_color_info,
            category = "vmu",
            choices = listOf(
                Choice("DEFAULT_ON 00", R.string.ech_dc_choice_color_default_on),
                Choice("DEFAULT_OFF 01", R.string.ech_dc_choice_color_default_off),
                Choice("BLACK 02", R.string.ech_dc_choice_color_black),
                Choice("BLUE 03", R.string.ech_dc_choice_color_blue),
                Choice("LIGHT_BLUE 04", R.string.ech_dc_choice_color_light_blue),
                Choice("GREEN 05", R.string.ech_dc_choice_color_green),
                Choice("CYAN 06", R.string.ech_dc_choice_color_cyan),
                Choice("CYAN_BLUE 07", R.string.ech_dc_choice_color_cyan_blue),
                Choice("LIGHT_GREEN 08", R.string.ech_dc_choice_color_light_green),
                Choice("CYAN_GREEN 09", R.string.ech_dc_choice_color_cyan_green),
                Choice("LIGHT_CYAN 10", R.string.ech_dc_choice_color_light_cyan),
                Choice("RED 11", R.string.ech_dc_choice_color_red),
                Choice("PURPLE 12", R.string.ech_dc_choice_color_purple),
                Choice("LIGHT_PURPLE 13", R.string.ech_dc_choice_color_light_purple),
                Choice("YELLOW 14", R.string.ech_dc_choice_color_yellow),
                Choice("GRAY 15", R.string.ech_dc_choice_color_gray),
                Choice("LIGHT_PURPLE_2 16", R.string.ech_dc_choice_color_light_purple_2),
                Choice("LIGHT_GREEN_2 17", R.string.ech_dc_choice_color_light_green_2),
                Choice("LIGHT_GREEN_3 18", R.string.ech_dc_choice_color_light_green_3),
                Choice("LIGHT_CYAN_2 19", R.string.ech_dc_choice_color_light_cyan_2),
                Choice("LIGHT_RED_2 20", R.string.ech_dc_choice_color_light_red_2),
                Choice("MAGENTA 21", R.string.ech_dc_choice_color_magenta),
                Choice("LIGHT_PURPLE_3 22", R.string.ech_dc_choice_color_light_purple_3),
                Choice("LIGHT_ORANGE 23", R.string.ech_dc_choice_color_light_orange),
                Choice("ORANGE 24", R.string.ech_dc_choice_color_orange),
                Choice("LIGHT_PURPLE_4 25", R.string.ech_dc_choice_color_light_purple_4),
                Choice("LIGHT_YELLOW 26", R.string.ech_dc_choice_color_light_yellow),
                Choice("LIGHT_YELLOW_2 27", R.string.ech_dc_choice_color_light_yellow_2),
                Choice("WHITE 28", R.string.ech_dc_choice_color_white),
            ),
            defaultValue = "DEFAULT_ON 00",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu4_pixel_off_color",
            labelRes = R.string.ech_dc_opt_vmu4_pixel_off_color_label,
            descriptionRes = R.string.ech_dc_opt_vmu4_pixel_off_color_info,
            category = "vmu",
            choices = listOf(
                Choice("DEFAULT_OFF 01", R.string.ech_dc_choice_color_default_off),
                Choice("DEFAULT_ON 00", R.string.ech_dc_choice_color_default_on),
                Choice("BLACK 02", R.string.ech_dc_choice_color_black),
                Choice("BLUE 03", R.string.ech_dc_choice_color_blue),
                Choice("LIGHT_BLUE 04", R.string.ech_dc_choice_color_light_blue),
                Choice("GREEN 05", R.string.ech_dc_choice_color_green),
                Choice("CYAN 06", R.string.ech_dc_choice_color_cyan),
                Choice("CYAN_BLUE 07", R.string.ech_dc_choice_color_cyan_blue),
                Choice("LIGHT_GREEN 08", R.string.ech_dc_choice_color_light_green),
                Choice("CYAN_GREEN 09", R.string.ech_dc_choice_color_cyan_green),
                Choice("LIGHT_CYAN 10", R.string.ech_dc_choice_color_light_cyan),
                Choice("RED 11", R.string.ech_dc_choice_color_red),
                Choice("PURPLE 12", R.string.ech_dc_choice_color_purple),
                Choice("LIGHT_PURPLE 13", R.string.ech_dc_choice_color_light_purple),
                Choice("YELLOW 14", R.string.ech_dc_choice_color_yellow),
                Choice("GRAY 15", R.string.ech_dc_choice_color_gray),
                Choice("LIGHT_PURPLE_2 16", R.string.ech_dc_choice_color_light_purple_2),
                Choice("LIGHT_GREEN_2 17", R.string.ech_dc_choice_color_light_green_2),
                Choice("LIGHT_GREEN_3 18", R.string.ech_dc_choice_color_light_green_3),
                Choice("LIGHT_CYAN_2 19", R.string.ech_dc_choice_color_light_cyan_2),
                Choice("LIGHT_RED_2 20", R.string.ech_dc_choice_color_light_red_2),
                Choice("MAGENTA 21", R.string.ech_dc_choice_color_magenta),
                Choice("LIGHT_PURPLE_3 22", R.string.ech_dc_choice_color_light_purple_3),
                Choice("LIGHT_ORANGE 23", R.string.ech_dc_choice_color_light_orange),
                Choice("ORANGE 24", R.string.ech_dc_choice_color_orange),
                Choice("LIGHT_PURPLE_4 25", R.string.ech_dc_choice_color_light_purple_4),
                Choice("LIGHT_YELLOW 26", R.string.ech_dc_choice_color_light_yellow),
                Choice("LIGHT_YELLOW_2 27", R.string.ech_dc_choice_color_light_yellow_2),
                Choice("WHITE 28", R.string.ech_dc_choice_color_white),
            ),
            defaultValue = "DEFAULT_OFF 01",
        ),
        // vmu
        Option(
            key = "ech_dc_vmu4_screen_opacity",
            labelRes = R.string.ech_dc_opt_vmu4_screen_opacity_label,
            descriptionRes = R.string.ech_dc_opt_vmu4_screen_opacity_info,
            category = "vmu",
            choices = listOf(
                Choice("10%", R.string.ech_dc_opt_vmu4_screen_opacity_choice_v10),
                Choice("20%", R.string.ech_dc_opt_vmu4_screen_opacity_choice_v20),
                Choice("30%", R.string.ech_dc_opt_vmu4_screen_opacity_choice_v30),
                Choice("40%", R.string.ech_dc_opt_vmu4_screen_opacity_choice_v40),
                Choice("50%", R.string.ech_dc_opt_vmu4_screen_opacity_choice_v50),
                Choice("60%", R.string.ech_dc_opt_vmu4_screen_opacity_choice_v60),
                Choice("70%", R.string.ech_dc_opt_vmu4_screen_opacity_choice_v70),
                Choice("80%", R.string.ech_dc_opt_vmu4_screen_opacity_choice_v80),
                Choice("90%", R.string.ech_dc_opt_vmu4_screen_opacity_choice_v90),
                Choice("100%", R.string.ech_dc_opt_vmu4_screen_opacity_choice_v100),
            ),
            defaultValue = "100%",
        ),
    )

    private val optionsByKey: Map<String, Option> by lazy { optionList.associateBy { it.key } }

    /**
     * Core option that backs the app's image-quality setting. The settings UI
     * edits it through [com.sbro.emucoreh.core.UpscaleConfig] instead of
     * listing it as a standalone core option.
     */
    const val INTERNAL_RESOLUTION_KEY = "ech_dc_internal_resolution"

    /**
     * Legacy option retained for migration; the app always uses imported firmware.
     */
    const val HLE_BIOS_KEY = "ech_dc_hle_bios"

    private val managedKeys: Set<String> = setOf(
        "ech_dc_custom_textures",
        "ech_dc_dump_replaced_textures",
        "ech_dc_dump_textures",
        INTERNAL_RESOLUTION_KEY,
        HLE_BIOS_KEY,
        "ech_dc_preload_custom_textures",
    )

    fun forCategory(categoryKey: String): List<Option> =
        optionList.filter { it.category == categoryKey && it.key != HLE_BIOS_KEY }

    fun option(key: String): Option? = optionsByKey[key]

    fun isManagedKey(key: String): Boolean = key in managedKeys
    fun supportsGameOverride(key: String): Boolean = key != INTERNAL_RESOLUTION_KEY && key != HLE_BIOS_KEY

    /** Resolve and validate overrides before the core reads its boot options. */
    fun startupOptions(global: Map<String, String>, game: Map<String, String>): Map<String, String> {
        // Native option values survive consecutive sessions using the same core.
        // Reassert defaults too, otherwise an old game's MMU/frame-skip/region
        // overrides silently leak into the next game after its profile is cleared.
        val result = optionList.filterNot { isManagedKey(it.key) }
            .associateTo(mutableMapOf()) { it.key to it.defaultValue }
        for (source in listOf(global, game)) {
            for ((key, value) in source) {
                if (key == HLE_BIOS_KEY) continue
                val option = option(key) ?: continue
                if (option.choices.any { it.value == value }) result[key] = value
            }
        }
        return result
    }

    /** System options without the network ones, which live in the Network tab. */
    fun systemOptions(): List<Option> = forCategory("system").filterNot { it.key in networkKeys }

    /**
     * Video options for the settings UI. The internal resolution is owned by
     * the app's image-quality setting (see [com.sbro.emucoreh.core.UpscaleConfig]),
     * which drives this same core option, so it must not be edited here.
     */
    fun videoOptions(): List<Option> =
        forCategory("video").filterNot { it.key == INTERNAL_RESOLUTION_KEY }

    fun performanceOptions(): List<Option> = forCategory("performance")

    fun hacksOptions(): List<Option> = forCategory("hacks")

    /** Input options without the network ones, which live in the Network tab. */
    fun inputOptions(): List<Option> = forCategory("input").filterNot { it.key in networkKeys }

    fun expansionsOptions(): List<Option> = forCategory("expansions")

    fun vmuOptions(): List<Option> = forCategory("vmu")

    private val networkKeys: Set<String> = setOf(
        "ech_dc_emulate_bba",
        "ech_dc_upnp",
        "ech_dc_dcnet",
        "ech_dc_network_output",
    )

    /** Network options, grouped for the Network settings tab. */
    fun networkOptions(): List<Option> = optionList.filter { it.key in networkKeys }

    /** In-game options; resolution remains owned by the image-quality control. */
    fun gameMenuGraphicsOptions(): List<Option> =
        videoOptions().filterNot { isManagedKey(it.key) }

    fun gameMenuEmulationOptions(): List<Option> =
        systemOptions() + performanceOptions() + hacksOptions() + vmuOptions() + networkOptions()

    fun gameMenuControlsOptions(): List<Option> = inputOptions() + expansionsOptions()
}
