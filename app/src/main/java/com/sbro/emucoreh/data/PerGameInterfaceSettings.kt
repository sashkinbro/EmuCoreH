// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Sparse per-game interface overrides; only keys listed in [providedKeys] belong to the game,
 * everything else follows the app-wide settings. Older game profiles have none of these and
 * inherit every value.
 *
 * Gamepad stick tuning (deadzone, sensitivity, curve) already lives in [PerGameSettings] and the
 * on-screen stick feel / left-stick-as-D-pad in [InputRemapStore], so neither is duplicated here.
 */
@Serializable
data class PerGameInterfaceSettings(
    val overlayShow: Boolean = true,
    val overlayScale: Int = 100,
    val overlayOpacity: Int = AppPreferences.DEFAULT_OVERLAY_OPACITY,
    val hideOverlayOnGamepad: Boolean = true,
    val keepScreenOn: Boolean = true,
    /** On-screen (touch overlay) stick sensitivity, not the gamepad one. */
    val leftStickSensitivity: Int = 100,
    val rightStickSensitivity: Int = 100,
    val invertLeftStick: Boolean = false,
    val invertRightStick: Boolean = false,
    val invertLeftStickHorizontal: Boolean = false,
    val invertRightStickHorizontal: Boolean = false,
    val fpsOverlayCorner: Int = AppPreferences.FPS_OVERLAY_CORNER_TOP_RIGHT,
    val fpsOverlayScale: Int = AppPreferences.DEFAULT_FPS_OVERLAY_SCALE,
    val fpsOverlayMetrics: Int = PerformanceOverlayMetrics.DEFAULT,
    val autoSaveEnabled: Boolean = false,
    val autoSaveIntervalMinutes: Int = 1,
    val providedKeys: Set<String> = emptySet()
) {
    fun sanitized(): PerGameInterfaceSettings = copy(
        overlayScale = overlayScale.coerceIn(OVERLAY_SCALE_MIN, OVERLAY_SCALE_MAX),
        overlayOpacity = overlayOpacity.coerceIn(AppPreferences.OVERLAY_OPACITY_MIN, AppPreferences.OVERLAY_OPACITY_MAX),
        leftStickSensitivity = leftStickSensitivity.coerceIn(STICK_SENSITIVITY_MIN, STICK_SENSITIVITY_MAX),
        rightStickSensitivity = rightStickSensitivity.coerceIn(STICK_SENSITIVITY_MIN, STICK_SENSITIVITY_MAX),
        fpsOverlayCorner = fpsOverlayCorner.takeIf {
            it in AppPreferences.FPS_OVERLAY_CORNER_TOP_LEFT..AppPreferences.FPS_OVERLAY_CORNER_BOTTOM_RIGHT
        } ?: AppPreferences.FPS_OVERLAY_CORNER_TOP_RIGHT,
        fpsOverlayScale = fpsOverlayScale.coerceIn(AppPreferences.MIN_FPS_OVERLAY_SCALE, AppPreferences.MAX_FPS_OVERLAY_SCALE),
        fpsOverlayMetrics = PerformanceOverlayMetrics.sanitize(fpsOverlayMetrics),
        autoSaveIntervalMinutes = autoSaveIntervalMinutes.coerceIn(AUTO_SAVE_INTERVAL_MIN, AUTO_SAVE_INTERVAL_MAX),
        providedKeys = providedKeys.intersect(KEYS)
    )

    /** The effective settings for a game: owned keys from this profile, the rest from [defaults]. */
    fun resolveAgainst(defaults: PerGameInterfaceSettings): PerGameInterfaceSettings {
        val own = sanitized()
        val keys = own.providedKeys
        return defaults.copy(
            overlayShow = if ("overlayShow" in keys) own.overlayShow else defaults.overlayShow,
            overlayScale = if ("overlayScale" in keys) own.overlayScale else defaults.overlayScale,
            overlayOpacity = if ("overlayOpacity" in keys) own.overlayOpacity else defaults.overlayOpacity,
            hideOverlayOnGamepad = if ("hideOverlayOnGamepad" in keys) own.hideOverlayOnGamepad else defaults.hideOverlayOnGamepad,
            keepScreenOn = if ("keepScreenOn" in keys) own.keepScreenOn else defaults.keepScreenOn,
            leftStickSensitivity = if ("leftStickSensitivity" in keys) own.leftStickSensitivity else defaults.leftStickSensitivity,
            rightStickSensitivity = if ("rightStickSensitivity" in keys) own.rightStickSensitivity else defaults.rightStickSensitivity,
            invertLeftStick = if ("invertLeftStick" in keys) own.invertLeftStick else defaults.invertLeftStick,
            invertRightStick = if ("invertRightStick" in keys) own.invertRightStick else defaults.invertRightStick,
            invertLeftStickHorizontal = if ("invertLeftStickHorizontal" in keys) own.invertLeftStickHorizontal else defaults.invertLeftStickHorizontal,
            invertRightStickHorizontal = if ("invertRightStickHorizontal" in keys) own.invertRightStickHorizontal else defaults.invertRightStickHorizontal,
            fpsOverlayCorner = if ("fpsOverlayCorner" in keys) own.fpsOverlayCorner else defaults.fpsOverlayCorner,
            fpsOverlayScale = if ("fpsOverlayScale" in keys) own.fpsOverlayScale else defaults.fpsOverlayScale,
            fpsOverlayMetrics = if ("fpsOverlayMetrics" in keys) own.fpsOverlayMetrics else defaults.fpsOverlayMetrics,
            autoSaveEnabled = if ("autoSaveEnabled" in keys) own.autoSaveEnabled else defaults.autoSaveEnabled,
            autoSaveIntervalMinutes = if ("autoSaveIntervalMinutes" in keys) own.autoSaveIntervalMinutes else defaults.autoSaveIntervalMinutes,
            providedKeys = keys
        ).sanitized()
    }

    /** Sparse overrides of [defaults], or null when every value matches them (the game inherits all). */
    fun overridesComparedWith(defaults: PerGameInterfaceSettings): PerGameInterfaceSettings? {
        val own = sanitized()
        val base = defaults.sanitized()
        val keys = buildSet {
            if (own.overlayShow != base.overlayShow) add("overlayShow")
            if (own.overlayScale != base.overlayScale) add("overlayScale")
            if (own.overlayOpacity != base.overlayOpacity) add("overlayOpacity")
            if (own.hideOverlayOnGamepad != base.hideOverlayOnGamepad) add("hideOverlayOnGamepad")
            if (own.keepScreenOn != base.keepScreenOn) add("keepScreenOn")
            if (own.leftStickSensitivity != base.leftStickSensitivity) add("leftStickSensitivity")
            if (own.rightStickSensitivity != base.rightStickSensitivity) add("rightStickSensitivity")
            if (own.invertLeftStick != base.invertLeftStick) add("invertLeftStick")
            if (own.invertRightStick != base.invertRightStick) add("invertRightStick")
            if (own.invertLeftStickHorizontal != base.invertLeftStickHorizontal) add("invertLeftStickHorizontal")
            if (own.invertRightStickHorizontal != base.invertRightStickHorizontal) add("invertRightStickHorizontal")
            if (own.fpsOverlayCorner != base.fpsOverlayCorner) add("fpsOverlayCorner")
            if (own.fpsOverlayScale != base.fpsOverlayScale) add("fpsOverlayScale")
            if (own.fpsOverlayMetrics != base.fpsOverlayMetrics) add("fpsOverlayMetrics")
            if (own.autoSaveEnabled != base.autoSaveEnabled) add("autoSaveEnabled")
            if (own.autoSaveIntervalMinutes != base.autoSaveIntervalMinutes) add("autoSaveIntervalMinutes")
        }
        return own.copy(providedKeys = keys).takeIf { keys.isNotEmpty() }
    }

    fun encode(): String = codec.encodeToString(serializer(), sanitized())

    companion object {
        const val OVERLAY_SCALE_MIN = 50
        const val OVERLAY_SCALE_MAX = 150
        const val STICK_SENSITIVITY_MIN = 50
        const val STICK_SENSITIVITY_MAX = 200
        const val AUTO_SAVE_INTERVAL_MIN = 1
        const val AUTO_SAVE_INTERVAL_MAX = 999

        private val codec = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun decode(value: String): PerGameInterfaceSettings =
            codec.decodeFromString(serializer(), value).sanitized()

        val KEYS: Set<String> = setOf(
            "overlayShow",
            "overlayScale",
            "overlayOpacity",
            "hideOverlayOnGamepad",
            "keepScreenOn",
            "leftStickSensitivity",
            "rightStickSensitivity",
            "invertLeftStick",
            "invertRightStick",
            "invertLeftStickHorizontal",
            "invertRightStickHorizontal",
            "fpsOverlayCorner",
            "fpsOverlayScale",
            "fpsOverlayMetrics",
            "autoSaveEnabled",
            "autoSaveIntervalMinutes",
        )
    }
}
