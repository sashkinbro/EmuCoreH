// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.core

import android.content.Context
import com.sbro.emucoreh.R

/** Only options actually implemented by the ECH-MD libretro shim. */
object SegaCoreOptions {
    private fun toggle(key: String, label: Int, description: Int, default: String = "disabled") = EchDcCoreOptions.Option(
        key, label, description, if (key in setOf("ech_md_genesis_lpf", "ech_md_sms_fm")) "audio" else "video", listOf(
            EchDcCoreOptions.Choice("enabled", R.string.ech_dc_choice_enabled),
            EchDcCoreOptions.Choice("disabled", R.string.ech_dc_choice_disabled)
        ), default
    )
    private val region = EchDcCoreOptions.Option("ech_md_region", R.string.sega_region,
        R.string.sega_region_help, "system", listOf(
            EchDcCoreOptions.Choice("auto", R.string.settings_aspect_ratio_auto),
            EchDcCoreOptions.Choice("americas", R.string.ech_dc_opt_region_choice_usa),
            EchDcCoreOptions.Choice("europe", R.string.ech_dc_opt_region_choice_europe),
            EchDcCoreOptions.Choice("japan", R.string.ech_dc_opt_region_choice_japan)
        ), "auto")
    private val timing = EchDcCoreOptions.Option("ech_md_timing", R.string.sega_timing,
        R.string.sega_timing_help, "system", listOf(
            EchDcCoreOptions.Choice("auto", R.string.settings_aspect_ratio_auto),
            EchDcCoreOptions.Choice("ntsc", R.string.sega_ntsc),
            EchDcCoreOptions.Choice("pal", R.string.sega_pal)
        ), "auto")
    private val sh2Clock = EchDcCoreOptions.Option("ech_md_32x_sh2_clock", R.string.sega_sh2_clock,
        R.string.sega_sh2_clock_help, "system", listOf(
            EchDcCoreOptions.Choice("100", R.string.sega_sh2_clock_100),
            EchDcCoreOptions.Choice("67", R.string.sega_sh2_clock_67),
            EchDcCoreOptions.Choice("33", R.string.sega_sh2_clock_33)
        ), "100")
    private val sh2Jit = EchDcCoreOptions.Option("ech_md_sh2_jit", R.string.sega_sh2_jit,
        R.string.sega_sh2_jit_help, "system", listOf(
            EchDcCoreOptions.Choice("enabled", R.string.ech_dc_choice_enabled),
            EchDcCoreOptions.Choice("disabled", R.string.ech_dc_choice_disabled)
        ), "enabled")

    fun options(platform: EmulationPlatform, liveOnly: Boolean = false): List<EchDcCoreOptions.Option> {
        if (!platform.isSega) return emptyList()
        return buildList {
            if (!liveOnly) {
                if (platform != EmulationPlatform.SG_1000) add(region)
                if (platform != EmulationPlatform.GAME_GEAR) add(timing)
            }
            if (platform == EmulationPlatform.SEGA_32X) {
                add(sh2Clock)
                add(sh2Jit)
            }
            if (platform != EmulationPlatform.SG_1000) add(toggle("ech_md_remove_sprite_limit", R.string.sega_remove_sprite_limit, R.string.sega_sprite_limit_help))
            if (platform in setOf(EmulationPlatform.GENESIS, EmulationPlatform.SEGA_CD, EmulationPlatform.SEGA_32X))
                add(toggle("ech_md_genesis_lpf", R.string.sega_low_pass_filter, R.string.sega_low_pass_help, "enabled"))
            if (platform == EmulationPlatform.MASTER_SYSTEM) {
                add(toggle("ech_md_sms_fm", R.string.sega_fm_audio, R.string.sega_fm_audio_help, "enabled"))
                add(toggle("ech_md_sms_crop_vertical_border", R.string.sega_crop_border, R.string.sega_crop_border_help, "enabled"))
            }
            if (platform == EmulationPlatform.GAME_GEAR)
                add(toggle("ech_md_gg_sms_resolution", R.string.sega_gg_resolution, R.string.sega_gg_resolution_help))
        }
    }

    private fun preferences(context: Context) = context.applicationContext.getSharedPreferences("ech_md_core_options", Context.MODE_PRIVATE)

    // Preserve historical unscoped overrides in the default Genesis profile only; keep other systems independent.
    fun value(context: Context, key: String, platform: EmulationPlatform = CoreRuntime.platform): String? {
        if (!platform.isSega) return null
        return preferences(context).getString(segaOptionStorageKey(platform, key), null)
            ?: if (platform == EmulationPlatform.GENESIS) preferences(context).getString(key, null) else null
    }

    fun persistedEntries(context: Context, platform: EmulationPlatform = CoreRuntime.platform): Map<String, String> =
        options(platform).mapNotNull { option -> value(context, option.key, platform)?.let { option.key to it } }.toMap()

    fun resetAll(context: Context) { check(preferences(context).edit().clear().commit()) }

    fun set(context: Context, key: String, value: String, platform: EmulationPlatform = CoreRuntime.platform) {
        val option = options(platform).firstOrNull { it.key == key } ?: return
        if (option.choices.none { it.value == value }) return
        preferences(context).edit().putString(segaOptionStorageKey(platform, key), value).apply()
    }
}

internal fun segaOptionStorageKey(platform: EmulationPlatform, key: String): String = "${platform.name}:$key"
