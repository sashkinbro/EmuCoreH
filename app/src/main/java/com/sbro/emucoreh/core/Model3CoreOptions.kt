package com.sbro.emucoreh.core

import android.content.Context
import com.sbro.emucoreh.R

/** Options of the bundled Supermodel core. */
object Model3CoreOptions {
    const val CPU_RECOMPILER_KEY = "supermodel_emucoreh_ppc_jit"
    const val CPU_SPEED_KEY = "supermodel_emucoreh_ppc_mhz"

    private val definitions = listOf(
        FlycastCoreOptions.Option(CPU_RECOMPILER_KEY, R.string.model3_cpu_jit, R.string.model3_cpu_jit_help, "system",
            listOf(FlycastCoreOptions.Choice("enabled", R.string.flycast_choice_enabled),
                FlycastCoreOptions.Choice("disabled", R.string.flycast_choice_disabled)), "enabled"),
        FlycastCoreOptions.Option(CPU_SPEED_KEY, R.string.model3_cpu_speed, R.string.model3_cpu_speed_help, "system",
            listOf(FlycastCoreOptions.Choice("real", R.string.model3_cpu_speed_arcade),
                FlycastCoreOptions.Choice("50", R.string.model3_cpu_speed_low)), "real")
    )

    /** The core reads its options when a game is loaded, so none of them is live. */
    fun options(platform: EmulationPlatform = EmulationPlatform.MODEL_3, liveOnly: Boolean = false): List<FlycastCoreOptions.Option> =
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
