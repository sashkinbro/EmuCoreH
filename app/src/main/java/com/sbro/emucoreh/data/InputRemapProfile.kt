// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.data

import android.content.Context
import com.sbro.emucoreh.core.EmulationPlatform
import com.sbro.emucoreh.core.EmulatorStorage
import com.sbro.emucoreh.core.SegaControlProfiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * What the game sees for each pad input, on top of every input device (touch overlay, gamepad,
 * keyboard). Keys are the bridge's pad key codes (see [PadKeys]); every console shares them and
 * [sanitizedFor] keeps only what that console's controller has.
 */
@Serializable
data class InputRemapProfile(
    /** Swap the two main face buttons (Japanese confirm/cancel layout). */
    val swapConfirm: Boolean = false,
    /** L1 <-> L2 and R1 <-> R2. */
    val swapShoulders: Boolean = false,
    /** Left stick <-> right stick, including L3 <-> R3. */
    val swapSticks: Boolean = false,
    /** D-pad drives the left stick (full tilt) instead of the D-pad. */
    val dpadAsLeftStick: Boolean = false,
    /** Left stick drives the D-pad (8 directions) instead of the stick. */
    val leftStickAsDpad: Boolean = false,
    /** Explicit per-button remaps, applied after the swaps: source key -> target key, [PadKeys.NONE] disables. */
    val buttonRemap: Map<Int, Int> = emptyMap(),
    /** Game buttons that auto-fire while held. */
    val turboKeys: Set<Int> = emptySet(),
    val turboRateHz: Int = DEFAULT_TURBO_RATE_HZ,
    /** Game buttons that latch: one press holds, the next releases. */
    val toggleKeys: Set<Int> = emptySet(),
    /** Left stick tilt while the walk modifier is held, in percent. */
    val walkPercent: Int = DEFAULT_WALK_PERCENT,
    /** Analog L2/R2 below this travel count as released. */
    val triggerDeadzonePercent: Int = 0,
    /** Analog L2/R2 past the dead zone report full press. */
    val digitalTriggers: Boolean = false
) {
    val isDefault: Boolean get() = this == InputRemapProfile()

    fun sanitized(): InputRemapProfile = copy(
        buttonRemap = buttonRemap.filter { (from, to) -> from in PadKeys.REMAPPABLE && (to in PadKeys.REMAPPABLE || to == PadKeys.NONE) && from != to },
        turboKeys = turboKeys.filterTo(LinkedHashSet()) { it in PadKeys.TURBO_CAPABLE },
        toggleKeys = toggleKeys.filterTo(LinkedHashSet()) { it in PadKeys.TURBO_CAPABLE },
        turboRateHz = turboRateHz.coerceIn(MIN_TURBO_RATE_HZ, MAX_TURBO_RATE_HZ),
        walkPercent = walkPercent.coerceIn(MIN_WALK_PERCENT, 100),
        triggerDeadzonePercent = triggerDeadzonePercent.coerceIn(0, MAX_TRIGGER_DEADZONE_PERCENT)
    )

    /** [sanitized] plus everything the [platform]'s controller cannot use (buttons it lacks, stick and trigger options). */
    fun sanitizedFor(platform: EmulationPlatform): InputRemapProfile {
        val base = sanitized()
        val keys = PadKeys.supportedKeys(platform)
        val analog = PadKeys.hasAnalog(platform)
        return base.copy(
            swapShoulders = base.swapShoulders && analog,
            swapSticks = base.swapSticks && analog,
            dpadAsLeftStick = base.dpadAsLeftStick && analog,
            leftStickAsDpad = base.leftStickAsDpad && analog,
            buttonRemap = base.buttonRemap.filter { (from, to) -> from in keys && (to in keys || to == PadKeys.NONE) },
            turboKeys = base.turboKeys.filterTo(LinkedHashSet()) { it in keys },
            toggleKeys = base.toggleKeys.filterTo(LinkedHashSet()) { it in keys },
            walkPercent = if (analog) base.walkPercent else DEFAULT_WALK_PERCENT,
            triggerDeadzonePercent = if (analog) base.triggerDeadzonePercent else 0,
            digitalTriggers = base.digitalTriggers && analog
        )
    }

    companion object {
        const val DEFAULT_TURBO_RATE_HZ = 12
        const val MIN_TURBO_RATE_HZ = 4
        const val MAX_TURBO_RATE_HZ = 30
        const val DEFAULT_WALK_PERCENT = 50
        const val MIN_WALK_PERCENT = 10
        const val MAX_TRIGGER_DEADZONE_PERCENT = 80
    }
}

/** Pad key codes as the cores' bridge understands them (shared by every console), plus app-side virtual keys. */
object PadKeys {
    const val NONE = -1
    const val UP = 19
    const val DOWN = 20
    const val LEFT = 21
    const val RIGHT = 22
    const val CROSS = 96
    const val CIRCLE = 97
    const val SQUARE = 99
    const val TRIANGLE = 100
    const val L1 = 102
    const val R1 = 103
    const val L2 = 104
    const val R2 = 105
    const val L3 = 106
    const val R3 = 107
    const val START = 108
    const val SELECT = 109
    const val LEFT_STICK_UP = 110
    const val LEFT_STICK_RIGHT = 111
    const val LEFT_STICK_DOWN = 112
    const val LEFT_STICK_LEFT = 113
    const val RIGHT_STICK_UP = 120
    const val RIGHT_STICK_RIGHT = 121
    const val RIGHT_STICK_DOWN = 122
    const val RIGHT_STICK_LEFT = 123

    /** Virtual: while held, the left stick tilt is scaled to [InputRemapProfile.walkPercent]. Never reaches the core. */
    const val WALK = 131

    val DPAD = listOf(UP, RIGHT, DOWN, LEFT)
    val LEFT_STICK = listOf(LEFT_STICK_UP, LEFT_STICK_RIGHT, LEFT_STICK_DOWN, LEFT_STICK_LEFT)
    val RIGHT_STICK = listOf(RIGHT_STICK_UP, RIGHT_STICK_RIGHT, RIGHT_STICK_DOWN, RIGHT_STICK_LEFT)
    val STICK_DIRECTIONS: Set<Int> = (LEFT_STICK + RIGHT_STICK).toSet()

    /** Buttons offered in the remap table, in pad order. */
    val BUTTONS = listOf(CROSS, CIRCLE, SQUARE, TRIANGLE, L1, R1, L2, R2, L3, R3, START, SELECT, UP, DOWN, LEFT, RIGHT)
    val REMAPPABLE: Set<Int> = (BUTTONS + LEFT_STICK + RIGHT_STICK).toSet()
    val TURBO_CAPABLE: Set<Int> = setOf(CROSS, CIRCLE, SQUARE, TRIANGLE, L1, R1, L2, R2, L3, R3, UP, DOWN, LEFT, RIGHT)

    fun label(key: Int): String = when (key) {
        CROSS -> "A"
        CIRCLE -> "B"
        SQUARE -> "X"
        TRIANGLE -> "Y"
        L1 -> "L1"
        R1 -> "R1"
        L2 -> "L2"
        R2 -> "R2"
        L3 -> "L3"
        R3 -> "R3"
        START -> "Start"
        SELECT -> "Select"
        UP -> "↑"
        DOWN -> "↓"
        LEFT -> "←"
        RIGHT -> "→"
        LEFT_STICK_UP -> "L↑"
        LEFT_STICK_DOWN -> "L↓"
        LEFT_STICK_LEFT -> "L←"
        LEFT_STICK_RIGHT -> "L→"
        RIGHT_STICK_UP -> "R↑"
        RIGHT_STICK_DOWN -> "R↓"
        RIGHT_STICK_LEFT -> "R←"
        RIGHT_STICK_RIGHT -> "R→"
        else -> "—"
    }

    /** The gamepad action id of [key] (the ids the per-console labels and profiles use), or null. */
    fun actionId(key: Int): String? = when (key) {
        CROSS -> "cross"
        CIRCLE -> "circle"
        SQUARE -> "square"
        TRIANGLE -> "triangle"
        L1 -> "l1"
        R1 -> "r1"
        L2 -> "l2"
        R2 -> "r2"
        L3 -> "l3"
        R3 -> "r3"
        START -> "start"
        SELECT -> "select"
        UP -> "dpad_up"
        DOWN -> "dpad_down"
        LEFT -> "dpad_left"
        RIGHT -> "dpad_right"
        LEFT_STICK_UP -> "left_stick_up"
        LEFT_STICK_DOWN -> "left_stick_down"
        LEFT_STICK_LEFT -> "left_stick_left"
        LEFT_STICK_RIGHT -> "left_stick_right"
        RIGHT_STICK_UP -> "right_stick_up"
        RIGHT_STICK_DOWN -> "right_stick_down"
        RIGHT_STICK_LEFT -> "right_stick_left"
        RIGHT_STICK_RIGHT -> "right_stick_right"
        else -> null
    }

    /**
     * Dreamcast/arcade (ECH-DC) and Model 3 pads have analog sticks and analog triggers; the
     * Mega Drive family, the 8-bit consoles and the Saturn pad are digital only.
     */
    fun hasAnalog(platform: EmulationPlatform): Boolean = !(platform.isSega || platform.isSaturn)

    /** Game buttons the [platform]'s controller has, in pad order. */
    fun buttons(platform: EmulationPlatform): List<Int> =
        BUTTONS.filter { key -> actionId(key)?.let { SegaControlProfiles.supports(platform, it) } == true }

    /** Every key a remap may read or produce on [platform]. */
    fun supportedKeys(platform: EmulationPlatform): Set<Int> =
        (buttons(platform) + if (hasAnalog(platform)) LEFT_STICK + RIGHT_STICK else emptyList()).toSet()
}

/** A game's own on-screen stick feel and idle dimming (Game manager → Controls). */
@Serializable
data class ControlFeelOverride(
    val floatingLeft: Boolean = false,
    val floatingRight: Boolean = false,
    val deadzonePercent: Int = AppPreferences.DEFAULT_TOUCH_STICK_DEADZONE,
    val response: Int = AppPreferences.TOUCH_STICK_RESPONSE_LINEAR,
    val snap8: Boolean = false,
    val autoDimSeconds: Int = AppPreferences.DEFAULT_OVERLAY_AUTO_DIM_SECONDS,
    val dimOpacity: Int = AppPreferences.DEFAULT_OVERLAY_DIM_OPACITY,
    val smoothDeadzone: Boolean = false
) {
    fun sanitized() = copy(
        deadzonePercent = deadzonePercent.coerceIn(0, AppPreferences.MAX_TOUCH_STICK_DEADZONE),
        response = response.coerceIn(AppPreferences.TOUCH_STICK_RESPONSE_LINEAR, AppPreferences.TOUCH_STICK_RESPONSE_FAST),
        autoDimSeconds = autoDimSeconds.coerceIn(0, AppPreferences.MAX_OVERLAY_AUTO_DIM_SECONDS),
        dimOpacity = dimOpacity.coerceIn(AppPreferences.MIN_OVERLAY_DIM_OPACITY, 90)
    )
}

/** The per-console remap profiles plus per-game overrides, stored in one small JSON file. */
@Serializable
data class InputRemapStore(
    /** Profile for every game of a console without its own, keyed by [EmulationPlatform.name]. */
    val platforms: Map<String, InputRemapProfile> = emptyMap(),
    /** Per-game profiles keyed by the per-game settings key; absent = the game follows its console's profile. */
    val games: Map<String, InputRemapProfile> = emptyMap(),
    /** Per-game on-screen stick feel / idle dimming; absent = the game follows the app settings. */
    val feel: Map<String, ControlFeelOverride> = emptyMap()
) {
    fun forPlatform(platform: EmulationPlatform): InputRemapProfile =
        platforms[platform.name]?.sanitizedFor(platform) ?: InputRemapProfile()

    fun forGame(gameKey: String?, platform: EmulationPlatform): InputRemapProfile =
        gameKey?.let(games::get)?.sanitizedFor(platform) ?: forPlatform(platform)
}

class InputRemapRepository(context: Context) {
    private val file = File(EmulatorStorage.appStateDir(context.applicationContext), FILE_NAME)

    fun read(): InputRemapStore = runCatching {
        if (!file.isFile) return InputRemapStore()
        JSON.decodeFromString(InputRemapStore.serializer(), file.readText()).sanitizedStore()
    }.getOrDefault(InputRemapStore())

    /** The whole store (per-console and per-game remaps, per-game stick feel) for settings backups. */
    fun exportJson(): JSONObject = encodeBackup(read())

    /** Replaces the store with one from a backup; invalid entries are dropped, not trusted. */
    suspend fun importJson(json: JSONObject) {
        val incoming = decodeBackup(json)
        update { incoming }
    }

    suspend fun update(transform: (InputRemapStore) -> InputRemapStore): InputRemapStore = withContext(Dispatchers.IO) {
        LOCK.withLock {
            val next = transform(read())
            file.parentFile?.mkdirs()
            file.replaceAtomically { it.write(JSON.encodeToString(InputRemapStore.serializer(), next).toByteArray(Charsets.UTF_8)) }
            com.sbro.emucoreh.core.InputRemapper.setProfile(activePlatform?.let { next.forGame(activeGameKey, it) } ?: InputRemapProfile())
            mutableActiveFeel.value = activeGameKey?.let(next.feel::get)
            next
        }
    }

    /**
     * Call when a game starts (its per-game key and console) or stops (both null); applies the
     * game's own profile, else its console's.
     */
    suspend fun activateGame(gameKey: String?, platform: EmulationPlatform?) = withContext(Dispatchers.IO) {
        activeGameKey = gameKey
        activePlatform = platform
        val store = read()
        com.sbro.emucoreh.core.InputRemapper.setProfile(platform?.let { store.forGame(gameKey, it) } ?: InputRemapProfile())
        mutableActiveFeel.value = gameKey?.let(store.feel::get)
    }

    /** null removes the game's own stick feel so it follows the app settings again. */
    suspend fun setGameFeel(gameKey: String, feel: ControlFeelOverride?) = update { store ->
        store.copy(feel = if (feel == null) store.feel - gameKey else store.feel + (gameKey to feel.sanitized()))
    }

    /** The profile every game of [platform] without its own uses. */
    suspend fun setPlatform(platform: EmulationPlatform, profile: InputRemapProfile) = update { store ->
        val sanitized = profile.sanitizedFor(platform)
        store.copy(platforms = if (sanitized.isDefault) store.platforms - platform.name else store.platforms + (platform.name to sanitized))
    }

    /** null removes the game's own profile so it follows its console's profile again. */
    suspend fun setGame(gameKey: String, platform: EmulationPlatform, profile: InputRemapProfile?) = update { store ->
        store.copy(games = if (profile == null) store.games - gameKey else store.games + (gameKey to profile.sanitizedFor(platform)))
    }

    companion object {
        private const val FILE_NAME = "input-remap.json"
        private const val MAX_GAME_PROFILES = 2000
        private val LOCK = Mutex()
        @Volatile
        private var activeGameKey: String? = null
        @Volatile
        private var activePlatform: EmulationPlatform? = null
        private val mutableActiveFeel = kotlinx.coroutines.flow.MutableStateFlow<ControlFeelOverride?>(null)
        /** The running game's own stick feel, or null when it follows the app settings. */
        val activeFeel: kotlinx.coroutines.flow.StateFlow<ControlFeelOverride?> = mutableActiveFeel

        /** The game stopped: no remap and no per-game feel until the next one starts. */
        fun deactivate() {
            activeGameKey = null
            activePlatform = null
            com.sbro.emucoreh.core.InputRemapper.setProfile(InputRemapProfile())
            mutableActiveFeel.value = null
        }
        private val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = false }

        internal fun encodeBackup(store: InputRemapStore): JSONObject =
            JSONObject(JSON.encodeToString(InputRemapStore.serializer(), store))

        /** A backup's store with unknown consoles dropped and every value clamped. */
        internal fun decodeBackup(json: JSONObject): InputRemapStore =
            JSON.decodeFromString(InputRemapStore.serializer(), json.toString()).sanitizedStore()

        private fun InputRemapStore.sanitizedStore(): InputRemapStore = copy(
            platforms = platforms.filterKeys { EmulationPlatform.fromName(it)?.name == it }
                .mapValues { (name, profile) -> profile.sanitizedFor(EmulationPlatform.valueOf(name)) }
                .filterValues { !it.isDefault },
            games = games.mapValues { it.value.sanitized() }.filterKeys { it.isNotBlank() }.entries
                .take(MAX_GAME_PROFILES).associate { it.key to it.value },
            feel = feel.mapValues { it.value.sanitized() }.filterKeys { it.isNotBlank() }.entries
                .take(MAX_GAME_PROFILES).associate { it.key to it.value }
        )
    }
}
