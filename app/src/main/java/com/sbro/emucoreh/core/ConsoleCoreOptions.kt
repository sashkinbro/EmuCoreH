package com.sbro.emucoreh.core

import android.content.Context

/** Options of every core but Flycast, which has its own large catalogue and store. */
object ConsoleCoreOptions {
    fun options(platform: EmulationPlatform, liveOnly: Boolean = false): List<FlycastCoreOptions.Option> = when {
        platform.isSega -> SegaCoreOptions.options(platform, liveOnly)
        platform.isSaturn -> SaturnCoreOptions.options(platform, liveOnly)
        platform.isModel3 -> Model3CoreOptions.options(platform, liveOnly)
        else -> emptyList()
    }

    fun options(platform: EmulationPlatform, category: String, liveOnly: Boolean = false): List<FlycastCoreOptions.Option> =
        options(platform, liveOnly).filter { it.category == category }

    /** The value chosen by the user for all games of [platform], or null. */
    fun value(context: Context, key: String, platform: EmulationPlatform): String? = when {
        platform.isSega -> SegaCoreOptions.value(context, key, platform)
        platform.isSaturn -> SaturnCoreOptions.value(context, key, platform)
        platform.isModel3 -> Model3CoreOptions.value(context, key)
        else -> null
    }

    fun set(context: Context, key: String, value: String, platform: EmulationPlatform) {
        when {
            platform.isSega -> SegaCoreOptions.set(context, key, value, platform)
            platform.isSaturn -> SaturnCoreOptions.set(context, key, value, platform)
            platform.isModel3 -> Model3CoreOptions.set(context, key, value)
        }
    }

    fun persistedEntries(context: Context, platform: EmulationPlatform): Map<String, String> =
        options(platform).mapNotNull { option -> value(context, option.key, platform)?.let { option.key to it } }.toMap()

    /** What the core gets at launch: the game's own value, the global one or the default, whichever is valid first. */
    fun launchValues(context: Context, platform: EmulationPlatform, gameOverrides: Map<String, String>): Map<String, String> =
        launchValues(options(platform), persistedEntries(context, platform), gameOverrides)

    internal fun launchValues(options: List<FlycastCoreOptions.Option>, global: Map<String, String>, game: Map<String, String>): Map<String, String> =
        options.associate { option ->
            option.key to ((global + game)[option.key]?.takeIf { value -> option.choices.any { it.value == value } } ?: option.defaultValue)
        }

    /** Platform to store [key] for, null for a Flycast option; the consoles of the Sega core keep separate values. */
    fun ownerOf(key: String, current: EmulationPlatform): EmulationPlatform? = when {
        key.startsWith("jgenesis_") -> current
        key.startsWith("beetle_saturn_") -> EmulationPlatform.SATURN
        key.startsWith("supermodel_") -> EmulationPlatform.MODEL_3
        else -> null
    }

    /** Options whose rows say that the game has to be started again. */
    fun needsRestartNote(key: String): Boolean = key == "beetle_saturn_cdimagecache" ||
        key == Model3CoreOptions.CPU_RECOMPILER_KEY || key == Model3CoreOptions.CPU_SPEED_KEY

    fun resetAll(context: Context) {
        SegaCoreOptions.resetAll(context)
        SaturnCoreOptions.resetAll(context)
        Model3CoreOptions.resetAll(context)
    }
}
