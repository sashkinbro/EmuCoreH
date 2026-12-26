// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.core

import android.content.Context
import com.sbro.emucoreh.R

/** Options of the bundled ECH-M3 core. */
object Model3CoreOptions {
    const val CPU_RECOMPILER_KEY = "ech_m3_emucoreh_ppc_jit"
    const val CPU_SPEED_KEY = "ech_m3_emucoreh_ppc_mhz"

    private val definitions = listOf(
        EchDcCoreOptions.Option(CPU_RECOMPILER_KEY, R.string.model3_cpu_jit, R.string.model3_cpu_jit_help, "system",
            listOf(EchDcCoreOptions.Choice("enabled", R.string.ech_dc_choice_enabled),
                EchDcCoreOptions.Choice("disabled", R.string.ech_dc_choice_disabled)), "enabled"),
        EchDcCoreOptions.Option(CPU_SPEED_KEY, R.string.model3_cpu_speed, R.string.model3_cpu_speed_help, "system",
            listOf(EchDcCoreOptions.Choice("real", R.string.model3_cpu_speed_arcade),
                EchDcCoreOptions.Choice("50", R.string.model3_cpu_speed_low)), "real")
    )

    /** The core reads its options when a game is loaded, so none of them is live. */
    fun options(platform: EmulationPlatform = EmulationPlatform.MODEL_3, liveOnly: Boolean = false): List<EchDcCoreOptions.Option> =
        if (!platform.isModel3 || liveOnly) emptyList() else definitions

    private fun preferences(context: Context) = context.applicationContext.getSharedPreferences("model3_core_options", Context.MODE_PRIVATE)

    fun value(context: Context, key: String): String? {
        val option = definitions.firstOrNull { it.key == key } ?: return null
        return preferences(context).getString(key, null)?.takeIf { value -> option.choices.any { it.value == value } }
    }

    fun set(context: Context, key: String, value: String) {
        val option = definitions.firstOrNull { it.key == key } ?: return
        if (option.choices.any { it.value == value }) preferences(context).edit().putString(key, value).apply()
    }

    fun resetAll(context: Context) { check(preferences(context).edit().clear().commit()) }
}
